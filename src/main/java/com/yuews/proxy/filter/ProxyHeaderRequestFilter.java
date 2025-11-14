package com.yuews.proxy.filter;

import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpHeaderNames;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 请求头代理过滤器
 * 负责添加代理标识和修改请求头
 */
public class ProxyHeaderRequestFilter implements HttpRequestFilter {
    private static final Logger logger = LoggerFactory.getLogger(ProxyHeaderRequestFilter.class);
    
    private static final String PROXY_NAME = "CosHttpProxy";
    private static final String PROXY_VERSION = "1.0";
    private static final int FILTER_ORDER = 100;
    
    @Override
    public FullHttpRequest filter(FullHttpRequest request) {
        if (request == null) {
            return null;
        }
        
        try {
            // 记录原始请求头信息
            String originalHost = request.headers().get(HttpHeaderNames.HOST);
            String uri = request.uri();
            String method = request.method().name();
            
            logger.debug("Processing request: {} {} from host: {}", 
                    method, uri, originalHost);
            
            // 添加代理标识头
            request.headers().set("X-Forwarded-By", PROXY_NAME + "/" + PROXY_VERSION);
            request.headers().set("X-Proxy-Timestamp", String.valueOf(System.currentTimeMillis()));
            
            // 保留原始IP地址（如果有）
            String originalIp = request.headers().get("X-Real-IP");
            if (originalIp != null) {
                request.headers().set("X-Forwarded-For", originalIp);
            }
            
            // 记录修改后的请求信息
            logger.debug("Modified request with proxy headers: {} {}", method, uri);
            
            return request;
        } catch (Exception e) {
            logger.error("Error in ProxyHeaderRequestFilter: {}", e.getMessage(), e);
            // 返回原始请求，避免因过滤器异常而阻止请求
            return request;
        }
    }
    
    @Override
    public String getName() {
        return "ProxyHeaderRequestFilter";
    }
    
    @Override
    public int getOrder() {
        return FILTER_ORDER;
    }
}