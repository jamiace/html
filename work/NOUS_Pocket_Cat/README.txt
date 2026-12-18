NOUS Pocket Cat r1 — 3D WebGL / LINE LIFF Demo

部署：將 index.html、style.css、app.js 一起放在任意公開 HTTPS 靜態網站的同一目錄（例如 Cloudflare Pages）。
LINE 內嵌瀏覽器測試：把 HTTPS 網址傳到自己的 LINE 聊天室後點開。頁面不需登入即可測試 WebGL、動作與觸控。

正式 LIFF：到 LINE Developers Console 的 LINE Login channel 新增 LIFF app，以部署後的 HTTPS 網址作 Endpoint URL，選擇 Compact / Tall / Full。取得 LIFF ID 後可用下列格式開啟（將 ID 替換成自己的）：
https://liff.line.me/你的LIFF_ID/?liffId=你的LIFF_ID

診斷：畫面右上角可以展開，會顯示 WebGL 版本、GPU、FPS、畫面尺寸、LINE 內嵌瀏覽器／LIFF SDK 初始化結果。寵物狀態僅儲存在本機 localStorage，沒有讀取 LINE 使用者資料，也沒有後端。

注意：這是一個低多邊形即時 3D 原型，不是 LINE 原生聊天室動態掛件。僅程式語法檢查已完成，尚未在 LINE 實機測試。
