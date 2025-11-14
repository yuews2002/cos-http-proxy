package com.yuews.proxy.config;

import com.typesafe.config.Config;
import com.typesafe.config.ConfigException;
import com.typesafe.config.ConfigFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.file.Paths;

/**
 * 配置加载器
 * 负责从配置文件加载配置，并提供配置验证功能
 */
public class ConfigLoader {
    private static final Logger logger = LoggerFactory.getLogger(ConfigLoader.class);
    
    // 默认配置文件路径
    private static final String DEFAULT_CONFIG_FILE = "application.conf";
    private static final String CONFIG_DIR_ENV = "CONFIG_DIR";
    
    private Config config;
    private boolean isLoaded = false;
    
    /**
     * 构造函数
     */
    public ConfigLoader() {
        this.config = null;
    }
    
    /**
     * 加载配置
     * @return 是否加载成功
     */
    public boolean load() {
        try {
            // 尝试从环境变量指定的目录加载配置
            String configDir = System.getenv(CONFIG_DIR_ENV);
            Config loadedConfig;
            
            if (configDir != null && !configDir.isEmpty()) {
                File configFile = Paths.get(configDir, DEFAULT_CONFIG_FILE).toFile();
                if (configFile.exists() && configFile.isFile()) {
                    logger.info("Loading config from environment path: {}", configFile.getAbsolutePath());
                    loadedConfig = ConfigFactory.parseFile(configFile)
                            .withFallback(ConfigFactory.parseResourcesAnySyntax(DEFAULT_CONFIG_FILE))
                            .withFallback(ConfigFactory.load())
                            .resolve();
                } else {
                    logger.warn("Config file not found in environment path: {}, using default", configFile.getAbsolutePath());
                    loadedConfig = loadDefaultConfig();
                }
            } else {
                // 尝试从当前目录加载
                File configFile = new File(DEFAULT_CONFIG_FILE);
                if (configFile.exists() && configFile.isFile()) {
                    logger.info("Loading config from current directory: {}", configFile.getAbsolutePath());
                    loadedConfig = ConfigFactory.parseFile(configFile)
                            .withFallback(ConfigFactory.parseResourcesAnySyntax(DEFAULT_CONFIG_FILE))
                            .withFallback(ConfigFactory.load())
                            .resolve();
                } else {
                    // 使用默认配置
                    logger.info("Loading default config from resources");
                    loadedConfig = loadDefaultConfig();
                }
            }
            
            this.config = loadedConfig;
            this.isLoaded = true;
            
            // 验证配置
            validateConfig();
            
            logger.info("Configuration loaded successfully");
            return true;
            
        } catch (Exception e) {
            logger.error("Failed to load configuration: {}", e.getMessage(), e);
            this.isLoaded = false;
            return false;
        }
    }
    
    /**
     * 加载默认配置
     * @return 默认配置
     */
    private Config loadDefaultConfig() {
        return ConfigFactory.parseResourcesAnySyntax(DEFAULT_CONFIG_FILE)
                .withFallback(ConfigFactory.parseResources("default.conf"))
                .withFallback(ConfigFactory.load())
                .resolve();
    }
    
    /**
     * 验证配置的有效性
     * @throws ConfigException 配置验证失败时抛出异常
     */
    private void validateConfig() throws ConfigException {
        // 验证必需的配置项
        validateRequiredFields();
        
        // 验证配置值的合理性
        validateConfigValues();
        
        logger.debug("Configuration validation passed");
    }
    
