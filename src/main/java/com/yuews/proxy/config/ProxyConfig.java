package com.yuews.proxy.config;

import com.typesafe.config.Config;
import com.typesafe.config.ConfigFactory;
import java.util.List;

public class ProxyConfig {
    private static final ProxyConfig INSTANCE = new ProxyConfig();
    private final Config config;

    private ProxyConfig() {
        this.config = ConfigFactory.load();
    }

    public static ProxyConfig getInstance() {
        return INSTANCE;
    }

    // 代理服务配置
    public int getProxyPort() {
        return config.getInt("proxy.port");
    }
    
    public int getBossThreads() {
        return config.hasPath("proxy.boss-threads") ? 
                config.getInt("proxy.boss-threads") : 2;
    }

    public int getConnectTimeoutMs() {
        return config.getInt("proxy.connect-timeout");
    }

    public int getReadWriteTimeoutMs() {
        return config.getInt("proxy.read-write-timeout");
    }

    public int getWorkerThreads() {
        int threads = config.getInt("proxy.worker-threads");
        return threads <= 0 ? Runtime.getRuntime().availableProcessors() : threads;
    }
    
    public boolean isReuseAddress() {
        return config.hasPath("proxy.reuse-address") ? 
                config.getBoolean("proxy.reuse-address") : true;
    }
    
    public int getSoBacklog() {
        return config.hasPath("proxy.so-backlog") ? 
                config.getInt("proxy.so-backlog") : 1024;
    }

    // 连接池配置
    public int getMaxConnectionsPerRoute() {
        return config.getInt("proxy.connection-pool.max-connections-per-route");
    }
    
    // 为了兼容其他代码
    public int getMaxConnectionsPerHost() {
        return getMaxConnectionsPerRoute();
    }

    public int getMaxTotalConnections() {
        return config.getInt("proxy.connection-pool.max-total-connections");
    }

    public long getConnectionIdleTimeoutMs() {
        return config.getLong("proxy.connection-pool.connection-idle-timeout");
    }

    // 图片代理配置
    public List<String> getDomainWhitelist() {
        return config.getStringList("image-proxy.domain-whitelist");
    }
    
    // 为了兼容其他代码
    public List<String> getImageDomainWhitelist() {
        return getDomainWhitelist();
    }

    public List<String> getImageExtensions() {
        return config.getStringList("image-proxy.image-extensions");
    }
    
    public int getImageProcessingThreads() {
        return config.hasPath("image-proxy.processing-threads") ? 
                config.getInt("image-proxy.processing-threads") : 10;
    }

    // COS配置
    public String getCosSecretId() {
        return config.getString("cos.secret-id");
    }

    public String getCosSecretKey() {
        return config.getString("cos.secret-key");
    }

    public String getCosRegion() {
        return config.getString("cos.region");
    }

    public String getDefaultBucket() {
        return config.getString("cos.default-bucket");
    }
    
    // 为了兼容其他代码
    public String getCosBucketName() {
        return getDefaultBucket();
    }

    public long getPresignedUrlExpirationSeconds() {
        return config.getLong("cos.presigned-url-expiration");
    }
    
    // 为了兼容其他代码
    public int getCosPresignedUrlExpirySeconds() {
        return (int) getPresignedUrlExpirationSeconds();
    }

    public int getCosTimeoutMs() {
        return config.getInt("cos.timeout");
    }

    // 缓存配置
    public String getCacheControlHeader() {
        return config.hasPath("proxy.cache-control-header") ? 
                config.getString("proxy.cache-control-header") : "public, max-age=3600";
    }
    
    // 健康检查配置
    public boolean isHealthCheckEnabled() {
        return config.hasPath("health-check.enabled") ? 
                config.getBoolean("health-check.enabled") : true;
    }
    
    public String getHealthCheckPath() {
        return config.hasPath("health-check.path") ? 
                config.getString("health-check.path") : "/health";
    }

    // 日志配置
    public String getLogLevel() {
        return config.getString("logging.level");
    }

    public String getLogFile() {
        return config.getString("logging.file");
    }
    
    public boolean isAccessLogEnabled() {
        return config.hasPath("logging.access-log.enabled") ? 
                config.getBoolean("logging.access-log.enabled") : true;
    }
    
    public String getAccessLogPath() {
        return config.hasPath("logging.access-log.path") ? 
                config.getString("logging.access-log.path") : "logs/access.log";
    }

    // 监控配置
    public boolean isStatsEnabled() {
        return config.getBoolean("monitoring.enable-stats");
    }
    
    public boolean isMonitoringEnabled() {
        return isStatsEnabled();
    }

    public long getStatsUpdateIntervalMs() {
        return config.getLong("monitoring.stats-update-interval");
    }
    
    public int getMonitoringIntervalSeconds() {
        return (int) (getStatsUpdateIntervalMs() / 1000);
    }
//
//    // 安全配置
    public boolean isAllowConnectMethod() {
        return config.hasPath("security.allow-connect-method") ?
                config.getBoolean("security.allow-connect-method") : true;
    }
//
    // SSL/TLS配置
    public boolean isSslEnabled() {
        return config.hasPath("security.ssl.enabled") ?
                config.getBoolean("security.ssl.enabled") : false;
    }

    public String getCertificatePath() {
        return config.hasPath("security.ssl.certificate-path") ?
                config.getString("security.ssl.certificate-path") : "conf/ssl/cert.pem";
    }

    public String getPrivateKeyPath() {
        return config.hasPath("security.ssl.private-key-path") ?
                config.getString("security.ssl.private-key-path") : "conf/ssl/key.pem";
    }

    public List<String> getSslProtocols() {
        return config.hasPath("security.ssl.protocols") ?
                config.getStringList("security.ssl.protocols") : List.of("TLSv1.2", "TLSv1.3");
    }

    public long getSslSessionTimeout() {
        return config.hasPath("security.ssl.session-timeout") ?
                config.getLong("security.ssl.session-timeout") : 3600;
    }

    public boolean isEnableRateLimiting() {
        return config.hasPath("security.rate-limiting.enabled") ?
                config.getBoolean("security.rate-limiting.enabled") : false;
    }

    public int getMaxRequestsPerSecond() {
        return config.hasPath("security.rate-limiting.max-requests-per-second") ?
                config.getInt("security.rate-limiting.max-requests-per-second") : 100;
    }
//
    @Override
    public String toString() {
        // 避免打印敏感信息
        return "ProxyConfig{" +
                "proxyPort=" + getProxyPort() +
                ", bossThreads=" + getBossThreads() +
                ", workerThreads=" + getWorkerThreads() +
                ", connectTimeoutMs=" + getConnectTimeoutMs() +
                ", readWriteTimeoutMs=" + getReadWriteTimeoutMs() +
                ", cosRegion='" + getCosRegion() + '\'' +
                ", cosBucketName='" + getCosBucketName() + '\'' +
                ", imageDomainWhitelist=" + getImageDomainWhitelist() +
                '}';
    }
}
