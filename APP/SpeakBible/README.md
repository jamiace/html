# 大聲說聖經 SpeechBible（Android）

離線的繁體中文聖經 App，給長輩用：大字、高對比、按一下就能「語音尋經」或「朗讀經文」。

- 經文：新標點和合本（繁體，上帝版），eBible.org `cmn-cu89t`，Public Domain，逐字取自來源檔。
- 語音尋經：按下後唸一段經文或說「約翰福音三章十六節」，找到就跳過去並標示（8 秒內可撤銷）。全部在手機上辨識，不上傳、不保存。
- 朗讀經文：讀到本章結束／讀完整卷／一直讀下去；自動換章、標示並捲到正在讀的那一節；可在背景繼續讀（通知列可暫停、停止）。朗讀中按麥克風會先暫停，找到經文後可「從這節朗讀」。
- 聲音：使用手機已下載的離線中文聲音（反應快，不用等）；每個聲音取一個好記的中文名字，可試聽。
- 選取經文：點一下經節就選取（可選多段），底下出現：標記（黃、綠、藍、粉紅）、朗讀（從最前面的選取開始）、分享（LINE、FB、IG、剪貼簿，圖示面板；FB／IG 附經文圖卡）、複製。
- 「朗讀經文」按下就讀：從畫面上第一節開始（捲到上面的節跳過）；範圍、語速、聲音在播放列右上角調整。
- 我的標記（右上角選單）：所有標記過的經文依聖經順序列出，可只看某一個顏色，點一下翻到那一節。
- 打開 App 回到上次讀到的那一節；第一次使用有三步教學（選單「使用教學」可再看）。
- 啟動：讀完經文就顯示閱讀畫面，搜尋與語音定位索引在背景建立。原生函式庫在 APK 內壓縮，下載較小。
- 語音尋經拿不準時（例如幾處經文幾乎相同），停下來會列出最像的兩三處「是不是這裡？」，點一下就到；60 秒沒找到會列出最接近的經文，並可帶著聽到的字去文字搜尋。
- 朗讀中、聆聽中螢幕保持亮著。
- 「關於」頁：logo、開發故事、贊助（Google Play 內購 `donate_50`、`donate_100`；App 免費無廣告）。上架與 AAB 打包見 [docs/play-release.md](docs/play-release.md)。
- 語音尋經找到後，提示列可撤銷，但主按鈕照常可用，能馬上再找下一處。
- 語音尋經時畫面上有錄音聲波和「聽到：…」的字，讓長輩知道正在聽。

## 建置

需要 JDK 17、Android SDK 35、Python 3（`pip install onnx numpy`）。

```bash
cd APP/SpeakBible
bash scripts/fetch_models.sh          # 下載 sherpa-onnx AAR 與辨識模型（驗證 SHA-256，放在 app/models，不進 git）
                                      # WITH_KOKORO=1 另外下載 Kokoro，只用來產生辨識測試錄音
./gradlew :core:test :app:assembleDebug
```

GitHub Actions（`.github/workflows/speakbible-android.yml`）每次推送都會測試並打包，APK 在該次執行的 Artifacts；
手動執行（workflow_dispatch）才會發布到 Release `speakbible-latest`，檔名帶版號（`SpeechBible-v<VERSION>.apk`）。

**版號規則**：版號就是 `VERSION` 檔的內容（例如 `1.3.58`），代表「下一個要發給使用者的版本」。只有真正把 APK 交給使用者之後，才把 `VERSION` 的最後一碼加一；中間自己測試、重打包多少次都沿用同一個版號，不佔正式版號。建置編號只用在 `versionCode`。
模擬器測試會把各畫面截圖推到 `speakbible-shots` 分支，方便檢查介面。執行摘要裡有 APK 各部分的大小。

## 結構

| 路徑 | 內容 |
|---|---|
| `core/` | 純 Kotlin：經文資料、章節解析（含辨識近音錯字容錯）、搜尋、語音定位、OneShotGate。可在電腦上測試 |
| `app/` | Android（Jetpack Compose）：閱讀、選書、搜尋、設定、語音尋經（`voice/`）、朗讀（`tts/`） |
| `data/generated/` | 由 `scripts/build_bible.py`、`build_text_tables.py` 產生的經文與字表 |
| `data/test/asr_roundtrip*.tsv` | 朗讀→辨識的回放資料（`scripts/make_asr_roundtrip.py`；`_noisy` 版加了粉紅雜音 SNR 8 dB、隨機音量與語速），供 `AsrRoundTripTest` 用 |

## 測試重點

- `LocatorTest`：清楚朗讀、前面夾雜講話、10% 同音錯字，都不可翻錯；一般講話與打亂的經文字（127 段）不可跳頁。
- `AsrRoundTripTest`：經文用合成語音唸、再用 App 的辨識模型逐 100ms 辨識，依 App 相同規則回放。
  - 清楚錄音 46 段：正確 45、跳錯 0（中位數唸到第 14 個字就找到）。
  - 雜音錄音 66 段：正確 61、跳錯 0、未定位 5（其中 3 段是列王紀／歷代志／以賽亞書幾乎相同的平行經文，寧可不跳）。
  - 也比較過另外兩個串流模型與聖經用詞 hotwords（`scripts/asr_replay.py`）：最多多找到 1～2 段，但模型大 2.5 倍、較慢，所以維持現在的小模型。
- `ReferenceParserTest`：近音錯字（「約翰府」「比賽亞書」「第八張」）可以解析；整本聖經逐節檢查不會誤觸發。
