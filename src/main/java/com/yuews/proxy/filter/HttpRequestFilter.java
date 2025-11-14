package com.yuews.proxy.filter;

import io.netty.handler.codec.http.FullHttpRequest;

/**
 * HTTP请求过滤器接口
 * 用于过滤和修改HTTP请求
 */
public interface HttpRequestFilter extends FilterManager.Filter {

    /**
     * 过滤并可能修改HTTP请求
     * @param request HTTP请求对象
     * @return 处理后的HTTP请求对象，如果返回null表示请求被拒绝
     */
    FullHttpRequest filter(FullHttpRequest request);
}