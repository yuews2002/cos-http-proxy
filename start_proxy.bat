@echo off

REM COS HTTP代理服务器启动脚本
REM 默认监听端口: 17890

echo 正在构建项目...
mvn clean package -DskipTests

if %ERRORLEVEL% neq 0 (
    echo 构建失败，请检查错误信息
    pause
    exit /b %ERRORLEVEL%
)

echo 构建成功，正在启动代理服务器...
java -jar target/cos-http-proxy-1.0-SNAPSHOT-jar-with-dependencies.jar

if %ERRORLEVEL% neq 0 (
    echo 启动失败，请检查错误信息
    pause
    exit /b %ERRORLEVEL%
)
