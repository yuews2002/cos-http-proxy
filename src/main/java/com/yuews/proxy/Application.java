package com.yuews.proxy;

import com.yuews.proxy.config.ProxyConfig;
import com.yuews.proxy.server.HttpProxyServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Application {
    private static final Logger logger = LoggerFactory.getLogger(Application.class);

    public static void main(String[] args) {
        try {
            // 加载配置
            ProxyConfig config = ProxyConfig.getInstance();
            
            // 创建并启动代理服务器
            HttpProxyServer server = new HttpProxyServer(config);
            
            // 添加关闭钩子
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("Shutting down proxy server...");
                server.shutdown();
            }));
            
            // 启动服务器
            server.start();
            
            // 等待服务器关闭
            logger.info("Proxy server is running...");
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            logger.error("Server interrupted", e);
        } catch (Exception e) {
            logger.error("Failed to start proxy server", e);
            System.exit(1);
        }
    }
}

