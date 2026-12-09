@echo off
chcp 65001 >nul
schtasks /End /TN "PurrCozyAlertMonitor" >nul 2>nul
schtasks /Delete /TN "PurrCozyAlertMonitor" /F
taskkill /F /FI "WINDOWTITLE eq PurrCozyMonitor*" >nul 2>nul
echo 已移除開機自動啟動。若監控還在跑，請在工作管理員結束 node.exe。
pause
