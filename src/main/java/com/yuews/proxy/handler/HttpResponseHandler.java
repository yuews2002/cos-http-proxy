package com.yuews.proxy.handler;

import com.yuews.proxy.pool.ConnectionPoolManager;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.util.ReferenceCountUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.yuews.proxy.logging.AccessLogger;

public class HttpResponseHandler extends ChannelInboundHandlerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(HttpResponseHandler.class);
    private final Channel clientChannel;
    private final ConnectionPoolManager connectionPoolManager;
    private final AccessLogger accessLogger;

    public HttpResponseHandler(Channel clientChannel, ConnectionPoolManager connectionPoolManager, AccessLogger accessLogger) {
        this.clientChannel = clientChannel;
        this.connectionPoolManager = connectionPoolManager;
        this.accessLogger = accessLogger;
    }
    
    // 添加一个兼容现有调用的构造函数
    public HttpResponseHandler(Channel clientChannel, ConnectionPoolManager connectionPoolManager) {
        this(clientChannel, connectionPoolManager, null);
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        if (msg instanceof FullHttpResponse) {
            FullHttpResponse response = (FullHttpResponse) msg;
            try {
                // 记录访问日志
                logAccess(clientChannel, response);
                
                // 转发响应给客户端
                clientChannel.writeAndFlush(ReferenceCountUtil.retain(response));
                
                // 处理连接生命周期
                handleConnectionLifecycle(ctx);
            } catch (Exception e) {
                logger.error("Error handling HTTP response", e);
                ctx.close();
                if (clientChannel.isOpen()) {
                    clientChannel.close();
                }
            }
        } else {
            ReferenceCountUtil.release(msg);
        }
    }

    private void handleConnectionLifecycle(ChannelHandlerContext ctx) {
        Channel outboundChannel = ctx.channel();
        
        // 移除当前处理器
        ctx.pipeline().remove(this);
        
        if (connectionPoolManager != null) {
            // 如果是池化连接，释放回连接池
            connectionPoolManager.releaseConnection(outboundChannel);
        } else {
            // 如果是非池化连接，关闭连接
            outboundChannel.close();
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        if (clientChannel.isActive()) {
            clientChannel.close();
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        logger.error("Exception in response handler", cause);
        ctx.close();
        clientChannel.close();
    }

    // 引用HttpProxyHandler中的静态属性键常量
    
    private void logAccess(Channel clientChannel, FullHttpResponse response) {
        try {
            if (accessLogger == null || !clientChannel.isActive()) {
                return;
            }
            
            // 从clientChannel获取请求信息（引用HttpProxyHandler中的静态常量）
            Long startTime = clientChannel.attr(HttpProxyHandler.START_TIME_ATTR).get();
            String method = clientChannel.attr(HttpProxyHandler.METHOD_ATTR).get();
            String uri = clientChannel.attr(HttpProxyHandler.URI_ATTR).get();
            String protocol = clientChannel.attr(HttpProxyHandler.HTTP_VERSION_ATTR).get();
            String userAgent = clientChannel.attr(HttpProxyHandler.USER_AGENT_ATTR).get();
            String referer = clientChannel.attr(HttpProxyHandler.REFERER_ATTR).get();
            String clientIp = clientChannel.attr(HttpProxyHandler.CLIENT_IP_ATTR).get();
            
            if (method != null && uri != null && protocol != null) {
                long processingTime = startTime != null ? System.currentTimeMillis() - startTime : 0;
                long responseSize = response.content().readableBytes();
                
                accessLogger.logAccess(clientIp, method, uri, protocol, 
                        response.status().code(), responseSize, processingTime, userAgent, referer);
            }
        } catch (Exception e) {
            logger.warn("Failed to log access", e);
        }
    }
}