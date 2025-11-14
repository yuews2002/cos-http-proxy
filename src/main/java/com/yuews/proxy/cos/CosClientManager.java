package com.yuews.proxy.cos;

import com.yuews.proxy.config.ProxyConfig;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.auth.COSCredentials;
import com.qcloud.cos.model.GeneratePresignedUrlRequest;
import com.qcloud.cos.region.Region;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.Date;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 腾讯云COS客户端管理器
 * 负责管理COS客户端的创建、维护和资源释放
 */
public class CosClientManager {
    private static final Logger logger = LoggerFactory.getLogger(CosClientManager.class);
    private final ProxyConfig config;
    private COSClient cosClient;
    private final ScheduledExecutorService scheduler;
    private final ConcurrentHashMap<String, String> bucketToRegionMap;

    /**
     * 构造函数
     * @param config 代理配置
     */
    public CosClientManager(ProxyConfig config) {
        this.config = config;
        this.bucketToRegionMap = new ConcurrentHashMap<>();
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "cos-client-maintenance");
            thread.setDaemon(true);
            return thread;
        });
        initializeClient();
        startMaintenanceTask();
    }

    /**
     * 初始化COS客户端
     */
    private void initializeClient() {
        try {
            // 创建COS凭证
            COSCredentials cred = new BasicCOSCredentials(
                    config.getCosSecretId(),
                    config.getCosSecretKey()
            );

            // 设置客户端配置
            ClientConfig clientConfig = new ClientConfig(
                    new Region(config.getCosRegion())
            );
            cache=Caffeine.newBuilder()
                    .expireAfterWrite(config.getPresignedUrlExpirationSeconds()-5, TimeUnit.SECONDS)
                    .maximumSize(1000)
                    .build();

            // 创建COS客户端
            cosClient = new COSClient(cred, clientConfig);
            logger.info("COS client initialized successfully");
        } catch (Exception e) {
            logger.error("Failed to initialize COS client: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to initialize COS client", e);
        }
    }

    /**
     * 启动维护任务
     */
    private void startMaintenanceTask() {
        // 每小时执行一次维护任务
        scheduler.scheduleAtFixedRate(() -> {
            try {
                // 检查客户端连接状态
                if (!isClientHealthy()) {
                    logger.warn("COS client is unhealthy, reinitializing...");
                    shutdownClient();
                    initializeClient();
                }
            } catch (Exception e) {
                logger.error("Error in COS client maintenance task: {}", e.getMessage(), e);
            }
        }, 1, 1, TimeUnit.HOURS);
    }

    /**
     * 检查客户端健康状态
     * @return 是否健康
     */
    public boolean isClientHealthy() {
        try {
            if (cosClient == null) {
                return false;
            }
            // 简单的健康检查，列出存储桶
            cosClient.listBuckets();
            return true;
        } catch (Exception e) {
            logger.error("COS client health check failed: {}", e.getMessage(), e);
            return false;
        }
    }

    Cache<String, String> cache;

    /**
     * 生成预签名URL
     * @param bucketName 存储桶名称
     * @param objectKey 对象键
     * @return 预签名URL
     * @throws Exception 生成URL失败时抛出异常
     */
    public URL generatePresignedUrl(String bucketName, String objectKey) throws Exception {
        if (cosClient == null) {
            throw new IllegalStateException("COS client is not initialized");
        }
        String ifPresent = cache.getIfPresent(bucketName + objectKey);
        if (ifPresent != null) {
            return new URL(ifPresent);
        }

        try {
            // 创建预签名URL请求
            GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(
                    bucketName, 
                    objectKey, 
                    com.qcloud.cos.http.HttpMethodName.GET
            );

            // 设置过期时间
            Date expiration = new Date(System.currentTimeMillis() 
                    + config.getCosPresignedUrlExpirySeconds() * 1000);
            request.setExpiration(expiration);

            // 生成预签名URL
            URL signedUrl = cosClient.generatePresignedUrl(request);
            cache.put(bucketName + objectKey, signedUrl.toString());

            return signedUrl;
        } catch (Exception e) {
            logger.error("Failed to generate presigned URL for {}/{}: {}", 
                    bucketName, objectKey, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 获取COS客户端
     * @return COS客户端实例
     */
    public COSClient getCosClient() {
        if (cosClient == null) {
            synchronized (this) {
                if (cosClient == null) {
                    initializeClient();
                }
            }
        }
        return cosClient;
    }

    /**
     * 关闭客户端
     */
    private void shutdownClient() {
        if (cosClient != null) {
            try {
                cosClient.shutdown();
                logger.info("COS client shutdown successfully");
            } catch (Exception e) {
                logger.error("Error shutting down COS client: {}", e.getMessage(), e);
            }
            cosClient = null;
        }
    }

    /**
     * 关闭管理器
     */
    public void shutdown() {
        logger.info("Shutting down COS client manager...");
        scheduler.shutdown();
        shutdownClient();
        logger.info("COS client manager shutdown completed");
    }
}