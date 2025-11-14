package com.yuews.proxy.health;

import com.yuews.proxy.config.ProxyConfig;
import com.yuews.proxy.cos.CosClientManager;
import com.yuews.proxy.monitoring.TrafficMonitor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 健康检查器，用于检查系统各组件的健康状态
 */
public class HealthChecker {
    private static final Logger logger = LoggerFactory.getLogger(HealthChecker.class);
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    
    private final ProxyConfig config;
    private final CosClientManager cosClientManager;
    private final TrafficMonitor trafficMonitor;
    private final AtomicBoolean started;
    private final Map<String, ComponentStatus> componentStatusMap;
    private long startTimeMillis;

    public HealthChecker(ProxyConfig config, CosClientManager cosClientManager, TrafficMonitor trafficMonitor) {
        this.config = config;
        this.cosClientManager = cosClientManager;
        this.trafficMonitor = trafficMonitor;
        this.started = new AtomicBoolean(false);
        this.componentStatusMap = new HashMap<>();
        this.startTimeMillis = 0;
    }

    /**
     * 初始化健康检查器
     */
    public void initialize() {
        if (started.compareAndSet(false, true)) {
            startTimeMillis = System.currentTimeMillis();
            logger.info("健康检查器已初始化");
        }
    }

    /**
     * 获取系统健康状态
     */
    public HealthStatus getHealthStatus() {
        boolean overallHealthy = true;
        Map<String, ComponentStatus> components = new HashMap<>();
        
        // 检查核心组件状态
        ComponentStatus proxyStatus = checkProxyStatus();
        ComponentStatus cosStatus = checkCosStatus();
        ComponentStatus memoryStatus = checkMemoryStatus();
        
        components.put("proxy", proxyStatus);
        components.put("cos", cosStatus);
        components.put("memory", memoryStatus);
        
        // 检查是否有任何组件不健康
        for (ComponentStatus status : components.values()) {
            if (!status.isHealthy()) {
                overallHealthy = false;
                break;
            }
        }
        
        // 获取系统统计信息
        SystemStats systemStats = getSystemStats();
        
        return new HealthStatus(
            overallHealthy,
            LocalDateTime.now().format(FORMATTER),
            components,
            systemStats,
            getUptime()
        );
    }

    /**
     * 检查代理服务状态
     */
    private ComponentStatus checkProxyStatus() {
        if (!started.get()) {
            return new ComponentStatus(false, "代理服务未启动");
        }
        return new ComponentStatus(true, "代理服务运行正常");
    }

    /**
     * 检查COS连接状态
     */
    private ComponentStatus checkCosStatus() {
        try {
            if (cosClientManager != null) {
                boolean cosHealthy = cosClientManager.isClientHealthy();
                return cosHealthy ? 
                    new ComponentStatus(true, "COS连接正常") : 
                    new ComponentStatus(false, "COS连接异常");
            } else {
                return new ComponentStatus(true, "COS客户端未初始化");
            }
        } catch (Exception e) {
            logger.warn("COS健康检查失败", e);
            return new ComponentStatus(false, "COS健康检查异常: " + e.getMessage());
        }
    }

    /**
     * 检查内存状态
     */
    private ComponentStatus checkMemoryStatus() {
        Runtime runtime = Runtime.getRuntime();
        long usedMemory = runtime.totalMemory() - runtime.freeMemory();
        long maxMemory = runtime.maxMemory();
        double memoryUsage = (double) usedMemory / maxMemory * 100;
        
        // 当内存使用率超过90%时认为不健康
        boolean healthy = memoryUsage < 90.0;
        String message = String.format("内存使用: %.2f%% (%.2f MB / %.2f MB)",
            memoryUsage, 
            usedMemory / (1024 * 1024),
            maxMemory / (1024 * 1024));
        
        if (!healthy) {
            logger.warn("内存使用率过高: {}", message);
        }
        
        return new ComponentStatus(healthy, message);
    }