    /**
     * 验证必需的配置字段
     * @throws ConfigException 缺少必需字段时抛出异常
     */
    private void validateRequiredFields() throws ConfigException {
        // 代理服务必需配置
        config.getInt("proxy.port");
        config.getInt("proxy.connect-timeout");
        config.getInt("proxy.read-write-timeout");
        config.getInt("proxy.worker-threads");
        
        // 连接池必需配置
        config.getInt("proxy.connection-pool.max-connections-per-route");
        config.getInt("proxy.connection-pool.max-total-connections");
        config.getLong("proxy.connection-pool.connection-idle-timeout");
        
        // 图片代理必需配置
        config.getStringList("image-proxy.domain-whitelist");
        config.getStringList("image-proxy.image-extensions");
        
        // COS必需配置
        config.getString("cos.secret-id");
        config.getString("cos.secret-key");
        config.getString("cos.region");
        config.getString("cos.default-bucket");
        config.getLong("cos.presigned-url-expiration");
        config.getInt("cos.timeout");
        
        // 日志必需配置
        config.getString("logging.level");
        config.getString("logging.file");
        
        // 监控必需配置
        config.getBoolean("monitoring.enable-stats");
        config.getLong("monitoring.stats-update-interval");
        
        logger.debug("Required fields validation passed");
    }
    
    /**
     * 验证配置值的合理性
     * @throws ConfigException 配置值不合理时抛出异常
     */
    private void validateConfigValues() throws ConfigException {
        // 验证端口号
        int port = config.getInt("proxy.port");
        if (port < 1 || port > 65535) {
            throw new ConfigException.BadValue("proxy.port", "Port must be between 1 and 65535");
        }
        
        // 验证超时时间
        if (config.getInt("proxy.connect-timeout") < 0) {
            throw new ConfigException.BadValue("proxy.connect-timeout", "Connect timeout must be non-negative");
        }
        
        if (config.getInt("proxy.read-write-timeout") < 0) {
            throw new ConfigException.BadValue("proxy.read-write-timeout", "Read-write timeout must be non-negative");
        }
        
        // 验证连接池配置
        if (config.getInt("proxy.connection-pool.max-connections-per-route") < 0) {
            throw new ConfigException.BadValue("proxy.connection-pool.max-connections-per-route", "Must be non-negative");
        }
        
        if (config.getInt("proxy.connection-pool.max-total-connections") < 0) {
            throw new ConfigException.BadValue("proxy.connection-pool.max-total-connections", "Must be non-negative");
        }
        
        // 验证COS相关配置
        if (config.getLong("cos.presigned-url-expiration") < 0) {
            throw new ConfigException.BadValue("cos.presigned-url-expiration", "Must be non-negative");
        }
        
        logger.debug("Config values validation passed");
    }
    
    /**
     * 获取配置对象
     * @return 配置对象
     */
    public Config getConfig() {
        if (!isLoaded) {
            throw new IllegalStateException("Configuration not loaded yet");
        }
        return config;
    }
    
    /**
     * 是否已加载配置
     * @return 是否已加载
     */
    public boolean isLoaded() {
        return isLoaded;
    }
    
    /**
     * 重新加载配置
     * @return 是否重新加载成功
     */
    public boolean reload() {
        logger.info("Reloading configuration");
        return load();
    }
    
    /**
     * 获取字符串配置项，如果不存在则返回默认值
     * @param path 配置路径
     * @param defaultValue 默认值
     * @return 配置值
     */
    public String getString(String path, String defaultValue) {
        try {
            return config.hasPath(path) ? config.getString(path) : defaultValue;
        } catch (Exception e) {
            logger.warn("Failed to get string config '{}', using default: {}", path, defaultValue, e);
            return defaultValue;
        }
    }
    
    /**
     * 获取整数配置项，如果不存在则返回默认值
     * @param path 配置路径
     * @param defaultValue 默认值
     * @return 配置值
     */
    public int getInt(String path, int defaultValue) {
        try {
            return config.hasPath(path) ? config.getInt(path) : defaultValue;
        } catch (Exception e) {
            logger.warn("Failed to get int config '{}', using default: {}", path, defaultValue, e);
            return defaultValue;
        }
    }
    
    /**
     * 获取布尔配置项，如果不存在则返回默认值
     * @param path 配置路径
     * @param defaultValue 默认值
     * @return 配置值
     */
    public boolean getBoolean(String path, boolean defaultValue) {
        try {
            return config.hasPath(path) ? config.getBoolean(path) : defaultValue;
        } catch (Exception e) {
            logger.warn("Failed to get boolean config '{}', using default: {}", path, defaultValue, e);
            return defaultValue;
        }
    }
}