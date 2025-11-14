package com.yuews.proxy.filter;

import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 过滤器管理器
 * 管理请求和响应过滤器，按优先级应用过滤器链
 */
public class FilterManager {
    private static final Logger logger = LoggerFactory.getLogger(FilterManager.class);
    
    private final List<HttpRequestFilter> requestFilters;
    private final List<HttpResponseFilter> responseFilters;
    
    /**
     * 构造函数
     */
    public FilterManager() {
        this.requestFilters = new CopyOnWriteArrayList<>();
        this.responseFilters = new CopyOnWriteArrayList<>();
    }
    
    /**
     * 添加请求过滤器
     * @param filter 请求过滤器
     */
    public void addRequestFilter(HttpRequestFilter filter) {
        requestFilters.add(filter);
        sortFilters(requestFilters);
        logger.info("Added request filter: {}, order: {}", filter.getName(), filter.getOrder());
    }
    
    /**
     * 添加响应过滤器
     * @param filter 响应过滤器
     */
    public void addResponseFilter(HttpResponseFilter filter) {
        responseFilters.add(filter);
        sortFilters(responseFilters);
        logger.info("Added response filter: {}, order: {}", filter.getName(), filter.getOrder());
    }
    
    /**
     * 移除请求过滤器
     * @param filterClass 过滤器类
     */
    public void removeRequestFilter(Class<? extends HttpRequestFilter> filterClass) {
        requestFilters.removeIf(filter -> filterClass.isInstance(filter));
        logger.info("Removed request filter: {}", filterClass.getSimpleName());
    }
    
    /**
     * 移除响应过滤器
     * @param filterClass 过滤器类
     */
    public void removeResponseFilter(Class<? extends HttpResponseFilter> filterClass) {
        responseFilters.removeIf(filter -> filterClass.isInstance(filter));
        logger.info("Removed response filter: {}", filterClass.getSimpleName());
    }
    
    /**
     * 应用所有请求过滤器
     * @param request HTTP请求
     * @return 处理后的请求，如果被拒绝则返回null
     */
    public FullHttpRequest applyRequestFilters(FullHttpRequest request) {
        if (request == null) {
            return null;
        }
        
        FullHttpRequest currentRequest = request;
        
        for (HttpRequestFilter filter : requestFilters) {
            try {
                logger.debug("Applying request filter: {}", filter.getName());
                currentRequest = filter.filter(currentRequest);
                
                if (currentRequest == null) {
                    logger.warn("Request filtered out by: {}", filter.getName());
                    return null;
                }
            } catch (Exception e) {
                logger.error("Error in request filter: {}, {}", 
                        filter.getName(), e.getMessage(), e);
                // 过滤器异常时跳过该过滤器，继续处理
                // 可以选择抛出异常或返回null来拒绝请求
            }
        }
        
        return currentRequest;
    }
    
    /**
     * 应用所有响应过滤器
     * @param request 原始HTTP请求
     * @param response HTTP响应
     * @return 处理后的响应，如果被拒绝则返回null
     */
    public FullHttpResponse applyResponseFilters(FullHttpRequest request, FullHttpResponse response) {
        if (response == null) {
            return null;
        }
        
        FullHttpResponse currentResponse = response;
        
        for (HttpResponseFilter filter : responseFilters) {
            try {
                logger.debug("Applying response filter: {}", filter.getName());
                currentResponse = filter.filter(request, currentResponse);
                
                if (currentResponse == null) {
                    logger.warn("Response filtered out by: {}", filter.getName());
                    return null;
                }
            } catch (Exception e) {
                logger.error("Error in response filter: {}, {}", 
                        filter.getName(), e.getMessage(), e);
                // 过滤器异常时跳过该过滤器，继续处理
            }
        }
        
        return currentResponse;
    }
    
    /**
     * 获取所有请求过滤器
     * @return 请求过滤器列表
     */
    public List<HttpRequestFilter> getRequestFilters() {
        return Collections.unmodifiableList(requestFilters);
    }
    
    /**
     * 获取所有响应过滤器
     * @return 响应过滤器列表
     */
    public List<HttpResponseFilter> getResponseFilters() {
        return Collections.unmodifiableList(responseFilters);
    }
    
    /**
     * 清除所有过滤器
     */
    public void clear() {
        requestFilters.clear();
        responseFilters.clear();
        logger.info("Cleared all filters");
    }
    
    /**
     * 对过滤器按优先级排序
     * @param filters 过滤器列表
     */
    private <T extends Filter> void sortFilters(List<T> filters) {
        filters.sort(Comparator.comparingInt(Filter::getOrder));
    }
    
    /**
     * 过滤器基础接口
     */
    public interface Filter {
        /**
         * 获取过滤器名称
         */
        String getName();
        
        /**
         * 获取过滤器优先级
         */
        int getOrder();
    }
}