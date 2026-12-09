@echo off
chcp 65001 >NUL
rem Azure Requiem 雲 45.67 測試頁（http://localhost:8067/cloud4567_test.html）
rem 45.68: local_server.py = http.server + /__hw (NVIDIA GPU temperature for the benchmark chart)
cd /d "%~dp0"

rem 自動指定使用 Google Chrome 開啟網頁
start "" chrome "http://localhost:8067/cloud4567_test.html"

where python >NUL 2>&1 && (python local_server.py 8067 & goto :eof)
where py >NUL 2>&1 && (py local_server.py 8067 & goto :eof)
if exist "%USERPROFILE%\miniconda3\python.exe" ("%USERPROFILE%\miniconda3\python.exe" local_server.py 8067 & goto :eof)
if exist "%USERPROFILE%\anaconda3\python.exe" ("%USERPROFILE%\anaconda3\python.exe" local_server.py 8067 & goto :eof)
echo Python not found.
pause