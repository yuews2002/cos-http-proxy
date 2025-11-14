package com.yuews.proxy.cos;

import com.yuews.proxy.config.ProxyConfig;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpUtil;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.util.AttributeKey;
import io.netty.util.CharsetUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.yuews.proxy.logging.AccessLogger;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import com.yuews.proxy.handler.HttpProxyHandler;

/**
 * 图片代理处理器
 * 负责拦截图片请求，与腾讯云COS集成，生成临时URL并获取图片数据
 */
public class ImageProxyHandler extends ChannelInboundHandlerAdapter {
    private static final Logger logger = LoggerFactory.getLogger(ImageProxyHandler.class);
    
    private final CosClientManager cosClientManager;
    private final ProxyConfig config;
    private final List<Pattern> domainPatterns;
    private final List<String> imageExtensions;
    private final AccessLogger accessLogger;

    /**
     * 构造函数
     * @param cosClientManager COS客户端管理器
     * @param config 代理配置
     */
    public ImageProxyHandler(CosClientManager cosClientManager, ProxyConfig config, AccessLogger accessLogger) {
        this.cosClientManager = cosClientManager;
        this.config = config;
        this.accessLogger = accessLogger;
        
        // 初始化域名模式匹配器
        this.domainPatterns = config.getImageDomainWhitelist().stream()
                .map(this::convertWildcardToRegex)
                .map(Pattern::compile)
                .collect(Collectors.toList());
        
        // 初始化图片扩展名列表
        this.imageExtensions = config.getImageExtensions();
    }

    /**
     * 将通配符域名转换为正则表达式
     * @param wildcard 通配符域名（如：*.example.com）
     * @return 对应的正则表达式
     */
    private String convertWildcardToRegex(String wildcard) {
        // 转义特殊字符，然后将 * 替换为 .*，将 ? 替换为 .
        return "^" + wildcard
                .replace("\\", "\\\\")
                .replace(".", "\\.")
                .replace("^", "\\^")
                .replace("$", "\\$")
                .replace("[", "\\[")
                .replace("]", "\\]")
                .replace("|", "\\|")
                .replace("(", "\\(")
                .replace(")", "\\)")
                .replace("*", ".*")
                .replace("?", ".") + "$";
    }

