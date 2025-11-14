package com.yuews.proxy.config;

import com.typesafe.config.Config;
import com.typesafe.config.ConfigException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 配置验证器，用于验证配置的有效性和完整性
 */
public class ConfigValidator {
    private static final Logger logger = LoggerFactory.getLogger(ConfigValidator.class);
    private final Config config;
    private final List<String> validationErrors;

    public ConfigValidator(Config config) {
        this.config = config;
        this.validationErrors = new ArrayList<>();
    }

    /**
     * 验证所有配置项
     * 
     * @return 验证是否通过
     */
    public boolean validate() {
        validateProxyConfig();
        validateConnectionPoolConfig();
        validateImageProxyConfig();
        validateCosConfig();
        validateLoggingConfig();
        validateMonitoringConfig();
        validateHealthCheckConfig();
        validateSecurityConfig();

        // 输出验证错误信息
        if (!validationErrors.isEmpty()) {
            logger.error("配置验证失败，发现 {} 个错误:", validationErrors.size());
            for (String error : validationErrors) {
                logger.error("  - {}", error);
            }
            return false;
        }

        logger.info("配置验证通过");
        return true;
    }

    /**
     * 获取验证错误列表
     */
    public List<String> getValidationErrors() {
        return validationErrors;
    }

    private void validateProxyConfig() {
        try {
            int port = config.getInt("proxy.port");
            if (port < 1 || port > 65535) {
                validationErrors.add("代理端口必须在1-65535范围内");
            }

            int connectTimeout = config.getInt("proxy.connect-timeout");
            if (connectTimeout <= 0) {
                validationErrors.add("连接超时时间必须大于0");
            }

            int readWriteTimeout = config.getInt("proxy.read-write-timeout");
            if (readWriteTimeout <= 0) {
                validationErrors.add("读写超时时间必须大于0");
            }

            int workerThreads = config.getInt("proxy.worker-threads");
            if (workerThreads < 0) {
                validationErrors.add("工作线程数不能为负数");
            }

            int bossThreads = config.getInt("proxy.boss-threads");
            if (bossThreads <= 0) {
                validationErrors.add("Boss线程数必须大于0");
            }

            int soBacklog = config.getInt("proxy.so-backlog");
            if (soBacklog <= 0) {
                validationErrors.add("TCP backlog大小必须大于0");
            }

        } catch (ConfigException.Missing e) {
            validationErrors.add("缺少必要的代理配置项: " + e.getMessage());
        } catch (ConfigException.WrongType e) {
            validationErrors.add("代理配置项类型错误: " + e.getMessage());
        }
    }

    private void validateConnectionPoolConfig() {
        try {
            int maxPerRoute = config.getInt("proxy.connection-pool.max-connections-per-route");
            if (maxPerRoute <= 0) {
                validationErrors.add("每个路由的最大连接数必须大于0");
            }

            int maxTotal = config.getInt("proxy.connection-pool.max-total-connections");
            if (maxTotal <= 0) {
                validationErrors.add("总最大连接数必须大于0");
            }

            int idleTimeout = config.getInt("proxy.connection-pool.connection-idle-timeout");
            if (idleTimeout <= 0) {
                validationErrors.add("连接空闲超时时间必须大于0");
            }

        } catch (ConfigException.Missing e) {
            validationErrors.add("缺少必要的连接池配置项: " + e.getMessage());
        } catch (ConfigException.WrongType e) {
            validationErrors.add("连接池配置项类型错误: " + e.getMessage());
        }
    }

    private void validateImageProxyConfig() {
        try {
            if (config.getStringList("image-proxy.domain-whitelist").isEmpty()) {
                logger.warn("图片域名白名单为空，将允许所有域名");
            }

            if (config.getStringList("image-proxy.image-extensions").isEmpty()) {
                validationErrors.add("图片扩展名列表不能为空");
            }

            int processingThreads = config.getInt("image-proxy.processing-threads");
            if (processingThreads <= 0) {
                validationErrors.add("图片处理线程数必须大于0");
            }

        } catch (ConfigException.Missing e) {
            validationErrors.add("缺少必要的图片代理配置项: " + e.getMessage());
        } catch (ConfigException.WrongType e) {
            validationErrors.add("图片代理配置项类型错误: " + e.getMessage());
        }
    }

