package com.yuews.proxy.exception;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 异常处理器，用于统一处理各种异常并返回适当的HTTP响应
 */
public class ExceptionHandler {
    private static final Logger logger = LoggerFactory.getLogger(ExceptionHandler.class);
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * 处理异常并生成HTTP响应
     * 
     * @param ex 发生的异常
     * @return 对应的HTTP响应
     */
    public static FullHttpResponse handleException(Throwable ex) {
        if (ex instanceof ProxyException) {
            return handleProxyException((ProxyException) ex);
        } else {
            return handleGenericException(ex);
        }
    }

    /**
     * 处理代理特定异常
     */
    private static FullHttpResponse handleProxyException(ProxyException ex) {
        int statusCode = ex.getHttpStatusCode();
        String message = ex.getMessage();
        boolean clientError = ex.isClientError();

        // 记录日志 - 客户端错误使用WARN级别，服务器错误使用ERROR级别
        if (clientError) {
            logger.warn("客户端错误 [{}]: {}", statusCode, message);
        } else {
            logger.error("服务器错误 [{}]: {}", statusCode, message, ex);
        }

        // 创建错误响应
        String errorResponseBody = createErrorResponseBody(statusCode, message);
        FullHttpResponse response = new DefaultFullHttpResponse(
                HttpVersion.HTTP_1_1,
                HttpResponseStatus.valueOf(statusCode),
                Unpooled.copiedBuffer(errorResponseBody, StandardCharsets.UTF_8)
        );

        // 设置响应头
        response.headers().set(HttpHeaderNames.CONTENT_TYPE, "application/json; charset=UTF-8");
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, errorResponseBody.length());
        response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
        response.headers().set(HttpHeaderNames.CACHE_CONTROL, "no-store");
        response.headers().set(HttpHeaderNames.PRAGMA, "no-cache");

        return response;
    }

    /**
     * 处理通用异常
     */
    private static FullHttpResponse handleGenericException(Throwable ex) {
        logger.error("未预期的异常", ex);

        // 创建500错误响应
        String errorResponseBody = createErrorResponseBody(
                500, 
                "服务器内部错误，请稍后重试"
        );

        FullHttpResponse response = new DefaultFullHttpResponse(
                HttpVersion.HTTP_1_1,
                HttpResponseStatus.INTERNAL_SERVER_ERROR,
                Unpooled.copiedBuffer(errorResponseBody, StandardCharsets.UTF_8)
        );

        // 设置响应头
        response.headers().set(HttpHeaderNames.CONTENT_TYPE, "application/json; charset=UTF-8");
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, errorResponseBody.length());
        response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
        response.headers().set(HttpHeaderNames.CACHE_CONTROL, "no-store");
        response.headers().set(HttpHeaderNames.PRAGMA, "no-cache");

        return response;
    }

    /**
     * 创建错误响应体JSON字符串
     */
    private static String createErrorResponseBody(int statusCode, String message) {
        String timestamp = LocalDateTime.now().format(FORMATTER);
        String statusMessage = HttpResponseStatus.valueOf(statusCode).reasonPhrase();

        return String.format(
                "{\"timestamp\":\"%s\",\"status\":%d,\"error\":\"%s\",\"message\":\"%s\",\"path\":\"*\"}",
                timestamp,
                statusCode,
                statusMessage,
                escapeJson(message)
        );
    }

    /**
     * 转义JSON字符串中的特殊字符
     */
    private static String escapeJson(String input) {
        if (input == null) {
            return "";
        }
        return input
                .replace("\\", "\\\\")  // 转义反斜杠
                .replace("\"", "\\\"")  // 转义双引号
                .replace("\n", "\\n")    // 转义换行符
                .replace("\r", "\\r")    // 转义回车符
                .replace("\t", "\\t");    // 转义制表符
    }

    /**
     * 创建特定状态码的响应
     * 
     * @param statusCode HTTP状态码
     * @param message 错误消息
     * @return HTTP响应
     */
    public static FullHttpResponse createResponse(int statusCode, String message) {
        String errorResponseBody = createErrorResponseBody(statusCode, message);
        FullHttpResponse response = new DefaultFullHttpResponse(
                HttpVersion.HTTP_1_1,
                HttpResponseStatus.valueOf(statusCode),
                Unpooled.copiedBuffer(errorResponseBody, StandardCharsets.UTF_8)
        );

        // 设置响应头
        response.headers().set(HttpHeaderNames.CONTENT_TYPE, "application/json; charset=UTF-8");
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, errorResponseBody.length());
        response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);

        return response;
    }
}