    /**
     * 检查请求是否应该由图片代理处理
     * @param request HTTP请求
     * @return 是否应该处理
     */
    public boolean shouldHandle(FullHttpRequest request, ChannelHandlerContext ctx) {
        String uri = request.uri();
        String host = request.headers().get(HttpHeaderNames.HOST);
        
        // 对于HTTPS解密后的请求，从channel属性获取host信息
        if (host == null && ctx != null) {
            AttributeKey<String> sslTargetHostKey = AttributeKey.valueOf("SSL_TARGET_HOST");
            if (ctx.channel().hasAttr(sslTargetHostKey)) {
                host = ctx.channel().attr(sslTargetHostKey).get();
                logger.debug("Got host from SSL_TARGET_HOST attribute: {}", host);
            }
        }
        
        // 检查是否为图片请求
        if (!isImageRequest(uri)) {
            return false;
        }
        
        // 检查域名是否在白名单中
        if (host != null && !isDomainInWhitelist(host)) {
            logger.debug("Host {} not in whitelist, skipping image proxy", host);
            return false;
        }
        
        return true;
    }

    
    /**
     * 处理入站数据（核心方法）
     * @param ctx 上下文
     * @param msg 消息对象
     */
    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        if (msg instanceof FullHttpRequest) {
            FullHttpRequest request = (FullHttpRequest) msg;
            
            try {
                // 保存请求信息到channel属性，供后面的处理器和日志记录使用
                String clientIp = getClientIp(ctx);
                String method = request.method().name();
                String uri = request.uri();
                String protocol = request.protocolVersion().text();
                String host = request.headers().get(HttpHeaderNames.HOST);
                String userAgent = request.headers().get(HttpHeaderNames.USER_AGENT);
                String referer = request.headers().get(HttpHeaderNames.REFERER);
                
                long startTime = System.currentTimeMillis();
                ctx.channel().attr(HttpProxyHandler.CLIENT_IP_ATTR).set(clientIp);
                ctx.channel().attr(HttpProxyHandler.METHOD_ATTR).set(method);
                ctx.channel().attr(HttpProxyHandler.URI_ATTR).set(uri);
                ctx.channel().attr(HttpProxyHandler.PROTOCOL_ATTR).set(protocol);
                ctx.channel().attr(HttpProxyHandler.START_TIME_ATTR).set(startTime);
                ctx.channel().attr(HttpProxyHandler.USER_AGENT_ATTR).set(userAgent);
                ctx.channel().attr(HttpProxyHandler.REFERER_ATTR).set(referer);
                
                // 记录请求开始
                logger.info("收到了请求: {} {}", method, uri);

                // 检查是否需要本处理器处理，传入ctx以支持从channel属性获取host
                if (shouldHandle(request, ctx)) {
                    // 复制请求（因为处理过程中可能会修改）
                    FullHttpRequest requestCopy = request.retainedDuplicate();
                    handleImageRequest(ctx, requestCopy);
                } else {
                    logger.debug("不进行COS增强: {}", uri);
                    // 传递给下一个处理器
                    ctx.fireChannelRead(msg);
                }
            } catch (Exception e) {
                logger.error("Error in channelRead: {}", e.getMessage(), e);
                // 确保请求被释放
                request.release();
                // 发送错误响应
                sendErrorResponse(ctx, request, HttpResponseStatus.INTERNAL_SERVER_ERROR, "Internal server error");
            }
        } else {
            // 非HTTP请求，直接传递
            ctx.fireChannelRead(msg);
        }
    }
    
    /**
     * 获取客户端IP地址
     * @param ctx 上下文
     * @return 客户端IP
     */
    private String getClientIp(ChannelHandlerContext ctx) {
        String clientIp = null;
        
        try {
            // 直接从远程地址获取IP
            clientIp = ctx.channel().remoteAddress().toString();
            if (clientIp != null) {
                // 移除端口部分
                int colonIndex = clientIp.lastIndexOf(':');
                if (colonIndex > 0) {
                    clientIp = clientIp.substring(0, colonIndex);
                }
                // 移除可能的斜杠
                if (clientIp.startsWith("/")) {
                    clientIp = clientIp.substring(1);
                }
            }
        } catch (Exception e) {
            logger.warn("Error getting client IP: {}", e.getMessage());
        }
        
        return clientIp != null ? clientIp : "unknown";
    }

    /**
     * 检查是否为图片请求
     * @param uri 请求URI
     * @return 是否为图片请求
     */
    private boolean isImageRequest(String uri) {
        // 检查URI是否包含图片扩展名
        String lowerUri = uri.toLowerCase();
        return imageExtensions.stream()
                .anyMatch(ext -> lowerUri.contains("." + ext));
    }

    /**
     * 检查域名是否在白名单中
     * @param host 域名
     * @return 是否在白名单中
     */
    private boolean isDomainInWhitelist(String host) {
        // 移除端口号（如果有）
        int colonIndex = host.indexOf(':');
        final String processedDomain = (colonIndex > 0) ? host.substring(0, colonIndex) : host;
        
        // 检查是否匹配任何白名单模式
        return domainPatterns.stream()
                .anyMatch(pattern -> pattern.matcher(processedDomain).matches());
    }

    /**
     * 处理图片请求
     * @param ctx 上下文
     * @param request HTTP请求
     * @throws Exception 异常
     */
    public void handleImageRequest(ChannelHandlerContext ctx, FullHttpRequest request) throws Exception {
        String uri = request.uri();
        logger.debug("Handling image request: {}", uri);
        
        try {
            // 从URL中提取存储桶和对象信息
            String bucketName = CosUtils.extractBucketName(uri);
            String objectKey = CosUtils.extractObjectKey(uri);
            if (bucketName == null || objectKey == null) {
                // 如果无法从URL中提取信息，尝试从配置中获取默认值
                bucketName = config.getCosBucketName();
            }
            
            if ( objectKey == null) {
                // 从URI中提取对象键（移除查询参数）
                int queryIndex = uri.indexOf('?');
                objectKey = queryIndex > 0 ? uri.substring(1, queryIndex) : uri.substring(1);
            }
            
            logger.debug("Extracted bucket: {}, object: {}", bucketName, objectKey);
            
            // 生成预签名URL
            URL presignedUrl = cosClientManager.generatePresignedUrl(bucketName, objectKey);
            logger.debug("Generated presigned URL: {}", presignedUrl.toString());
            
            // 使用HTTP客户端获取图片数据
            byte[] imageData = fetchImageFromUrl(presignedUrl);
            
            // 创建响应
            FullHttpResponse response = new DefaultFullHttpResponse(
                    HttpVersion.HTTP_1_1,
                    HttpResponseStatus.OK,
                    Unpooled.wrappedBuffer(imageData)
            );
            
            // 设置内容类型
            String contentType = getContentTypeByExtension(objectKey);
            response.headers().set(HttpHeaderNames.CONTENT_TYPE, contentType);
            response.headers().set(HttpHeaderNames.CONTENT_LENGTH, imageData.length);
            
            // 设置缓存控制头
            response.headers().set(HttpHeaderNames.CACHE_CONTROL, config.getCacheControlHeader());
            
            // 发送响应
            boolean keepAlive = HttpUtil.isKeepAlive(request);
            if (keepAlive) {
                response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.KEEP_ALIVE);
                ctx.writeAndFlush(response);
            } else {
                ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
            }
            
            // 记录访问日志
            logRequestAccess(ctx, request, response, HttpResponseStatus.OK.code());
            
            logger.info("Successfully proxied image: {}/{} ({})", 
                    bucketName, objectKey, imageData.length + " bytes");
            
        } catch (Exception e) {
            logger.error("Error handling image request {}: {}", uri, e.getMessage(), e);
            sendErrorResponse(ctx, request, HttpResponseStatus.INTERNAL_SERVER_ERROR, 
                    "Error processing image request: " + e.getMessage());
            
            // 记录错误访问日志
            logRequestAccess(ctx, request, null, HttpResponseStatus.INTERNAL_SERVER_ERROR.code());
        }
    }

    /**
     * 从URL获取图片数据
     * @param url 图片URL
     * @return 图片数据字节数组
     * @throws Exception 异常
     */
    private byte[] fetchImageFromUrl(URL url) throws Exception {
        HttpURLConnection connection = null;
        InputStream in = null;
        
        try {
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(config.getConnectTimeoutMs());
            connection.setReadTimeout(config.getReadWriteTimeoutMs());
            connection.setInstanceFollowRedirects(true);
            
            int responseCode = connection.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new Exception("Failed to fetch image: HTTP " + responseCode);
            }
            
            in = connection.getInputStream();
            return in.readAllBytes();
            
        } finally {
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
     * 根据文件扩展名获取内容类型
     * @param fileName 文件名
     * @return 内容类型
     */
    private String getContentTypeByExtension(String fileName) {
        String extension = CosUtils.getFileExtension(fileName).toLowerCase();
        
        final Map<String, String> contentTypeMap = Map.of(
                "jpg", "image/jpeg",
                "jpeg", "image/jpeg",
                "png", "image/png",
                "gif", "image/gif",
                "webp", "image/webp",
                "bmp", "image/bmp",
                "svg", "image/svg+xml"
        );
        
        return contentTypeMap.getOrDefault(extension, "image/jpeg");
    }

    /**
     * 记录请求访问日志
     */
    private void logRequestAccess(ChannelHandlerContext ctx, FullHttpRequest request, 
                                 FullHttpResponse response, int statusCode) {
        try {
            if (accessLogger == null) {
                return;
            }
            
            // 从channel属性获取请求信息
            Long startTime = ctx.channel().attr(HttpProxyHandler.START_TIME_ATTR).get();
            String method = ctx.channel().attr(HttpProxyHandler.METHOD_ATTR).get();
            String uri = ctx.channel().attr(HttpProxyHandler.URI_ATTR).get();
            String protocol = ctx.channel().attr(HttpProxyHandler.PROTOCOL_ATTR).get();
            String userAgent = ctx.channel().attr(HttpProxyHandler.USER_AGENT_ATTR).get();
            String referer = ctx.channel().attr(HttpProxyHandler.REFERER_ATTR).get();
            String clientIp = ctx.channel().attr(HttpProxyHandler.CLIENT_IP_ATTR).get();
            
            if (method != null && uri != null && protocol != null) {
                long processingTime = startTime != null ? System.currentTimeMillis() - startTime : 0;
                long responseSize = response != null ? response.content().readableBytes() : 0;
                
                accessLogger.logAccess(clientIp, method, uri, protocol, statusCode, 
                        responseSize, processingTime, userAgent, referer);
                
                logger.debug("记录访问日志: {} {} {} {}", method, uri, statusCode, processingTime);
            }
        } catch (Exception e) {
            logger.warn("记录访问日志失败", e);
        }
    }
    
    /**
     * 发送错误响应
     * @param ctx 上下文
     * @param request 请求
     * @param status 状态码
     * @param message 错误消息
     */
    private void sendErrorResponse(ChannelHandlerContext ctx, FullHttpRequest request, 
                                 HttpResponseStatus status, String message) {
        ByteBuf errorContent = Unpooled.copiedBuffer(
                "{\"error\": \"" + message + "\"}", CharsetUtil.UTF_8);
        
        FullHttpResponse response = new DefaultFullHttpResponse(
                HttpVersion.HTTP_1_1,
                status,
                errorContent
        );
        
        response.headers().set(HttpHeaderNames.CONTENT_TYPE, "application/json");
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, errorContent.readableBytes());
        
        boolean keepAlive = HttpUtil.isKeepAlive(request);
        if (keepAlive) {
            response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.KEEP_ALIVE);
            ctx.writeAndFlush(response);
        } else {
            ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
        }
    }
}