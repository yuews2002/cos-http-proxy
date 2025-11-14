package com.yuews.proxy.monitoring;

import com.yuews.proxy.config.ProxyConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * 流量监控器，用于收集和统计系统运行时的性能指标
 */
public class TrafficMonitor {
    private static final Logger logger = LoggerFactory.getLogger(TrafficMonitor.class);
    private final ScheduledExecutorService scheduler;
    private final boolean enabled;
    private final long updateIntervalMs;
    
    // 请求统计
    private final LongAdder totalRequests;
    private final LongAdder activeRequests;
    private final LongAdder completedRequests;
    private final AtomicInteger maxActiveRequests;
    
    // 错误统计
    private final LongAdder clientErrors;
    private final LongAdder serverErrors;
    private final LongAdder connectionErrors;
    
    // 流量统计
    private final LongAdder totalBytesRead;
    private final LongAdder totalBytesWritten;
    
    // 时间统计
    private final AtomicLong totalProcessingTime;
    private final AtomicLong minProcessingTime;
    private final AtomicLong maxProcessingTime;
    
    // 图片代理统计
    private final LongAdder imageRequests;
    private final LongAdder imageCacheHits;
    
    // COS相关统计
    private final LongAdder cosRequests;
    private final LongAdder cosErrors;
    
    // 重置时间戳
    private final AtomicLong lastResetTimestamp;

