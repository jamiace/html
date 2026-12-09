@echo off
chcp 65001 >nul
rem 讓監控在登入 Windows 時自動在背景啟動（工作排程器），並馬上啟動一次。
cd /d "%~dp0"
schtasks /Create /TN "PurrCozyAlertMonitor" /TR "wscript.exe \"%~dp0run-hidden.vbs\"" /SC ONLOGON /F || (echo 建立排程失敗 & pause & exit /b 1)
schtasks /Run /TN "PurrCozyAlertMonitor"
echo.
echo 已設定：每次登入 Windows 都會在背景啟動監控。紀錄在 monitor.log。
echo 也請到「設定 → 系統 → 電源」把「睡眠」設成「永不」，電腦睡著時監控也會停。
pause
