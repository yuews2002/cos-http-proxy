package com.yuews.proxy.exception;

/**
 * 超时异常，用于表示请求超时
 */
public class TimeoutException extends ConnectionException {
    /**
     * 构造函数
     * 
     * @param message 错误消息
     */
    public TimeoutException(String message) {
        super(message); // Gateway Timeout - 使用单参数构造函数
    }

    /**
     * 构造函数
     * 
     * @param message 错误消息
     * @param cause 异常原因
     */
    public TimeoutException(String message, Throwable cause) {
        super(message, cause, 504); // Gateway Timeout
    }
}

