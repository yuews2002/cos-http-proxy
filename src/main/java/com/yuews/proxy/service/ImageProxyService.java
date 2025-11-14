package com.yuews.proxy.service;

import com.yuews.proxy.config.ProxyConfig;
import com.yuews.proxy.cos.CosClientManager;
import com.yuews.proxy.cos.CosUtils;
import com.yuews.proxy.util.DomainMatcher;
import com.yuews.proxy.util.ImageTypeDetector;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.HashSet;

/**
 * 图片代理服务
 * 负责协调图片请求处理的整个流程，包括：
 * 1. 请求识别与过滤
 * 2. COS临时URL生成
 * 3. 图片获取与转发
 */
public class ImageProxyService {
    private static final Logger logger = LoggerFactory.getLogger(ImageProxyService.class);
    
    private final CosClientManager cosClientManager;
    private final ProxyConfig config;
    private final DomainMatcher domainMatcher;
    private final ImageTypeDetector imageTypeDetector;
    private final ExecutorService executorService;

    /**
     * 构造函数
     * @param cosClientManager COS客户端管理器
     * @param config 代理配置
     */
    public ImageProxyService(CosClientManager cosClientManager, ProxyConfig config) {
        this.cosClientManager = cosClientManager;
        this.config = config;
        this.domainMatcher = new DomainMatcher(config.getImageDomainWhitelist());
        this.imageTypeDetector = new ImageTypeDetector(new HashSet<>(config.getImageExtensions()));
        
        // 创建线程池用于图片处理
        this.executorService = Executors.newFixedThreadPool(
                config.getImageProcessingThreads(),
                r -> {
                    Thread thread = new Thread(r, "image-proxy-worker");
                    thread.setDaemon(true);
                    return thread;
                }
        );
    }

    /**
     * 检查请求是否应该由图片代理处理
     * @param request HTTP请求
     * @return 是否应该处理
     */
    public boolean shouldHandle(FullHttpRequest request) {
        // 只处理GET请求
        if (!"GET".equals(request.method().name())) {
            return false;
        }
        
        String uri = request.uri();
        String host = request.headers().get(HttpHeaderNames.HOST);
        
        // 检查是否为图片请求（通过扩展名）
        if (!imageTypeDetector.isImageByExtension(uri)) {
            return false;
        }
        
        // 检查域名是否在白名单中
        if (host != null && !domainMatcher.matches(host)) {
            logger.debug("Host {} not in whitelist, skipping image proxy", host);
            return false;
        }
        
        logger.debug("Image proxy will handle request: {} from host: {}", uri, host);
        return true;
    }

