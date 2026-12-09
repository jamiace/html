@echo off
chcp 65001 >nul
rem 呼嚕小窩 後台自動警報：一鍵部署（安全規則＋Cloud Functions）
rem 需要：Firebase 已升級 Blaze、已安裝 Node.js 22 與 Firebase CLI（npm install -g firebase-tools）、已執行 firebase login
cd /d "%~dp0"
set PROJECT=pocket-nook
where firebase >nul 2>nul || (echo 找不到 Firebase CLI，請先執行：npm install -g firebase-tools & pause & exit /b 1)
for /f "tokens=1 delims=." %%v in ('firebase --version') do set FBMAJOR=%%v
if %FBMAJOR% LSS 14 (echo Firebase CLI 版本太舊，請先執行：npm install -g firebase-tools@latest & pause & exit /b 1)
echo.
echo [1/4] 安裝警報程式需要的套件...
call npm --prefix functions install --no-audit --no-fund || goto :err
echo.
echo [2/4] 檢查金鑰。第一次會逐一請你貼上；不用的管道請輸入 none
echo        TELEGRAM_TOKEN = BotFather 給的 token
echo        LINE_TOKEN / LINE_SECRET = LINE Developers 的 Channel access token / Channel secret
echo        MAIL_USER / MAIL_PASS = 寄警報用的 Gmail 與它的「應用程式密碼」（16 碼）
for %%S in (TELEGRAM_TOKEN LINE_TOKEN LINE_SECRET MAIL_USER MAIL_PASS) do (
  call firebase functions:secrets:access %%S --project %PROJECT% >nul 2>nul || (echo. & echo 請輸入 %%S： & call firebase functions:secrets:set %%S --project %PROJECT% || goto :err)
)
echo.
echo [3/4] 部署安全規則與警報程式（第一次約 3 到 5 分鐘）...
call firebase deploy --only firestore:rules,functions --project %PROJECT% || goto :err
echo.
echo [4/4] 完成。接下來：
echo   1. 用最高管理者帳號打開後台「警報」頁，按「設定機器人」。
echo   2. 每位後台帳號在「警報」頁設定自己的接收方式，按「綁定 Telegram」「綁定 LINE」與「發送測試」。
echo   3. 要換金鑰：firebase functions:secrets:set 名稱 --project %PROJECT% ，再執行一次本檔。
pause
exit /b 0
:err
echo.
echo 失敗了。請把上面的訊息截圖給 Claude。
pause
exit /b 1
