package com.yuews.proxy.exception;

/**
 * 代理服务器基础异常类
 */
public class ProxyException extends RuntimeException {
    private final int httpStatusCode;
    private final boolean clientError;

    /**
     * 构造函数
     * 
     * @param message 错误消息
     * @param httpStatusCode HTTP状态码
     * @param clientError 是否为客户端错误
     */
    public ProxyException(String message, int httpStatusCode, boolean clientError) {
        super(message);
        this.httpStatusCode = httpStatusCode;
        this.clientError = clientError;
    }

    /**
     * 构造函数
     * 
     * @param message 错误消息
     * @param cause 异常原因
     * @param httpStatusCode HTTP状态码
     * @param clientError 是否为客户端错误
     */
    public ProxyException(String message, Throwable cause, int httpStatusCode, boolean clientError) {
        super(message, cause);
        this.httpStatusCode = httpStatusCode;
        this.clientError = clientError;
    }

    /**
     * 获取HTTP状态码
     */
    public int getHttpStatusCode() {
        return httpStatusCode;
    }

    /**
     * 判断是否为客户端错误
     */
    public boolean isClientError() {
        return clientError;
    }
}
