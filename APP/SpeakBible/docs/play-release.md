# 打包 Google Play 上架用的 AAB

## 兩把金鑰是怎麼回事

- **上傳金鑰**（upload key）：你自己保管。每次上傳 AAB 都用它簽章，Google 用它確認「這真的是你上傳的」。
- **App 簽署金鑰**（app signing key）：Google 保管（Play App Signing，新 App 一律啟用）。使用者手機上裝到的 App 是 Google 用這把重新簽的。

所以上傳金鑰弄丟不會毀掉 App：到 Play Console 申請重設上傳金鑰就好（要等幾天）。但密碼外流別人就能冒名上傳，所以金鑰檔和密碼不可以放進 repo（這個 repo 是公開的）。

## 第一次：產生上傳金鑰（只做一次）

在有 Java 的電腦上（裝了 Android Studio 就有）：

```bash
keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
```

它會問你密碼和姓名，密碼自己記好。把 `upload.jks` 和密碼備份在安全的地方（例如密碼管理器）。

再把金鑰檔轉成文字，準備貼到 GitHub：

```bash
base64 -w0 upload.jks > upload.jks.base64      # macOS：base64 -i upload.jks -o upload.jks.base64
```

## 把金鑰交給 GitHub（只做一次）

repo 的 **Settings › Secrets and variables › Actions › New repository secret**，加四個：

| 名稱 | 內容 |
|---|---|
| `UPLOAD_KEYSTORE_BASE64` | `upload.jks.base64` 檔案的全部內容 |
| `UPLOAD_KEYSTORE_PASSWORD` | 金鑰庫密碼 |
| `UPLOAD_KEY_ALIAS` | `upload` |
| `UPLOAD_KEY_PASSWORD` | 金鑰密碼（keytool 沒另外問的話，和金鑰庫密碼相同） |

Secret 存進去之後沒有人讀得出來（包括你自己），只有打包流程用得到。

## 每次要上架：按一下

repo 的 **Actions › SpeakBible Android › Run workflow**，分支選 `speakbible/phase1`，勾選「另外打包 Google Play 上架用的 AAB」，按 Run。
約 5 分鐘後，AAB 會出現在 Release `speechbible-play`，檔名像 `SpeechBible-v1.3.45.aab`。到 Play Console 建立新版本、上傳這個檔案。

版本代碼（versionCode）每次自動加一，Play 才收。

## 贊助（App 內購）

「關於」頁有「贊助」區塊，兩顆按鈕對應兩個可重複購買的一次性商品。App 其他部分免費、沒有廣告，贊助不解鎖任何功能。

Play Console 要先做三件事，按鈕才會出現價格：

1. **設定付款資料**（Play Console › 設定 › 付款資料）：建立商家帳戶、填銀行帳號，Google 才能把錢撥給你。
2. **先上傳一版 AAB**（內部測試就可以）。Play 要看到 App 裡有 Billing 程式庫，才讓你建立商品。
3. **建立商品**（營利 › 產品 › 一次性商品），商品 ID 要一字不差：

   | 商品 ID | 名稱 | 價格 |
   |---|---|---|
   | `donate_50` | 贊助 50 元 | NT$50 |
   | `donate_100` | 贊助 100 元 | NT$100 |

   建好後按「啟用」。商品 ID 建立後不能改、也不能重複使用。

測試：把自己的 Google 帳號加到「授權測試」（設定 › 授權測試）和內部測試名單，從 Play 的測試連結安裝，就能用測試卡走一次付款，不會真的扣款。
直接安裝 APK（不是從 Play 裝）的版本查不到商品，贊助區塊會顯示「從 Google Play 安裝的版本才能贊助」，這是正常的。

Google 會從每筆贊助抽服務費（一般是 15%）。

## 要注意

- **套件名稱 `tw.speakbible.app` 第一次上傳後就永遠不能改**。想改成別的（例如 `tw.speechbible.app`）要在第一次上傳之前決定。
- 上架版和目前測試用的 APK 簽章不同，手機上要先移除測試版才能裝 Play 的版本（標記與設定會重來）。
- App 用到麥克風，Play Console 會要求填隱私權政策網址和資料安全表單（本 App 不上傳、不保存聲音）。
- 自己在電腦上打包：設好四個環境變數 `UPLOAD_KEYSTORE_FILE`（金鑰檔路徑）、`UPLOAD_KEYSTORE_PASSWORD`、`UPLOAD_KEY_ALIAS`、`UPLOAD_KEY_PASSWORD`，
  執行 `bash scripts/fetch_models.sh && ./gradlew :app:bundleRelease`，成品在 `app/build/outputs/bundle/release/`。
