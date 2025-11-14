package com.yuews.proxy.cos;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 腾讯云COS工具类
 * 提供COS相关的工具方法，如URL解析、对象路径提取等
 */
public class CosUtils {
    private static final Logger logger = LoggerFactory.getLogger(CosUtils.class);
    
    // COS存储桶URL模式：bucket.region.myqcloud.com
    private static final Pattern COS_BUCKET_PATTERN = 
            Pattern.compile("^([\\w-]+)\\.([a-z0-9-]+)\\.myqcloud\\.com$");
    
    // COS对象路径模式
    private static final Pattern COS_OBJECT_PATTERN = 
            Pattern.compile("^https?://([\\w-]+)\\.([a-z0-9-]+)\\.myqcloud\\.com/(.+)$");

    /**
     * 从URL中提取存储桶名称
     * @param url COS对象URL
     * @return 存储桶名称，如果无法提取则返回null
     */
    public static String extractBucketName(String url) {
        if (url == null || url.trim().isEmpty()) {
            return null;
        }

        try {
            Matcher matcher = COS_OBJECT_PATTERN.matcher(url);
            if (matcher.matches()) {
                return matcher.group(1);
            }
            
            // 尝试从主机名中提取
            URI uri = new URI(url);
            String host = uri.getHost();
            if (host != null) {
                Matcher hostMatcher = COS_BUCKET_PATTERN.matcher(host);
                if (hostMatcher.matches()) {
                    return hostMatcher.group(1);
                }
            }

            return null;
        } catch (URISyntaxException e) {
            logger.warn("Invalid URL format: {} - {}", url, e.getMessage());
            return null;
        }
    }

    /**
     * 从URL中提取对象键
     * @param url COS对象URL
     * @return 对象键，如果无法提取则返回null
     */
    public static String extractObjectKey(String url) {
        if (url == null || url.trim().isEmpty()) {
            return null;
        }

        try {
            Matcher matcher = COS_OBJECT_PATTERN.matcher(url);
            if (matcher.matches()) {
                return matcher.group(3);
            }
            
            // 尝试从URI路径中提取
            URI uri = new URI(url);
            String path = uri.getPath();
            if (path != null && !path.equals("/")) {
                // 移除开头的斜杠
                return path.startsWith("/") ? path.substring(1) : path;
            }
            
            logger.debug("Cannot extract object key from URL: {}", url);
            return null;
        } catch (URISyntaxException e) {
            logger.warn("Invalid URL format: {} - {}", url, e.getMessage());
            return null;
        }
    }

    /**
     * 从URL中提取区域信息
     * @param url COS对象URL
     * @return 区域名称，如果无法提取则返回null
     */
    public static String extractRegion(String url) {
        if (url == null || url.trim().isEmpty()) {
            return null;
        }

        try {
            Matcher matcher = COS_OBJECT_PATTERN.matcher(url);
            if (matcher.matches()) {
                return matcher.group(2);
            }
            
            // 尝试从主机名中提取
            URI uri = new URI(url);
            String host = uri.getHost();
            if (host != null) {
                Matcher hostMatcher = COS_BUCKET_PATTERN.matcher(host);
                if (hostMatcher.matches()) {
                    return hostMatcher.group(2);
                }
            }
            
            logger.debug("Cannot extract region from URL: {}", url);
            return null;
        } catch (URISyntaxException e) {
            logger.warn("Invalid URL format: {} - {}", url, e.getMessage());
            return null;
        }
    }

    /**
     * 检查是否为有效的COS对象URL
     * @param url 待检查的URL
     * @return 是否为有效的COS对象URL
     */
    public static boolean isValidCosObjectUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            return false;
        }

        try {
            Matcher matcher = COS_OBJECT_PATTERN.matcher(url);
            if (matcher.matches()) {
                return true;
            }
            
            // 检查是否包含myqcloud.com域名
            URI uri = new URI(url);
            String host = uri.getHost();
            return host != null && host.endsWith(".myqcloud.com");
        } catch (URISyntaxException e) {
            logger.warn("Invalid URL format: {} - {}", url, e.getMessage());
            return false;
        }
    }

    /**
     * 检查文件扩展名是否为图片
     * @param fileName 文件名
     * @return 是否为图片文件
     */
    public static boolean isImageFile(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return false;
        }
        
        // 常见图片格式
        String[] imageExtensions = {"jpg", "jpeg", "png", "gif", "webp", "bmp", "svg"};
        String extension = getFileExtension(fileName).toLowerCase();
        
        for (String imageExt : imageExtensions) {
            if (imageExt.equals(extension)) {
                return true;
            }
        }
        
        return false;
    }

    /**
     * 获取文件扩展名
     * @param fileName 文件名
     * @return 文件扩展名（不含点），如果没有扩展名则返回空字符串
     */
    public static String getFileExtension(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return "";
        }
        
        int lastDotIndex = fileName.lastIndexOf('.');
        if (lastDotIndex > 0 && lastDotIndex < fileName.length() - 1) {
            return fileName.substring(lastDotIndex + 1);
        }
        
        return "";
    }

    /**
     * 构建标准的COS对象URL
     * @param bucketName 存储桶名称
     * @param region 区域
     * @param objectKey 对象键
     * @return 标准的COS对象URL
     */
    public static String buildCosObjectUrl(String bucketName, String region, String objectKey) {
        // 移除对象键开头的斜杠（如果有）
        String cleanObjectKey = objectKey != null && objectKey.startsWith("/") 
                ? objectKey.substring(1) 
                : objectKey;
        
        return String.format("https://%s.%s.myqcloud.com/%s", 
                bucketName, region, cleanObjectKey);
    }
}