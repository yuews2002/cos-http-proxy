package com.yuews.proxy.filter;

import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;

/**
 * HTTP响应过滤器接口
 * 用于过滤和修改HTTP响应
 */
public interface HttpResponseFilter extends FilterManager.Filter {

    /**
     * 过滤并可能修改HTTP响应
     * @param request 原始HTTP请求对象
     * @param response HTTP响应对象
     * @return 处理后的HTTP响应对象，如果返回null表示响应被拒绝
     */
    FullHttpResponse filter(FullHttpRequest request, FullHttpResponse response);
}