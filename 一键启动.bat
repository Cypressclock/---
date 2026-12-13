@echo off
chcp 65001 >nul
cd /d "%~dp0"

set "JDK=D:\fy\work Buddy\2026-12-11-14-29-18\tools\jdk-17.0.21.1+2"
set "PORT=8091"
set "URL=http://127.0.0.1:8091"

echo ============================================
echo   网上书店管理系统 - 一键启动
echo ============================================
echo.

if not exist "%JDK%\bin\java.exe" (
  echo [错误] 找不到 JDK 17：%JDK%
  pause
  exit /b 1
)

if not exist ".runtime\mysql-app-password" (
  echo [错误] 缺少 .runtime\mysql-app-password，请先初始化数据库。
  pause
  exit /b 1
)
set /p DB_PASSWORD=<".runtime\mysql-app-password"

if not exist "tools\db-tunnel.mjs" (
  echo [错误] 缺少 tools\db-tunnel.mjs
  pause
  exit /b 1
)

echo [1/4] 启动 WSL 数据库通道...
wsl.exe -d Ubuntu2204 bash -lc "cd '/home/fangy/数据库大作业' && (pgrep -f '[d]b-tunnel.mjs' >/dev/null || (setsid nohup node tools/db-tunnel.mjs >/tmp/opencode/db-tunnel.log 2>&1 < /dev/null &))"
timeout /t 1 >nul

set "DB_USER=bookstore_app"
set "DB_URL=jdbc:mysql://127.0.0.1:13306/online_bookstore?useSSL=false^&allowPublicKeyRetrieval=true^&serverTimezone=Asia/Shanghai^&useUnicode=true^&characterEncoding=utf8"
set "WEB_ROOT=web"

echo [2/4] 检查编译产物...
if not exist "build\classes\bookstore\App.class" (
  echo 首次运行，正在编译...
  if not exist "build\lib\mysql-connector-j.jar" (
    echo [错误] 缺少驱动 build\lib\mysql-connector-j.jar
    pause
    exit /b 1
  )
  dir /s /b "src\main\java\*.java" > sources.list
  "%JDK%\bin\javac.exe" --release 17 -encoding UTF-8 -cp "build\lib\mysql-connector-j.jar" -d build\classes @sources.list
  del sources.list
  if errorlevel 1 (
    echo [错误] 编译失败
    pause
    exit /b 1
  )
  echo 编译完成。
) else (
  echo 已编译，跳过。
)

echo [3/4] 启动服务器 %URL% ...
start "网上书店服务器(关闭此窗口即停止)" "%JDK%\bin\java.exe" -cp "build\classes;build\lib\mysql-connector-j.jar" bookstore.App

echo [4/4] 等待服务器就绪并打开浏览器...
timeout /t 3 >nul
start "" "%URL%"

echo.
echo 完成。服务器在新开的黑色窗口中运行，关掉那个窗口即可停止服务。
echo 浏览器地址：%URL%
echo 注意：必须通过此地址访问，不要双击 web\index.html。
echo.
pause
