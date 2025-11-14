package com.yuews.proxy.health;

import com.yuews.proxy.config.ProxyConfig;
import com.yuews.proxy.cos.CosClientManager;
import com.yuews.proxy.monitoring.TrafficMonitor;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaders;
import io.netty.handler.codec.http.HttpRequest;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static io.netty.handler.codec.http.HttpHeaderNames.*;
import static io.netty.handler.codec.http.HttpResponseStatus.INTERNAL_SERVER_ERROR;
import static io.netty.handler.codec.http.HttpResponseStatus.OK;

/**
 * 健康检查处理器，处理健康检查请求并返回系统健康状态
 */
public class HealthCheckHandler {
    private static final Logger logger = LoggerFactory.getLogger(HealthCheckHandler.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String HEALTH_ENDPOINT = "/health";
    private static final String READINESS_ENDPOINT = "/ready";
    
    private final HealthChecker healthChecker;
    private final ProxyConfig config;

    public HealthCheckHandler(ProxyConfig config, CosClientManager cosClientManager, TrafficMonitor trafficMonitor) {
        this.config = config;
        this.healthChecker = new HealthChecker(config, cosClientManager, trafficMonitor);
        
        // 初始化健康检查器
        healthChecker.initialize();
        
        // 如果配置了定期健康检查，则启动定时任务
        if (config.isHealthCheckEnabled()) {
            startPeriodicHealthCheck();
        }
    }

    /**
     * 处理健康检查请求
     */
    public boolean handleHealthCheckRequest(ChannelHandlerContext ctx, HttpRequest request) {
        String uri = request.uri();
        
        // 检查是否是健康检查请求
        if (HEALTH_ENDPOINT.equals(uri) || READINESS_ENDPOINT.equals(uri)) {
            logger.debug("收到健康检查请求: {}", uri);
            
            boolean isReadinessCheck = READINESS_ENDPOINT.equals(uri);
            
            try {
                // 获取健康状态
                HealthChecker.HealthStatus healthStatus = healthChecker.getHealthStatus();
                
                // 准备响应内容
                String responseContent;
                HttpResponseStatus status;
                
                if (isReadinessCheck) {
                    // 就绪检查只返回简单的状态信息
                    status = healthStatus.healthy ? OK : INTERNAL_SERVER_ERROR;
                    responseContent = String.format("{\"status\":\"%s\"}", 
                            healthStatus.healthy ? "UP" : "DOWN");
                } else {
                    // 健康检查返回详细信息
                    status = healthStatus.healthy ? OK : INTERNAL_SERVER_ERROR;
                    responseContent = OBJECT_MAPPER.writeValueAsString(healthStatus);
                }
                
                // 创建HTTP响应
                ByteBuf content = Unpooled.copiedBuffer(responseContent, StandardCharsets.UTF_8);
                FullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status, content);
                
                // 设置响应头
                response.headers().set(CONTENT_TYPE, "application/json");
                response.headers().set(CONTENT_LENGTH, content.readableBytes());
                response.headers().set(CONNECTION, HttpHeaders.Values.KEEP_ALIVE);
                response.headers().set(ACCESS_CONTROL_ALLOW_ORIGIN, "*");
                response.headers().set(ACCESS_CONTROL_ALLOW_METHODS, "GET");
                response.headers().set(ACCESS_CONTROL_MAX_AGE, "86400");
                
                // 发送响应并关闭连接
                ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
                
                logger.debug("健康检查响应: 状态={}, 健康状态={}", status, healthStatus.healthy);
                
                return true; // 已处理请求
            } catch (Exception e) {
                logger.error("处理健康检查请求失败", e);
                
                // 发送错误响应
                try {
                    String errorResponse = "{\"status\":\"ERROR\",\"message\":\"内部服务器错误\"}";
                    ByteBuf errorContent = Unpooled.copiedBuffer(errorResponse, StandardCharsets.UTF_8);
                    FullHttpResponse errorFullResponse = new DefaultFullHttpResponse(
                            HttpVersion.HTTP_1_1, INTERNAL_SERVER_ERROR, errorContent);
                    
                    errorFullResponse.headers().set(CONTENT_TYPE, "application/json");
                    errorFullResponse.headers().set(CONTENT_LENGTH, errorContent.readableBytes());
                    errorFullResponse.headers().set(CONNECTION, HttpHeaders.Values.KEEP_ALIVE);
                    
                    ctx.writeAndFlush(errorFullResponse).addListener(ChannelFutureListener.CLOSE);
                } catch (Exception ex) {
                    logger.error("发送错误响应失败", ex);
                }
                
                return true; // 已处理请求
            }
        }
        
        return false; // 不是健康检查请求，交由其他处理器处理
    }

    /**
     * 启动定期健康检查任务
     */
    private void startPeriodicHealthCheck() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "health-check-scheduler");
            thread.setDaemon(true);
            return thread;
        });
        
        // 默认每60秒检查一次
        long intervalSeconds = 60;
        
        scheduler.scheduleAtFixedRate(() -> {
            try {
                // 执行健康检查
                healthChecker.getHealthStatus();
            } catch (Exception e) {
                logger.error("定期健康检查失败", e);
            }
        }, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
        
        logger.info("定期健康检查任务已启动，间隔: {}秒", intervalSeconds);
    }
}