    /**
     * 获取系统统计信息
     */
    private SystemStats getSystemStats() {
        // 获取JVM信息
        String jvmVersion = System.getProperty("java.version");
        String jvmVendor = System.getProperty("java.vendor");
        String osName = System.getProperty("os.name");
        String osArch = System.getProperty("os.arch");
        String osVersion = System.getProperty("os.version");
        int availableProcessors = Runtime.getRuntime().availableProcessors();
        
        // 获取流量统计（如果监控已启用）
        TrafficStatsProxy trafficStats = null;
        if (trafficMonitor != null) {
            try {
                TrafficMonitor.TrafficStats stats = trafficMonitor.getCurrentStats();
                trafficStats = new TrafficStatsProxy(
                    stats.totalRequests,
                    stats.activeRequests,
                    stats.completedRequests,
                    stats.maxActiveRequests,
                    stats.clientErrors + stats.serverErrors + stats.connectionErrors
                );
            } catch (Exception e) {
                logger.warn("获取流量统计失败", e);
            }
        }
        
        return new SystemStats(
            jvmVersion,
            jvmVendor,
            osName,
            osArch,
            osVersion,
            availableProcessors,
            trafficStats
        );
    }

    /**
     * 获取系统运行时间
     */
    private String getUptime() {
        if (startTimeMillis == 0) {
            return "0ms";
        }
        
        long uptimeMillis = System.currentTimeMillis() - startTimeMillis;
        
        // 格式化运行时间
        if (uptimeMillis < 1000) {
            return uptimeMillis + "ms";
        } else if (uptimeMillis < 60 * 1000) {
            return String.format("%.2fs", uptimeMillis / 1000.0);
        } else if (uptimeMillis < 60 * 60 * 1000) {
            long minutes = uptimeMillis / (60 * 1000);
            long seconds = (uptimeMillis % (60 * 1000)) / 1000;
            return minutes + "m " + seconds + "s";
        } else {
            long hours = uptimeMillis / (60 * 60 * 1000);
            long minutes = (uptimeMillis % (60 * 60 * 1000)) / (60 * 1000);
            return hours + "h " + minutes + "m";
        }
    }

    /**
     * 健康状态类
     */
    public static class HealthStatus {
        public final boolean healthy;
        public final String timestamp;
        public final Map<String, ComponentStatus> components;
        public final SystemStats systemStats;
        public final String uptime;

        public HealthStatus(boolean healthy, String timestamp, Map<String, ComponentStatus> components,
                          SystemStats systemStats, String uptime) {
            this.healthy = healthy;
            this.timestamp = timestamp;
            this.components = components;
            this.systemStats = systemStats;
            this.uptime = uptime;
        }
    }

    /**
     * 组件状态类
     */
    public static class ComponentStatus {
        public final boolean healthy;
        public final String message;

        public ComponentStatus(boolean healthy, String message) {
            this.healthy = healthy;
            this.message = message;
        }

        public boolean isHealthy() {
            return healthy;
        }
    }

    /**
     * 系统统计信息类
     */
    public static class SystemStats {
        public final String jvmVersion;
        public final String jvmVendor;
        public final String osName;
        public final String osArch;
        public final String osVersion;
        public final int availableProcessors;
        public final TrafficStatsProxy trafficStats;

        public SystemStats(String jvmVersion, String jvmVendor, String osName, String osArch, String osVersion,
                          int availableProcessors, TrafficStatsProxy trafficStats) {
            this.jvmVersion = jvmVersion;
            this.jvmVendor = jvmVendor;
            this.osName = osName;
            this.osArch = osArch;
            this.osVersion = osVersion;
            this.availableProcessors = availableProcessors;
            this.trafficStats = trafficStats;
        }
    }

    /**
     * 流量统计代理类
     */
    public static class TrafficStatsProxy {
        public final long totalRequests;
        public final long activeRequests;
        public final long completedRequests;
        public final int maxActiveRequests;
        public final long totalErrors;

        public TrafficStatsProxy(long totalRequests, long activeRequests, long completedRequests,
                               int maxActiveRequests, long totalErrors) {
            this.totalRequests = totalRequests;
            this.activeRequests = activeRequests;
            this.completedRequests = completedRequests;
            this.maxActiveRequests = maxActiveRequests;
            this.totalErrors = totalErrors;
        }
    }
}

