package com.yuews.proxy.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 图片类型检测器
 * 用于识别和验证图片文件类型，支持通过文件扩展名和魔术数字进行判断
 */
public class ImageTypeDetector {
    private static final Logger logger = LoggerFactory.getLogger(ImageTypeDetector.class);
    
    // 常见图片扩展名
    public static final Set<String> DEFAULT_IMAGE_EXTENSIONS = new HashSet<>(Arrays.asList(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "ico", "tiff", "tif"
    ));
    
    // 常见图片MIME类型
    public static final Map<String, String> MIME_TYPE_MAP = new HashMap<>();
    
    // 图片文件魔术数字（文件头）
    public static final Map<String, byte[]> MAGIC_NUMBERS = new HashMap<>();
    
    static {
        // 初始化MIME类型映射
        MIME_TYPE_MAP.put("jpg", "image/jpeg");
        MIME_TYPE_MAP.put("jpeg", "image/jpeg");
        MIME_TYPE_MAP.put("png", "image/png");
        MIME_TYPE_MAP.put("gif", "image/gif");
        MIME_TYPE_MAP.put("webp", "image/webp");
        MIME_TYPE_MAP.put("bmp", "image/bmp");
        MIME_TYPE_MAP.put("svg", "image/svg+xml");
        MIME_TYPE_MAP.put("ico", "image/x-icon");
        MIME_TYPE_MAP.put("tiff", "image/tiff");
        MIME_TYPE_MAP.put("tif", "image/tiff");
        
        // 初始化魔术数字
        MAGIC_NUMBERS.put("jpg", new byte[]{(byte) 0xFF, (byte) 0xD8});
        MAGIC_NUMBERS.put("png", new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});
        MAGIC_NUMBERS.put("gif", new byte[]{0x47, 0x49, 0x46});
        MAGIC_NUMBERS.put("webp", new byte[]{0x52, 0x49, 0x46, 0x46, (byte) 0x00, (byte) 0x00, (byte) 0x00, (byte) 0x00, 0x57, 0x45, 0x42, 0x50});
        MAGIC_NUMBERS.put("bmp", new byte[]{0x42, 0x4D});
        MAGIC_NUMBERS.put("tiff", new byte[]{0x49, 0x49, 0x2A, 0x00});
        MAGIC_NUMBERS.put("tiff_le", new byte[]{0x49, 0x49, 0x2A, 0x00});
        MAGIC_NUMBERS.put("tiff_be", new byte[]{0x4D, 0x4D, 0x00, 0x2A});
    }
    
    private final Set<String> allowedExtensions;
    
    /**
     * 使用默认图片扩展名创建检测器
     */
    public ImageTypeDetector() {
        this.allowedExtensions = new HashSet<>(DEFAULT_IMAGE_EXTENSIONS);
    }
    
    /**
     * 使用自定义扩展名列表创建检测器
     * @param allowedExtensions 允许的图片扩展名列表
     */
    public ImageTypeDetector(Set<String> allowedExtensions) {
        this.allowedExtensions = new HashSet<>(allowedExtensions);
    }
    
    /**
     * 使用自定义扩展名列表创建检测器
     * @param allowedExtensions 允许的图片扩展名列表
     */
    public ImageTypeDetector(String... allowedExtensions) {
        this.allowedExtensions = new HashSet<>(Arrays.asList(allowedExtensions));
    }
    
    /**
     * 通过文件名检查是否为图片
     * @param fileName 文件名
     * @return 是否为图片
     */
    public boolean isImageByExtension(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return false;
        }
        
        String extension = getFileExtension(fileName).toLowerCase();
        return allowedExtensions.contains(extension);
    }
    
    /**
     * 通过魔术数字检查是否为图片
     * @param data 文件数据
     * @return 是否为图片
     */
    public boolean isImageByMagicNumber(byte[] data) {
        if (data == null || data.length < 2) {
            return false;
        }
        
        // 检查是否匹配任何图片的魔术数字
        for (byte[] magicNumber : MAGIC_NUMBERS.values()) {
            if (data.length >= magicNumber.length && matchesMagicNumber(data, magicNumber)) {
                return true;
            }
        }
        
        return false;
    }
    
    /**
     * 通过魔术数字检查是否为图片
     * @param inputStream 文件输入流
     * @return 是否为图片
     */
    public boolean isImageByMagicNumber(InputStream inputStream) {
        try {
            // 读取足够的字节来检查魔术数字
            int maxMagicLength = 0;
            for (byte[] magicNumber : MAGIC_NUMBERS.values()) {
                maxMagicLength = Math.max(maxMagicLength, magicNumber.length);
            }
            
            byte[] buffer = new byte[maxMagicLength];
            int bytesRead = inputStream.read(buffer, 0, maxMagicLength);
            
            if (bytesRead <= 0) {
                return false;
            }
            
            // 重置流的位置（如果支持）
            if (inputStream.markSupported()) {
                inputStream.reset();
            } else {
                logger.warn("InputStream does not support mark/reset, cannot reset position");
            }
            
            // 创建实际读取的字节的副本
            byte[] actualBuffer = Arrays.copyOf(buffer, bytesRead);
            return isImageByMagicNumber(actualBuffer);
            
        } catch (Exception e) {
            logger.error("Error checking image type by magic number: {}", e.getMessage(), e);
            return false;
        }
    }
    
    /**
     * 检查数据是否匹配指定的魔术数字
     * @param data 数据
     * @param magicNumber 魔术数字
     * @return 是否匹配
     */
    private boolean matchesMagicNumber(byte[] data, byte[] magicNumber) {
        for (int i = 0; i < magicNumber.length; i++) {
            if (data[i] != magicNumber[i]) {
                return false;
            }
        }
        return true;
    }
    
    /**
     * 获取文件扩展名
     * @param fileName 文件名
     * @return 文件扩展名（不含点）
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
     * 根据文件扩展名获取MIME类型
     * @param extension 文件扩展名
     * @return MIME类型，如果未知则返回null
     */
    public static String getMimeTypeByExtension(String extension) {
        if (extension == null || extension.trim().isEmpty()) {
            return null;
        }
        return MIME_TYPE_MAP.get(extension.toLowerCase());
    }
    
    /**
     * 根据文件名获取MIME类型
     * @param fileName 文件名
     * @return MIME类型，如果未知则返回null
     */
    public static String getMimeTypeByFileName(String fileName) {
        String extension = getFileExtension(fileName);
        return getMimeTypeByExtension(extension);
    }
    
    /**
     * 添加允许的图片扩展名
     * @param extension 扩展名
     * @return 是否添加成功
     */
    public boolean addAllowedExtension(String extension) {
        if (extension == null || extension.trim().isEmpty()) {
            return false;
        }
        return allowedExtensions.add(extension.toLowerCase());
    }
    
    /**
     * 移除允许的图片扩展名
     * @param extension 扩展名
     * @return 是否移除成功
     */
    public boolean removeAllowedExtension(String extension) {
        if (extension == null || extension.trim().isEmpty()) {
            return false;
        }
        return allowedExtensions.remove(extension.toLowerCase());
    }
    
    /**
     * 获取允许的图片扩展名列表
     * @return 扩展名集合
     */
    public Set<String> getAllowedExtensions() {
        return new HashSet<>(allowedExtensions);
    }
}