    private void validateCosConfig() {
        try {
            String secretId = config.getString("cos.secret-id");
            String secretKey = config.getString("cos.secret-key");
            
            if (secretId.equals("your-secret-id") || secretKey.equals("your-secret-key")) {
                logger.warn("使用默认的COS密钥，建议在生产环境中配置实际的密钥");
            }

            String region = config.getString("cos.region");
            if (region.isEmpty()) {
                validationErrors.add("COS地域不能为空");
            }

            String defaultBucket = config.getString("cos.default-bucket");
            if (defaultBucket.equals("your-bucket-name")) {
                logger.warn("使用默认的COS存储桶，建议在生产环境中配置实际的存储桶");
            }

            int presignedExpiration = config.getInt("cos.presigned-url-expiration");
            if (presignedExpiration <= 0) {
                validationErrors.add("预签名URL过期时间必须大于0");
            }

            int timeout = config.getInt("cos.timeout");
            if (timeout <= 0) {
                validationErrors.add("COS操作超时时间必须大于0");
            }

        } catch (ConfigException.Missing e) {
            validationErrors.add("缺少必要的COS配置项: " + e.getMessage());
        } catch (ConfigException.WrongType e) {
            validationErrors.add("COS配置项类型错误: " + e.getMessage());
        }
    }

    private void validateLoggingConfig() {
        try {
            String level = config.getString("logging.level");
            if (!isValidLogLevel(level)) {
                validationErrors.add("无效的日志级别: " + level);
            }

            String file = config.getString("logging.file");
            if (file.isEmpty()) {
                validationErrors.add("日志文件路径不能为空");
            }

            if (config.hasPath("logging.access-log.enabled") && config.getBoolean("logging.access-log.enabled")) {
                String accessLogPath = config.getString("logging.access-log.path");
                if (accessLogPath.isEmpty()) {
                    validationErrors.add("访问日志文件路径不能为空");
                }
            }

        } catch (ConfigException.Missing e) {
            validationErrors.add("缺少必要的日志配置项: " + e.getMessage());
        } catch (ConfigException.WrongType e) {
            validationErrors.add("日志配置项类型错误: " + e.getMessage());
        }
    }

    private void validateMonitoringConfig() {
        try {
            if (config.hasPath("monitoring.enable-stats")) {
                int updateInterval = config.getInt("monitoring.stats-update-interval");
                if (updateInterval <= 0) {
                    validationErrors.add("统计更新间隔必须大于0");
                }
            }

        } catch (ConfigException.Missing e) {
            // 监控配置为可选，忽略缺失错误
        } catch (ConfigException.WrongType e) {
            validationErrors.add("监控配置项类型错误: " + e.getMessage());
        }
    }

    private void validateHealthCheckConfig() {
        try {
            if (config.hasPath("health-check.enabled") && config.getBoolean("health-check.enabled")) {
                String path = config.getString("health-check.path");
                if (path.isEmpty()) {
                    validationErrors.add("健康检查路径不能为空");
                } else if (!path.startsWith("/")) {
                    validationErrors.add("健康检查路径必须以/开头");
                }
            }

        } catch (ConfigException.Missing e) {
            // 健康检查配置为可选，忽略缺失错误
        } catch (ConfigException.WrongType e) {
            validationErrors.add("健康检查配置项类型错误: " + e.getMessage());
        }
    }

    private void validateSecurityConfig() {
        try {
            if (config.hasPath("security.rate-limiting.enabled") && config.getBoolean("security.rate-limiting.enabled")) {
                int maxRequests = config.getInt("security.rate-limiting.max-requests-per-second");
                if (maxRequests <= 0) {
                    validationErrors.add("每秒最大请求数必须大于0");
                }
            }

        } catch (ConfigException.Missing e) {
            // 安全配置为可选，忽略缺失错误
        } catch (ConfigException.WrongType e) {
            validationErrors.add("安全配置项类型错误: " + e.getMessage());
        }
    }

    private boolean isValidLogLevel(String level) {
        String[] validLevels = {"TRACE", "DEBUG", "INFO", "WARN", "ERROR", "FATAL"};
        for (String validLevel : validLevels) {
            if (validLevel.equalsIgnoreCase(level)) {
                return true;
            }
        }
        return false;
    }
}