    /**
     * 处理图片请求（同步方式）
     * @param request HTTP请求
     * @return HTTP响应
     * @throws Exception 处理异常
     */
    public FullHttpResponse handleImageRequest(FullHttpRequest request) throws Exception {
        String uri = request.uri();
        logger.debug("Processing image request: {}", uri);
        
        try {
            // 1. 提取存储桶和对象信息
            String bucketName = extractBucketName(uri, request);
            String objectKey = extractObjectKey(uri);
            
            logger.debug("Processing image: {}/{} from request: {}", bucketName, objectKey, uri);
            
            // 2. 生成COS临时URL
            URL presignedUrl = generatePresignedUrl(bucketName, objectKey);
            logger.debug("Generated presigned URL: {}", presignedUrl.toString());
            
            // 3. 获取图片数据
            byte[] imageData = fetchImageData(presignedUrl);
            
            // 4. 验证是否为有效图片
            if (!imageTypeDetector.isImageByMagicNumber(imageData)) {
                logger.warn("Retrieved data is not a valid image: {}", uri);
                return createErrorResponse(HttpResponseStatus.BAD_REQUEST, 
                        "Requested resource is not a valid image");
            }
            
            // 5. 创建响应
            FullHttpResponse response = new DefaultFullHttpResponse(
                    HttpVersion.HTTP_1_1,
                    HttpResponseStatus.OK,
                    Unpooled.wrappedBuffer(imageData)
            );
            
            // 6. 设置响应头
            setupResponseHeaders(response, objectKey, imageData.length);
            
            logger.info("Successfully proxied image: {}/{} ({} bytes)", 
                    bucketName, objectKey, imageData.length);
            
            return response;
            
        } catch (Exception e) {
            logger.error("Error processing image request {}: {}", uri, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 异步处理图片请求
     * @param request HTTP请求
     * @return 包含HTTP响应的CompletableFuture
     */
    public CompletableFuture<FullHttpResponse> handleImageRequestAsync(FullHttpRequest request) {
        // 创建一个深拷贝，因为请求对象在不同线程间使用
        FullHttpRequest copiedRequest = request.copy();
        
        return CompletableFuture.supplyAsync(() -> {
            try {
                return handleImageRequest(copiedRequest);
            } catch (Exception e) {
                logger.error("Error in async image processing: {}", e.getMessage(), e);
                return createErrorResponse(HttpResponseStatus.INTERNAL_SERVER_ERROR, 
                        "Failed to process image: " + e.getMessage());
            }
        }, executorService);
    }

    /**
     * 提取存储桶名称
     * @param uri 请求URI
     * @param request HTTP请求
     * @return 存储桶名称
     */
    private String extractBucketName(String uri, FullHttpRequest request) {
        // 先尝试从URI中提取
        String bucketName = CosUtils.extractBucketName(uri);
        
        // 如果URI中没有，则使用配置中的默认存储桶
        if (bucketName == null || bucketName.isEmpty()) {
            bucketName = config.getCosBucketName();
        }
        
        // 也可以从请求头或其他位置获取（如果有需要）
        
        return bucketName;
    }

    /**
     * 提取对象键
     * @param uri 请求URI
     * @return 对象键
     */
    private String extractObjectKey(String uri) {
        // 先尝试从URI中提取
        String objectKey = CosUtils.extractObjectKey(uri);
        
        // 如果URI中没有，则从URI路径部分提取
        if (objectKey == null || objectKey.isEmpty()) {
            // 移除查询参数（如果有）
            int queryIndex = uri.indexOf('?');
            String path = queryIndex > 0 ? uri.substring(0, queryIndex) : uri;
            
            // 移除开头的斜杠
            objectKey = path.startsWith("/") ? path.substring(1) : path;
        }
        
        return objectKey;
    }

    /**
     * 生成COS临时URL
     * @param bucketName 存储桶名称
     * @param objectKey 对象键
     * @return 临时URL
     * @throws Exception 生成异常
     */
    private URL generatePresignedUrl(String bucketName, String objectKey) throws Exception {
        return cosClientManager.generatePresignedUrl(bucketName, objectKey);
    }

    /**
     * 从URL获取图片数据
     * @param url 图片URL
     * @return 图片数据
     * @throws Exception 获取异常
     */
    private byte[] fetchImageData(URL url) throws Exception {
        HttpURLConnection connection = null;
        InputStream in = null;
        
        try {
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(config.getConnectTimeoutMs());
            connection.setReadTimeout(config.getReadWriteTimeoutMs());
            connection.setInstanceFollowRedirects(true);
            
            // 设置合理的请求头
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; CosHttpProxy/1.0)");
            connection.setRequestProperty("Accept", "image/*");
            
            int responseCode = connection.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new Exception("Failed to fetch image: HTTP " + responseCode);
            }
            
            // 读取数据
            in = connection.getInputStream();
            return in.readAllBytes();
            
        } finally {
            // 关闭资源
            if (in != null) {
                try {
                    in.close();
                } catch (Exception e) {
                    logger.warn("Error closing input stream: {}", e.getMessage());
                }
            }
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * 设置响应头
     * @param response HTTP响应
     * @param objectKey 对象键
     * @param contentLength 内容长度
     */
    private void setupResponseHeaders(FullHttpResponse response, String objectKey, int contentLength) {
        // 设置内容类型
        String contentType = ImageTypeDetector.getMimeTypeByFileName(objectKey);
        if (contentType == null) {
            contentType = "application/octet-stream";
        }
        response.headers().set(HttpHeaderNames.CONTENT_TYPE, contentType);
        
        // 设置内容长度
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, contentLength);
        
        // 设置缓存控制
        response.headers().set(HttpHeaderNames.CACHE_CONTROL, config.getCacheControlHeader());
        
        // 设置其他头信息
        response.headers().set("X-Proxy-By", "CosHttpProxy");
        response.headers().set("X-Proxy-Time", System.currentTimeMillis());
    }

    /**
     * 创建错误响应
     * @param status 状态码
     * @param message 错误消息
     * @return 错误响应
     */
    private FullHttpResponse createErrorResponse(HttpResponseStatus status, String message) {
        String errorJson = String.format("{\"error\": \"%s\"}", message.replace('"', '\''));
        ByteBuf content = Unpooled.copiedBuffer(errorJson.getBytes());
        
        FullHttpResponse response = new DefaultFullHttpResponse(
                HttpVersion.HTTP_1_1,
                status,
                content
        );
        
        response.headers().set(HttpHeaderNames.CONTENT_TYPE, "application/json");
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, content.readableBytes());
        
        return response;
    }

    /**
     * 关闭服务
     */
    public void shutdown() {
        logger.info("Shutting down image proxy service...");
        
        // 关闭线程池
        executorService.shutdown();
        try {
            if (!executorService.awaitTermination(5, TimeUnit.SECONDS)) {
                executorService.shutdownNow();
            }
        } catch (InterruptedException e) {
            executorService.shutdownNow();
            Thread.currentThread().interrupt();
        }
        
        logger.info("Image proxy service shutdown completed");
    }
}