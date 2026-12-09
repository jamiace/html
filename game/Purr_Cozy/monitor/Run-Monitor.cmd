@echo off
chcp 65001 >nul
rem 呼嚕小窩 本機警報監控：執行並在當掉時 30 秒後自動重開。關掉這個視窗就會停止監控。
cd /d "%~dp0"
if not exist node_modules (echo 第一次執行，安裝套件中... & call npm install --no-audit --no-fund || (echo 套件安裝失敗 & pause & exit /b 1))
if not exist secrets.json (echo 找不到 secrets.json，請照 docs\警報設定說明.md 建立。 & pause & exit /b 1)
set ARGS=%*
title PurrCozyMonitor
:loop
node monitor.js %ARGS%
set ARGS=--quiet-start
echo 監控停止了，30 秒後自動重開（要結束請關閉視窗）...
timeout /t 30 /nobreak >nul
goto loop
