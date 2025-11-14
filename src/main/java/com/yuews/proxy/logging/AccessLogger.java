package com.yuews.proxy.logging;

import com.yuews.proxy.config.ProxyConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 访问日志记录器，用于记录所有HTTP请求的详细信息
 */
public class AccessLogger {
    private static final Logger logger = LoggerFactory.getLogger(AccessLogger.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final Set<String> SENSITIVE_HEADERS = new HashSet<>(Arrays.asList(
            "Authorization", "Proxy-Authorization", "Cookie", "Set-Cookie"
    ));

    private final ScheduledExecutorService scheduler;
    private final AtomicBoolean running;
    private final String logFilePath;
    private final boolean enabled;
    private final Logger slf4jLogger;

    public AccessLogger(ProxyConfig config) {
        this.enabled = config.isAccessLogEnabled();
        this.logFilePath = config.getAccessLogPath();
        this.running = new AtomicBoolean(false);
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "access-log-writer");
            thread.setDaemon(true);
            return thread;
        });
        this.slf4jLogger = LoggerFactory.getLogger("com.example.proxy.access");

        // 初始化日志目录
        if (enabled && logFilePath != null && !logFilePath.isEmpty()) {
            try {
                Path logDir = Paths.get(logFilePath).getParent();
                if (logDir != null && !Files.exists(logDir)) {
                    Files.createDirectories(logDir);
                    logger.info("创建访问日志目录: {}", logDir);
                }
                running.set(true);
            } catch (IOException e) {
                logger.error("无法创建访问日志目录", e);
                running.set(false);
            }
        }
    }

    /**
     * 记录访问日志
     * 
     * @param clientIp 客户端IP
     * @param method HTTP方法
     * @param uri 请求URI
     * @param protocol 协议版本
     * @param statusCode 响应状态码
     * @param responseSize 响应大小
     * @param processingTime 处理时间（毫秒）
     * @param userAgent 用户代理
     * @param referer 来源页面
     */
    public void logAccess(String clientIp, String method, String uri, String protocol,
                          int statusCode, long responseSize, long processingTime,
                          String userAgent, String referer) {
        if (!enabled || !running.get()) {
            return;
        }

        final String logEntry = formatLogEntry(clientIp, method, uri, protocol, 
                statusCode, responseSize, processingTime, userAgent, referer);

        // 使用异步方式写入日志
        scheduler.submit(() -> {
            try {
                // 同时输出到SLF4J和文件
                slf4jLogger.info(logEntry);
                if (logFilePath != null && !logFilePath.isEmpty()) {
                    Files.writeString(Paths.get(logFilePath), logEntry + System.lineSeparator(),
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                }
            } catch (IOException e) {
                logger.error("写入访问日志失败", e);
            }
        });
    }

    /**
     * 格式化日志条目
     */
    private String formatLogEntry(String clientIp, String method, String uri, String protocol,
                                int statusCode, long responseSize, long processingTime,
                                String userAgent, String referer) {
        String timestamp = LocalDateTime.now().format(DATE_FORMATTER);
        
        // 转义可能导致日志格式混乱的字符
        userAgent = sanitizeLogValue(userAgent);
        referer = sanitizeLogValue(referer);
        uri = sanitizeLogValue(uri);

        return String.format("%s | %s | %s %s %s | %d | %d | %dms | User-Agent: %s | Referer: %s",
                timestamp,
                clientIp,
                method,
                uri,
                protocol,
                statusCode,
                responseSize,
                processingTime,
                userAgent,
                referer
        );
    }

    /**
     * 清理日志值，移除可能导致格式混乱的字符
     */
    private String sanitizeLogValue(String value) {
        if (value == null || value.isEmpty()) {
            return "-";
        }
        // 移除换行符和制表符，替换为空格
        return value.replaceAll("[\\n\\r\\t]", " ").trim();
    }

    /**
     * 清理敏感头信息
     * 
     * @param headerName 头信息名称
     * @return 是否为敏感头
     */
    public static boolean isSensitiveHeader(String headerName) {
        return headerName != null && SENSITIVE_HEADERS.contains(headerName);
    }

    /**
     * 清理敏感头值
     * 
     * @param headerName 头信息名称
     * @param headerValue 头信息值
     * @return 清理后的头信息值
     */
    public static String sanitizeHeader(String headerName, String headerValue) {
        if (isSensitiveHeader(headerName)) {
            return "[REDACTED]";
        }
        return headerValue;
    }

    /**
     * 关闭日志记录器
     */
    public void shutdown() {
        running.set(false);
        scheduler.shutdown();
        try {
            scheduler.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            logger.warn("访问日志记录器关闭超时", e);
            Thread.currentThread().interrupt();
        }
        logger.info("访问日志记录器已关闭");
    }
}

