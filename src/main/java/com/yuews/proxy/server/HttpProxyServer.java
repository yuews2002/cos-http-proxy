package com.yuews.proxy.server;

import com.yuews.proxy.config.ProxyConfig;
import com.yuews.proxy.handler.HttpProxyHandler;
import com.yuews.proxy.logging.UuidHandler;
import com.yuews.proxy.pool.ConnectionPoolManager;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.logging.LogLevel;
import io.netty.handler.logging.LoggingHandler;
import io.netty.handler.ssl.util.SelfSignedCertificate;
import io.netty.handler.timeout.IdleStateHandler;

import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.yuews.proxy.logging.AccessLogger;
import com.yuews.proxy.cos.CosClientManager;
import com.yuews.proxy.cos.ImageProxyHandler;

public class HttpProxyServer {
    private static final Logger logger = LoggerFactory.getLogger(HttpProxyServer.class);
    private final ProxyConfig config;
    private final EventLoopGroup bossGroup;
    private final EventLoopGroup workerGroup;
    private final ConnectionPoolManager connectionPoolManager;
    private final AccessLogger accessLogger;
    private final CosClientManager cosClientManager;
    private ChannelFuture serverChannelFuture;

    public HttpProxyServer(ProxyConfig config) {
        this.config = config;
        this.bossGroup = new NioEventLoopGroup(1);
        this.workerGroup = new NioEventLoopGroup();
        this.connectionPoolManager = new ConnectionPoolManager(config);
        this.accessLogger = new AccessLogger(config);
        this.cosClientManager = new CosClientManager(config);
        logger.info("Initialized CosClientManager for COS proxy functionality");
    }

    public void start() throws InterruptedException {
        try {
            ServerBootstrap b = new ServerBootstrap();
            b.group(bossGroup, workerGroup)
             .channel(NioServerSocketChannel.class)
             .handler(new LoggingHandler(LogLevel.INFO));
            
            // 配置通道初始化器
            b.childHandler(new ChannelInitializer<SocketChannel>() {
                @Override
                public void initChannel(SocketChannel ch) {
                    ChannelPipeline pipeline = ch.pipeline();
                    ch.pipeline().addFirst(new UuidHandler());
//                     如果启用了SSL，则添加SSL处理器
                    if (config.isSslEnabled()) {
                        try {
                            SelfSignedCertificate ssc = new SelfSignedCertificate();
                            SslContext sslContext = SslContextBuilder.forServer(ssc.certificate(), ssc.privateKey())
                                    .build();
                            pipeline.addLast(sslContext.newHandler(ch.alloc()));
                            logger.info("SSL handler added to pipeline");
                        } catch (Exception e) {
                            logger.error("Failed to initialize SSL context", e);
                        }
                    }
//
                    // 添加HTTP处理器
                    pipeline.addLast(
                            new HttpServerCodec(),
                            new HttpObjectAggregator(6553600), // 默认6400KB的请求体大小限制
                            new IdleStateHandler(0, 0, config.getReadWriteTimeoutMs() / 1000, TimeUnit.SECONDS),
                            // 添加ImageProxyHandler来处理COS代理请求，它应该在HttpProxyHandler之前
                            new ImageProxyHandler(cosClientManager, config, accessLogger),
                            new HttpProxyHandler(connectionPoolManager, 
                                                config.getConnectTimeoutMs(), 
                                                config.getReadWriteTimeoutMs(),
                                                workerGroup,
                                                accessLogger)
                    );
                }
            })
            .option(ChannelOption.SO_BACKLOG, config.getSoBacklog())
            .childOption(ChannelOption.SO_KEEPALIVE, true);
            
            if (config.isReuseAddress()) {
                b.option(ChannelOption.SO_REUSEADDR, true);
                b.childOption(ChannelOption.SO_REUSEADDR, true);
            }

            // 绑定端口并启动
            serverChannelFuture = b.bind(config.getProxyPort()).sync();
//            if (config.isSslEnabled()) {
//                logger.info("HTTPS proxy server started on port {}", config.getProxyPort());
//            } else {
//                logger.info("HTTP proxy server started on port {}", config.getProxyPort());
//            }
        } catch (InterruptedException e) {
            logger.error("Failed to start HTTP proxy server", e);
            throw e;
        }
    }

    public void shutdown() {
        try {
            logger.info("Shutting down HTTP proxy server");
            
            // 关闭访问日志记录器
            if (accessLogger != null) {
                accessLogger.shutdown();
            }
            
            // 关闭COS客户端管理器
            if (cosClientManager != null) {
                cosClientManager.shutdown();
                logger.info("CosClientManager shutdown completed");
            }
            
            // 关闭连接池
            if (connectionPoolManager != null) {
                connectionPoolManager.shutdown();
            }
            
            // 关闭服务器通道
            if (serverChannelFuture != null) {
                serverChannelFuture.channel().close().sync();
            }
        } catch (InterruptedException e) {
            logger.error("Error during server shutdown", e);
            Thread.currentThread().interrupt();
        } finally {
            // 优雅关闭EventLoopGroup
            bossGroup.shutdownGracefully();
            workerGroup.shutdownGracefully();
        }
    }
}