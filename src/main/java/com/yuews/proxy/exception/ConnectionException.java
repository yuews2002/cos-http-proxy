package com.yuews.proxy.exception;

/**
 * 连接异常，用于表示代理服务器与目标服务器之间的连接问题
 */
public class ConnectionException extends ProxyException {
    /**
     * 构造函数
     * 
     * @param message 错误消息
     */
    public ConnectionException(String message) {
        super(message, 502, false); // Bad Gateway
    }

    /**
     * 构造函数
     * 
     * @param message 错误消息
     * @param cause 异常原因
     */
    public ConnectionException(String message, Throwable cause) {
        super(message, cause, 502, false); // Bad Gateway
    }

    /**
     * 构造函数
     * 
     * @param message 错误消息
     * @param cause 异常原因
     * @param statusCode HTTP状态码
     */
    public ConnectionException(String message, Throwable cause, int statusCode) {
        super(message, cause, statusCode, false);
    }
}