    public TrafficMonitor(ProxyConfig config) {
        this.enabled = config.isMonitoringEnabled();
        this.updateIntervalMs = config.getStatsUpdateIntervalMs();
        
        this.totalRequests = new LongAdder();
        this.activeRequests = new LongAdder();
        this.completedRequests = new LongAdder();
        this.maxActiveRequests = new AtomicInteger(0);
        
        this.clientErrors = new LongAdder();
        this.serverErrors = new LongAdder();
        this.connectionErrors = new LongAdder();
        
        this.totalBytesRead = new LongAdder();
        this.totalBytesWritten = new LongAdder();
        
        this.totalProcessingTime = new AtomicLong(0);
        this.minProcessingTime = new AtomicLong(Long.MAX_VALUE);
        this.maxProcessingTime = new AtomicLong(0);
        
        this.imageRequests = new LongAdder();
        this.imageCacheHits = new LongAdder();
        
        this.cosRequests = new LongAdder();
        this.cosErrors = new LongAdder();
        
        this.lastResetTimestamp = new AtomicLong(System.currentTimeMillis());
        
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "traffic-monitor");
            thread.setDaemon(true);
            return thread;
        });
        
        // 启动定期报告
        if (enabled) {
            startPeriodicReporting();
            logger.info("流量监控器已启动，报告间隔: {}ms", updateIntervalMs);
        }
    }

    /**
     * 记录新请求开始
     */
    public void recordRequestStart() {
        if (!enabled) return;
        
        totalRequests.increment();
        activeRequests.increment();
        
        // 更新最大活跃请求数
        int currentActive;
        int currentMax;
        do {
            currentActive = activeRequests.intValue();
            currentMax = maxActiveRequests.get();
            if (currentActive <= currentMax) break;
        } while (!maxActiveRequests.compareAndSet(currentMax, currentActive));
    }

    /**
     * 记录请求完成
     */
    public void recordRequestComplete(int statusCode, long processingTimeMs, long bytesRead, long bytesWritten) {
        if (!enabled) return;
        
        activeRequests.decrement();
        completedRequests.increment();
        
        // 更新处理时间统计
        updateProcessingTime(processingTimeMs);
        
        // 更新流量统计
        totalBytesRead.add(bytesRead);
        totalBytesWritten.add(bytesWritten);
        
        // 更新错误统计
        if (statusCode >= 400 && statusCode < 500) {
            clientErrors.increment();
        } else if (statusCode >= 500) {
            serverErrors.increment();
        }
    }

    /**
     * 记录连接错误
     */
    public void recordConnectionError() {
        if (!enabled) return;
        connectionErrors.increment();
    }

    /**
     * 记录图片请求
     */
    public void recordImageRequest(boolean cacheHit) {
        if (!enabled) return;
        imageRequests.increment();
        if (cacheHit) {
            imageCacheHits.increment();
        }
    }

    /**
     * 记录COS请求
     */
    public void recordCosRequest(boolean error) {
        if (!enabled) return;
        cosRequests.increment();
        if (error) {
            cosErrors.increment();
        }
    }

    /**
     * 更新处理时间统计
     */
    private void updateProcessingTime(long processingTimeMs) {
        totalProcessingTime.addAndGet(processingTimeMs);
        
        // 更新最小处理时间
        long currentMin;
        do {
            currentMin = minProcessingTime.get();
            if (processingTimeMs >= currentMin) break;
        } while (!minProcessingTime.compareAndSet(currentMin, processingTimeMs));
        
        // 更新最大处理时间
        long currentMax;
        do {
            currentMax = maxProcessingTime.get();
            if (processingTimeMs <= currentMax) break;
        } while (!maxProcessingTime.compareAndSet(currentMax, processingTimeMs));
    }

    /**
     * 启动定期报告
     */
    private void startPeriodicReporting() {
        scheduler.scheduleAtFixedRate(this::generateReport, updateIntervalMs, updateIntervalMs, TimeUnit.MILLISECONDS);
    }

    /**
     * 生成并记录性能报告
     */
    private void generateReport() {
        if (!enabled) return;
        
        long totalReqs = totalRequests.sum();
        long completedReqs = completedRequests.sum();
        long activeReqs = activeRequests.sum();
        long clientErrs = clientErrors.sum();
        long serverErrs = serverErrors.sum();
        long connErrs = connectionErrors.sum();
        long totalTime = totalProcessingTime.get();
        long bytesRead = totalBytesRead.sum();
        long bytesWritten = totalBytesWritten.sum();
        long imgReqs = imageRequests.sum();
        long imgCacheHits = imageCacheHits.sum();
        long cosReqs = cosRequests.sum();
        long cosErrs = cosErrors.sum();
        
        // 计算平均处理时间
        double avgProcessingTime = completedReqs > 0 ? (double) totalTime / completedReqs : 0;
        
        // 计算缓存命中率
        double cacheHitRate = imgReqs > 0 ? (double) imgCacheHits / imgReqs * 100 : 0;
        
        // 计算错误率
        double errorRate = totalReqs > 0 ? (double) (clientErrs + serverErrs + connErrs) / totalReqs * 100 : 0;
        
        // 格式化输出报告
        logger.info("======= 性能监控报告 =======");
        logger.info("总请求数: {}", totalReqs);
        logger.info("已完成请求: {}", completedReqs);
        logger.info("活跃请求数: {}", activeReqs);
        logger.info("最大活跃请求数: {}", maxActiveRequests.get());
        logger.info("平均处理时间: {:.2f}ms", avgProcessingTime);
        logger.info("最小处理时间: {}ms", minProcessingTime.get() == Long.MAX_VALUE ? 0 : minProcessingTime.get());
        logger.info("最大处理时间: {}ms", maxProcessingTime.get());
        logger.info("请求错误率: {:.2f}%", errorRate);
        logger.info("  - 客户端错误: {}", clientErrs);
        logger.info("  - 服务器错误: {}", serverErrs);
        logger.info("  - 连接错误: {}", connErrs);
        logger.info("流量统计:");
        logger.info("  - 读取字节数: {}", formatBytes(bytesRead));
        logger.info("  - 写入字节数: {}", formatBytes(bytesWritten));
        logger.info("图片代理统计:");
        logger.info("  - 图片请求数: {}", imgReqs);
        logger.info("  - 缓存命中数: {}", imgCacheHits);
        logger.info("  - 缓存命中率: {:.2f}%", cacheHitRate);
        logger.info("COS请求统计:");
        logger.info("  - 请求数: {}", cosReqs);
        logger.info("  - 错误数: {}", cosErrs);
        logger.info("===========================");
    }

    /**
     * 获取当前监控数据
     */
    public TrafficStats getCurrentStats() {
        return new TrafficStats(
            totalRequests.sum(),
            activeRequests.sum(),
            completedRequests.sum(),
            maxActiveRequests.get(),
            clientErrors.sum(),
            serverErrors.sum(),
            connectionErrors.sum(),
            totalBytesRead.sum(),
            totalBytesWritten.sum(),
            totalProcessingTime.get(),
            minProcessingTime.get() == Long.MAX_VALUE ? 0 : minProcessingTime.get(),
            maxProcessingTime.get(),
            imageRequests.sum(),
            imageCacheHits.sum(),
            cosRequests.sum(),
            cosErrors.sum(),
            lastResetTimestamp.get()
        );
    }

    /**
     * 重置统计数据
     */
    public void resetStats() {
        totalRequests.reset();
        activeRequests.reset();
        completedRequests.reset();
        maxActiveRequests.set(0);
        clientErrors.reset();
        serverErrors.reset();
        connectionErrors.reset();
        totalBytesRead.reset();
        totalBytesWritten.reset();
        totalProcessingTime.set(0);
        minProcessingTime.set(Long.MAX_VALUE);
        maxProcessingTime.set(0);
        imageRequests.reset();
        imageCacheHits.reset();
        cosRequests.reset();
        cosErrors.reset();
        lastResetTimestamp.set(System.currentTimeMillis());
        
        logger.info("监控统计数据已重置");
    }

    /**
     * 格式化字节数显示
     */
    private String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int unitIndex = 0;
        double size = bytes;
        
        while (size >= 1024 && unitIndex < units.length - 1) {
            size /= 1024;
            unitIndex++;
        }
        
        return String.format("%.2f %s", size, units[unitIndex]);
    }

    /**
     * 关闭监控器
     */
    public void shutdown() {
        scheduler.shutdown();
        try {
            scheduler.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            logger.warn("流量监控器关闭超时", e);
            Thread.currentThread().interrupt();
        }
        logger.info("流量监控器已关闭");
    }

    /**
     * 流量统计数据类
     */
    public static class TrafficStats {
        public final long totalRequests;
        public final long activeRequests;
        public final long completedRequests;
        public final int maxActiveRequests;
        public final long clientErrors;
        public final long serverErrors;
        public final long connectionErrors;
        public final long totalBytesRead;
        public final long totalBytesWritten;
        public final long totalProcessingTime;
        public final long minProcessingTime;
        public final long maxProcessingTime;
        public final long imageRequests;
        public final long imageCacheHits;
        public final long cosRequests;
        public final long cosErrors;
        public final long lastResetTimestamp;

        public TrafficStats(long totalRequests, long activeRequests, long completedRequests,
                           int maxActiveRequests, long clientErrors, long serverErrors,
                           long connectionErrors, long totalBytesRead, long totalBytesWritten,
                           long totalProcessingTime, long minProcessingTime, long maxProcessingTime,
                           long imageRequests, long imageCacheHits, long cosRequests,
                           long cosErrors, long lastResetTimestamp) {
            this.totalRequests = totalRequests;
            this.activeRequests = activeRequests;
            this.completedRequests = completedRequests;
            this.maxActiveRequests = maxActiveRequests;
            this.clientErrors = clientErrors;
            this.serverErrors = serverErrors;
            this.connectionErrors = connectionErrors;
            this.totalBytesRead = totalBytesRead;
            this.totalBytesWritten = totalBytesWritten;
            this.totalProcessingTime = totalProcessingTime;
            this.minProcessingTime = minProcessingTime;
            this.maxProcessingTime = maxProcessingTime;
            this.imageRequests = imageRequests;
            this.imageCacheHits = imageCacheHits;
            this.cosRequests = cosRequests;
            this.cosErrors = cosErrors;
            this.lastResetTimestamp = lastResetTimestamp;
        }
    }
}

