package com.yuews.proxy.filter;

import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 响应头代理过滤器
 * 负责添加代理标识和修改响应头
 */
public class ProxyHeaderResponseFilter implements HttpResponseFilter {
    private static final Logger logger = LoggerFactory.getLogger(ProxyHeaderResponseFilter.class);
    
    private static final String PROXY_NAME = "CosHttpProxy";
    private static final String PROXY_VERSION = "1.0";
    private static final int FILTER_ORDER = 100;
    
    @Override
    public FullHttpResponse filter(FullHttpRequest request, FullHttpResponse response) {
        if (response == null) {
            return null;
        }
        
        try {
            // 添加代理标识头
            response.headers().set("X-Proxy-By", PROXY_NAME + "/" + PROXY_VERSION);
            response.headers().set("X-Proxy-Response-Time", String.valueOf(System.currentTimeMillis()));
            
            // 移除可能的敏感信息头
            response.headers().remove("Server");
            response.headers().remove("X-Powered-By");
            response.headers().remove("X-Application-Context");
            
            // 确保响应头中的内容长度正确
            updateContentLength(response);
            
            // 添加CORS头（如果需要）
            addCorsHeaders(response);
            
            // 记录响应信息
            String uri = request != null ? request.uri() : "unknown";
            int statusCode = response.status().code();
            logger.debug("Modified response headers for URI: {}, status: {}", uri, statusCode);
            
            return response;
        } catch (Exception e) {
            logger.error("Error in ProxyHeaderResponseFilter: {}", e.getMessage(), e);
            // 返回原始响应，避免因过滤器异常而阻止响应
            return response;
        }
    }
    
    /**
     * 更新内容长度头
     * @param response HTTP响应
     */
    private void updateContentLength(FullHttpResponse response) {
        if (response.content() != null) {
            response.headers().set(HttpHeaderNames.CONTENT_LENGTH, response.content().readableBytes());
        }
    }
    
    /**
     * 添加CORS头
     * @param response HTTP响应
     */
    private void addCorsHeaders(FullHttpResponse response) {
        response.headers().set("Access-Control-Allow-Origin", "*");
        response.headers().set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        response.headers().set("Access-Control-Allow-Headers", "Content-Type, Authorization, X-Requested-With");
        response.headers().set("Access-Control-Max-Age", "86400");
    }
    
    @Override
    public String getName() {
        return "ProxyHeaderResponseFilter";
    }
    
    @Override
    public int getOrder() {
        return FILTER_ORDER;
    }
}