package com.yuews.proxy.handler;

import com.yuews.proxy.config.ProxyConfig;
import com.yuews.proxy.pool.ConnectionPoolManager;
import com.yuews.proxy.logging.AccessLogger;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.EventLoopGroup;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpClientCodec;
import io.netty.handler.codec.http.HttpContentDecompressor;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.util.InsecureTrustManagerFactory;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.WriteTimeoutHandler;
import io.netty.util.AttributeKey;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HttpProxyHandler extends ChannelInboundHandlerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(HttpProxyHandler.class);
    
    // 定义静态属性键常量
    public static final AttributeKey<Long> START_TIME_ATTR = AttributeKey.valueOf("startTime");
    public static final AttributeKey<String> METHOD_ATTR = AttributeKey.valueOf("method");
    public static final AttributeKey<String> URI_ATTR = AttributeKey.valueOf("uri");
    public static final AttributeKey<String> PROTOCOL_ATTR = AttributeKey.valueOf("protocol");
    public static final AttributeKey<String> USER_AGENT_ATTR = AttributeKey.valueOf("userAgent");
    public static final AttributeKey<String> REFERER_ATTR = AttributeKey.valueOf("referer");
    public static final AttributeKey<String> CLIENT_IP_ATTR = AttributeKey.valueOf("clientIp");
    public static final AttributeKey<String> HTTP_VERSION_ATTR = AttributeKey.valueOf("httpVersion");
    
    private final ConnectionPoolManager connectionPoolManager;
    private final int connectTimeoutMs;
    private final int readWriteTimeoutMs;
    private final EventLoopGroup workerGroup;
    private final AccessLogger accessLogger;
    private final ProxyConfig config; // 添加配置对象引用

    public HttpProxyHandler(ConnectionPoolManager connectionPoolManager, 
                            int connectTimeoutMs, 
                            int readWriteTimeoutMs,
                            EventLoopGroup workerGroup,
                            AccessLogger accessLogger) {
        this.connectionPoolManager = connectionPoolManager;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readWriteTimeoutMs = readWriteTimeoutMs;
        this.workerGroup = workerGroup;
        this.accessLogger = accessLogger;
        this.config = ProxyConfig.getInstance(); // 获取配置实例
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        if (msg instanceof FullHttpRequest) {
            FullHttpRequest request = (FullHttpRequest) msg;
            // 记录请求处理开始时间
            ctx.channel().attr(START_TIME_ATTR).set(System.currentTimeMillis());
            handleHttpRequest(ctx, request);
        }
    }

    private void handleHttpRequest(ChannelHandlerContext ctx, FullHttpRequest request) {
        // 处理CONNECT方法（HTTPS隧道）
        if (HttpMethod.CONNECT.equals(request.method())) {
            if (config != null && !config.isAllowConnectMethod()) {
                sendErrorResponse(ctx, HttpResponseStatus.METHOD_NOT_ALLOWED);
                return;
            }
            handleConnect(ctx, request);
            return;
        }

        // 处理普通HTTP/HTTPS请求
        try {
            String uri = request.uri();
            // 如果URI不包含协议，需要从Host头获取信息
            if (!uri.startsWith("http://") && !uri.startsWith("https://")) {
                String host = request.headers().get(HttpHeaderNames.HOST);
                if (host == null) {
                    sendErrorResponse(ctx, HttpResponseStatus.BAD_REQUEST);
                    return;
                }
                // 默认使用HTTP协议，客户端会通过CONNECT方法处理HTTPS
                uri = "http://" + host + uri;
            }

            URI requestUri = new URI(uri);
            String host = requestUri.getHost();
            // 根据协议确定端口
            int port = requestUri.getPort();
            if (port == -1) {
                port = "https".equals(requestUri.getScheme()) ? 443 : 80;
            }
            
            // 保存协议信息，用于后续连接处理
            ctx.channel().attr(PROTOCOL_ATTR).set(requestUri.getScheme());

            // 重写URI，去掉协议和主机部分
            request.setUri(requestUri.getRawPath() + (requestUri.getRawQuery() != null ? "?" + requestUri.getRawQuery() : ""));
            
            // 保存请求信息到channel属性，供响应时使用
            ctx.channel().attr(METHOD_ATTR).set(request.method().name());
            ctx.channel().attr(URI_ATTR).set(uri);
            ctx.channel().attr(HTTP_VERSION_ATTR).set(request.protocolVersion().text());
            ctx.channel().attr(USER_AGENT_ATTR).set(request.headers().get(HttpHeaderNames.USER_AGENT));
            ctx.channel().attr(REFERER_ATTR).set(request.headers().get(HttpHeaderNames.REFERER));
            ctx.channel().attr(CLIENT_IP_ATTR).set(getClientIp(ctx));
            
            // 连接到目标服务器
            connectToTarget(ctx, request, host, port);
        } catch (URISyntaxException e) {
            logger.error("Invalid URI syntax: {}", request.uri(), e);
            sendErrorResponse(ctx, HttpResponseStatus.BAD_REQUEST);
        }
    }

    private void handleConnect(final ChannelHandlerContext ctx, FullHttpRequest request) {
        try {
            String[] hostAndPort = request.uri().split(":");
            if (hostAndPort.length != 2) {
                sendErrorResponse(ctx, HttpResponseStatus.BAD_REQUEST);
                return;
            }

            final String host = hostAndPort[0];
            final int port = Integer.parseInt(hostAndPort[1]);
            
            // HTTPS做增强比较复杂，暂不考虑 按照建立正常的HTTPS隧道去处理
            //logger.debug("建立 HTTPS 隧道: {}:{}", host, port);
            Bootstrap bootstrap = new Bootstrap();
            bootstrap.group(workerGroup)
                    .channel(ctx.channel().getClass())
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                    .handler(new ChannelInboundHandlerAdapter() {
                        @Override
                        public void channelActive(ChannelHandlerContext outboundCtx) {
                            // 连接建立后，通知客户端连接成功
                            FullHttpResponse response = new DefaultFullHttpResponse(
                                    HttpVersion.HTTP_1_1, HttpResponseStatus.OK);
                            ctx.writeAndFlush(response).addListener((ChannelFutureListener) future -> {
                                if (future.isSuccess()) {
                                    // 建立双向隧道
                                    ctx.pipeline().remove(HttpServerCodec.class);
                                    ctx.pipeline().remove(HttpObjectAggregator.class);
                                    ctx.pipeline().remove(HttpProxyHandler.class);
                                    outboundCtx.pipeline().addLast(new ProxyRelayHandler(ctx.channel()));
                                    ctx.pipeline().addLast(new ProxyRelayHandler(outboundCtx.channel()));
                                } else {
                                    ctx.close();
                                    outboundCtx.close();
                                }
                            });
                        }

                        @Override
                        public void exceptionCaught(ChannelHandlerContext outboundCtx, Throwable cause) {
                            logger.error("Failed to connect to {}", host, cause);
                            ctx.close();
                            outboundCtx.close();
                        }
                    });

            bootstrap.connect(host, port).addListener((ChannelFutureListener) future -> {
                if (!future.isSuccess()) {
                    sendErrorResponse(ctx, HttpResponseStatus.BAD_GATEWAY);
                }
            });
        } catch (NumberFormatException e) {
            logger.error("Invalid port number in CONNECT request: {}", request.uri(), e);
            sendErrorResponse(ctx, HttpResponseStatus.BAD_REQUEST);
        }
    }


    private void connectToTarget(final ChannelHandlerContext ctx, final FullHttpRequest request, String host, int port) {
        try {
            // 从连接池获取连接
            Channel outboundChannel = connectionPoolManager.getConnection(host, port);
            
            if (outboundChannel != null) {
                logger.debug("Using connection from pool to {}:{}", host, port);
                // 添加响应处理器
                outboundChannel.pipeline().addLast(new HttpResponseHandler(ctx.channel(), connectionPoolManager));
                // 转发请求
                outboundChannel.writeAndFlush(request);
            } else {
                logger.warn("No available connections for {}:{}, creating new direct connection", host, port);
                // 如果连接池没有可用连接，创建直接连接（非池化）
                createDirectConnection(ctx, request, host, port);
            }
        } catch (Exception e) {
            logger.error("Error connecting to target {}:{}", host, port, e);
            sendErrorResponse(ctx, HttpResponseStatus.BAD_GATEWAY);
        }
    }
    
    private void createDirectConnection(final ChannelHandlerContext ctx, final FullHttpRequest request, String host, int port) {
        try {
            // 获取请求的协议类型（HTTP或HTTPS）
            String protocol = ctx.channel().attr(PROTOCOL_ATTR).get();
            boolean isHttps = "https".equalsIgnoreCase(protocol);
            
            Bootstrap bootstrap = new Bootstrap();
            bootstrap.group(ctx.channel().eventLoop())
                    .channel(ctx.channel().getClass())
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                    .option(ChannelOption.SO_KEEPALIVE, true)
                    .option(ChannelOption.TCP_NODELAY, true)
                    .handler(new ChannelInitializer<>() {
                        @Override
                        protected void initChannel(Channel ch) {
                            ChannelPipeline pipeline = ch.pipeline();

                            // 如果是HTTPS请求，添加SSL处理器
                            if (isHttps) {
                                try {
                                    // 创建客户端SSL上下文，使用不安全的信任管理器（在生产环境中应该使用自定义的证书验证）
                                    SslContext sslContext = SslContextBuilder.forClient()
                                            .trustManager(InsecureTrustManagerFactory.INSTANCE)
                                            .build();
                                    pipeline.addLast(sslContext.newHandler(ch.alloc(), host, port));
                                    logger.debug("Added SSL handler for HTTPS connection to {}:{}", host, port);
                                } catch (Exception e) {
                                    logger.error("Failed to initialize SSL context for HTTPS connection", e);
                                }
                            }

                            // 添加HTTP处理器
                            pipeline.addLast(
                                    new HttpClientCodec(),
                                    new HttpContentDecompressor(),
                                    new HttpObjectAggregator(65536),
                                    new ReadTimeoutHandler(readWriteTimeoutMs, TimeUnit.MILLISECONDS),
                                    new WriteTimeoutHandler(readWriteTimeoutMs, TimeUnit.MILLISECONDS),
                                    new HttpResponseHandler(ctx.channel(), null, accessLogger)
                            );
                        }
                    });

            bootstrap.connect(host, port).addListener((ChannelFutureListener) future -> {
                if (future.isSuccess()) {
                    // 连接成功，转发请求
                    future.channel().writeAndFlush(request);
                } else {
                    logger.error("Failed to connect to target server", future.cause());
                    sendErrorResponse(ctx, HttpResponseStatus.BAD_GATEWAY);
                }
            });
        } catch (Exception e) {
            logger.error("Error creating direct connection to {}:{}", host, port, e);
            sendErrorResponse(ctx, HttpResponseStatus.BAD_GATEWAY);
        }
    }

    private String getClientIp(ChannelHandlerContext ctx) {
        // 获取客户端IP地址
        String clientIp = ctx.channel().remoteAddress().toString();
        if (clientIp.startsWith("/") || clientIp.startsWith("0:0:0:0:0:0:0:1")) {
            return "127.0.0.1";
        }
        // 提取IP地址部分
        int index = clientIp.lastIndexOf(':');
        if (index > 0) {
            return clientIp.substring(1, index);
        }
        return clientIp.substring(1);
    }

    private void sendErrorResponse(ChannelHandlerContext ctx, HttpResponseStatus status) {
        FullHttpResponse response = new DefaultFullHttpResponse(
                HttpVersion.HTTP_1_1, status, Unpooled.EMPTY_BUFFER);
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, 0);
        
        // 记录错误响应日志
        try {
                Long startTime = ctx.channel().attr(START_TIME_ATTR).get();
                String method = ctx.channel().attr(METHOD_ATTR).get();
                String uri = ctx.channel().attr(URI_ATTR).get();
                String protocol = ctx.channel().attr(HTTP_VERSION_ATTR).get();
                String userAgent = ctx.channel().attr(USER_AGENT_ATTR).get();
                String referer = ctx.channel().attr(REFERER_ATTR).get();
                String clientIp = getClientIp(ctx);
                
                if (method != null && uri != null && protocol != null) {
                    long processingTime = startTime != null ? System.currentTimeMillis() - startTime : 0;
                    accessLogger.logAccess(clientIp, method, uri, protocol, 
                            status.code(), 0, processingTime, userAgent, referer);
                }
            } catch (Exception e) {
                logger.warn("Failed to log error response", e);
            }
        
        ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        logger.error("Exception in proxy handler", cause);
        ctx.close();
    }
}


