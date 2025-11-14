package com.yuews.proxy.pool;

import com.yuews.proxy.config.ProxyConfig;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import com.yuews.proxy.handler.HttpResponseHandler;
import io.netty.handler.codec.http.HttpClientCodec;
import io.netty.handler.codec.http.HttpContentDecompressor;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.timeout.IdleStateHandler;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class ConnectionPoolManager {
    private static final Logger logger = LoggerFactory.getLogger(ConnectionPoolManager.class);
    private final Map<InetSocketAddress, Queue<Channel>> connectionPools;
    private final ProxyConfig config;
    private final EventLoopGroup workerGroup;
    private final int maxConnectionsPerRoute;
    private final int maxTotalConnections;
    private final long connectionIdleTimeoutMs;
    private final int connectTimeoutMs;
    private final int readWriteTimeoutMs;
    private final int socketTimeoutMs;
    private final AtomicInteger activeConnections;
    private final AtomicBoolean running;
    private final ScheduledExecutorService cleanupExecutor;
    private int totalActiveConnections;

    // 主要构造函数
    public ConnectionPoolManager(ProxyConfig config) {
        this.config = config;
        this.workerGroup = new NioEventLoopGroup();
        this.connectionPools = new ConcurrentHashMap<>();
        this.maxConnectionsPerRoute = config.getMaxConnectionsPerHost();
        this.maxTotalConnections = config.getMaxTotalConnections();
        this.connectionIdleTimeoutMs = config.getConnectionIdleTimeoutMs();
        this.connectTimeoutMs = config.getConnectTimeoutMs();
        this.readWriteTimeoutMs = config.getReadWriteTimeoutMs();
        this.socketTimeoutMs = config.getReadWriteTimeoutMs();
        this.activeConnections = new AtomicInteger(0);
        this.running = new AtomicBoolean(true);
        this.cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "connection-pool-cleaner");
            thread.setDaemon(true);
            return thread;
        });
        this.totalActiveConnections = 0;
        
        logger.info("Connection pool manager initialized with max pool size: {}", config.getMaxConnectionsPerHost());
        startCleanupTask();
    }
    
    // 兼容现有调用的构造函数
    public ConnectionPoolManager(EventLoopGroup workerGroup, ProxyConfig config) {
        this.config = config;
        this.workerGroup = workerGroup;
        this.connectionPools = new ConcurrentHashMap<>();
        this.maxConnectionsPerRoute = config.getMaxConnectionsPerHost();
        this.maxTotalConnections = config.getMaxTotalConnections();
        this.connectionIdleTimeoutMs = config.getConnectionIdleTimeoutMs();
        this.connectTimeoutMs = config.getConnectTimeoutMs();
        this.readWriteTimeoutMs = config.getReadWriteTimeoutMs();
        this.socketTimeoutMs = config.getReadWriteTimeoutMs();
        this.activeConnections = new AtomicInteger(0);
        this.running = new AtomicBoolean(true);
        this.cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "connection-pool-cleaner");
            thread.setDaemon(true);
            return thread;
        });
        this.totalActiveConnections = 0;
        
        logger.info("Connection pool manager initialized with max pool size: {}", config.getMaxConnectionsPerHost());
        startCleanupTask();
    }

    public Channel getConnection(String host, int port) {
        InetSocketAddress address = new InetSocketAddress(host, port);
        
        // 尝试从连接池获取连接
        Queue<Channel> pool = connectionPools.computeIfAbsent(address, k -> new ConcurrentLinkedQueue<>());
        
        Channel channel;
        while ((channel = pool.poll()) != null) {
            if (channel.isActive() && !channel.isOpen() && !channel.isWritable()) {
                channel.close();
                decrementTotalConnections();
                continue;
            }
            return channel;
        }

        // 如果没有可用连接，创建新连接
        if (pool.size() < maxConnectionsPerRoute && totalActiveConnections < maxTotalConnections) {
            return createNewConnection(host, port);
        }

        // 达到连接限制，等待可用连接（简单实现，实际可以添加超时机制）
        return null;
    }

    private Channel createNewConnection(String host, int port) {
        try {
            incrementTotalConnections();
            
            Bootstrap bootstrap = new Bootstrap();
            bootstrap.group(workerGroup)
                    .channel(io.netty.channel.socket.nio.NioSocketChannel.class)
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                    .option(ChannelOption.SO_KEEPALIVE, true)
                    .handler(new ChannelInitializer<Channel>() {
                        @Override
                        protected void initChannel(Channel ch) {
                            ch.pipeline().addLast(
                                    new HttpClientCodec(),
                                    new HttpContentDecompressor(),
                                    new HttpObjectAggregator(65536),
                                    new IdleStateHandler(readWriteTimeoutMs, readWriteTimeoutMs, 0, TimeUnit.MILLISECONDS),
                                    new ConnectionPoolHandler(ConnectionPoolManager.this)
                            );
                        }
                    });

            ChannelFuture future = bootstrap.connect(host, port).sync();
            if (future.isSuccess()) {
                Channel channel = future.channel();
                logger.debug("Created new connection to {}:{}", host, port);
                return channel;
            } else {
                logger.warn("Failed to create connection to {}:{}", host, port, future.cause());
                decrementTotalConnections();
                return null;
            }
        } catch (Exception e) {
            logger.error("Error creating new connection", e);
            decrementTotalConnections();
            return null;
        }
    }

    public void releaseConnection(Channel channel) {
        if (channel == null || !channel.isActive()) {
            if (channel != null) {
                channel.close();
            }
            decrementTotalConnections();
            return;
        }

        // 重置channel的pipeline，移除可能添加的处理器
        try {
            channel.pipeline().remove(HttpResponseHandler.class);
        } catch (Exception e) {
            // 如果处理器不存在，忽略异常
        }
        
        InetSocketAddress remoteAddress = (InetSocketAddress) channel.remoteAddress();
        if (remoteAddress != null) {
            Queue<Channel> pool = connectionPools.computeIfAbsent(remoteAddress, k -> new ConcurrentLinkedQueue<>());
            
            // 如果连接池已满，关闭连接
            if (pool.size() < maxConnectionsPerRoute) {
                // 设置连接的最后活动时间
                channel.attr(ConnectionAttributes.LAST_ACTIVE_TIME).set(System.currentTimeMillis());
                pool.offer(channel);
                logger.debug("Connection to {}:{} released back to pool", 
                        remoteAddress.getHostName(), remoteAddress.getPort());
            } else {
                channel.close();
                decrementTotalConnections();
            }
        } else {
            channel.close();
            decrementTotalConnections();
        }
    }

    private void startCleanupTask() {
        cleanupExecutor.scheduleAtFixedRate(this::cleanupIdleConnections, 
                connectionIdleTimeoutMs / 2, connectionIdleTimeoutMs / 2, TimeUnit.MILLISECONDS);
    }

    private void cleanupIdleConnections() {
        long currentTime = System.currentTimeMillis();
        
        for (Map.Entry<InetSocketAddress, Queue<Channel>> entry : connectionPools.entrySet()) {
            InetSocketAddress address = entry.getKey();
            Queue<Channel> pool = entry.getValue();
            
            // 清理空闲连接
            pool.removeIf(channel -> {
                Long lastActive = channel.attr(ConnectionAttributes.LAST_ACTIVE_TIME).get();
                boolean shouldClose = lastActive != null && 
                        (currentTime - lastActive > connectionIdleTimeoutMs || 
                         !channel.isActive() || !channel.isOpen());
                
                if (shouldClose) {
                    channel.close();
                    decrementTotalConnections();
                    logger.debug("Cleaned up idle connection to {}:{}", 
                            address.getHostName(), address.getPort());
                }
                return shouldClose;
            });
            
            // 如果连接池为空，移除它
            if (pool.isEmpty()) {
                connectionPools.remove(address);
            }
        }
    }

    private synchronized void incrementTotalConnections() {
        totalActiveConnections++;
    }

    private synchronized void decrementTotalConnections() {
        if (totalActiveConnections > 0) {
            totalActiveConnections--;
        }
    }

    public synchronized int getTotalActiveConnections() {
        return totalActiveConnections;
    }

    public synchronized int getTotalIdleConnections() {
        int count = 0;
        for (Queue<Channel> pool : connectionPools.values()) {
            count += pool.size();
        }
        return count;
    }

    public void shutdown() {
        cleanupExecutor.shutdown();
        
        // 关闭所有连接
        for (Queue<Channel> pool : connectionPools.values()) {
            for (Channel channel : pool) {
                channel.close();
            }
        }
        connectionPools.clear();
        totalActiveConnections = 0;
    }
}







