package com.yuews.proxy.exception;

/**
 * 认证异常，用于表示访问控制和权限相关的错误
 */
public class AuthenticationException extends ProxyException {
    /**
     * 构造函数 - 默认401 Unauthorized
     * 
     * @param message 错误消息
     */
    public AuthenticationException(String message) {
        super(message, 401, true); // Unauthorized
    }

    /**
     * 构造函数 - 默认401 Unauthorized
     * 
     * @param message 错误消息
     * @param cause 异常原因
     */
    public AuthenticationException(String message, Throwable cause) {
        super(message, cause, 401, true); // Unauthorized
    }

    /**
     * 构造函数 - 允许指定状态码
     * 
     * @param message 错误消息
     * @param statusCode HTTP状态码 (通常是401或403)
     */
    public AuthenticationException(String message, int statusCode) {
        super(message, statusCode, true);
    }

    /**
     * 构造函数 - 允许指定状态码
     * 
     * @param message 错误消息
     * @param cause 异常原因
     * @param statusCode HTTP状态码 (通常是401或403)
     */
    public AuthenticationException(String message, Throwable cause, int statusCode) {
        super(message, cause, statusCode, true);
    }
}
