# Obsidian 与 COS HTTP 代理集成指南

本文档将指导您如何将 Obsidian 的图片请求通过 COS HTTP 代理服务器转发，解决图片请求不经过代理的问题。

## 一、代理服务器配置

### 1. 修改代理配置文件

打开 `src/main/resources/application.conf` 文件，修改以下配置：

```hocon
# 图片代理相关配置
image-proxy {
  # 图片域名白名单（支持通配符）- 添加 Obsidian 中需要代理的图片域名
  domain-whitelist = [
    "code-test-1304444620.cos.ap-nanjing.myqcloud.com", 
    "images.example.org",
    "i.imgur.com",
    "cdn.jsdelivr.net",
    "*.githubusercontent.com",
    "cdn.obsidian.md"
  ]

  # 图片文件扩展名 - 确保包含所有需要代理的图片格式
  image-extensions = ["jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "ico"]
}
```

### 2. 启动代理服务器

使用提供的批处理脚本启动代理服务器：

1. 双击运行 `start_proxy.bat`
2. 服务器将在端口 17890 上启动（可在配置文件中修改）
3. 确认看到 `HTTP proxy server started on port 17890` 的日志输出

## 二、Obsidian 配置

### 1. 安装代理插件

确保您已经安装了 Obsidian 的代理插件。如果没有，请在 Obsidian 社区插件商店中搜索并安装。

### 2. 配置代理插件

1. 打开 Obsidian 设置
2. 进入插件设置部分，找到代理插件
3. 配置以下参数：

   - **代理类型**：HTTP
   - **代理主机**：127.0.0.1
   - **代理端口**：17890
   - **代理模式**：所有请求或仅图片请求（推荐仅图片请求）
   - **绕过本地地址**：是（推荐）

### 3. 验证配置

为确保配置正确，您可以：

1. 在 Obsidian 中打开包含远程图片的笔记
2. 查看代理服务器的日志（`logs/proxy.log`），确认有图片请求通过代理
3. 也可以在 `logs/access.log` 中查看详细的访问记录

## 三、故障排除

### 常见问题解决

1. **图片仍然不经过代理**
   - 检查 Obsidian 代理插件配置是否正确
   - 确认代理服务器已启动并在运行中
   - 检查防火墙是否阻止了连接

2. **代理服务器启动失败**
   - 检查端口 17890 是否被占用
   - 确保 Java 环境已正确安装
   - 查看错误日志获取详细信息

3. **部分图片无法加载**
   - 检查图片域名是否已添加到白名单中
   - 确认图片扩展名是否在配置中包含

## 四、自定义配置选项

如果需要修改代理行为，可以调整以下配置：

- **代理端口**：修改 `proxy.port`
- **连接超时**：调整 `proxy.connect-timeout`
- **请求限制**：配置 `security.rate-limiting` 部分

## 五、进阶设置

### 为特定图片源配置不同处理

如果您需要为特定的图片源配置不同的处理方式，可以修改 `ImageProxyHandler.java` 中的 `shouldHandle` 和 `handleImageRequest` 方法。

### 监控代理性能

通过监控日志和健康检查端点（默认 `/health`），您可以监控代理服务器的性能和状态。

---

按照以上步骤配置后，Obsidian 中的图片请求应该能够正常通过代理服务器，您可以享受代理带来的所有好处，如缓存、安全过滤等功能。