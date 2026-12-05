# 大聲說聖經（Android）

離線的繁體中文聖經 App，給長輩用：大字、高對比、按一下就能「語音尋經」或「朗讀經文」。內部使用。

- 經文：新標點和合本（繁體，上帝版），eBible.org `cmn-cu89t`，Public Domain，逐字取自來源檔。
- 語音尋經：按下後唸一段經文或說「約翰福音三章十六節」，找到就跳過去並標示（8 秒內可撤銷）。全部在手機上辨識，不上傳、不保存。
- 朗讀經文：讀到本章結束／讀完整卷／一直讀下去；自動換章、標示並捲到正在讀的那一節；可在背景繼續讀（通知列可暫停、停止）。朗讀中按麥克風會先暫停，找到經文後可「從這節朗讀」。
- 聲音：App 內建 4 個（淑芬、雅婷、志明、建宏，見 [docs/voices.md](docs/voices.md)），也可用手機已下載的離線中文聲音。

## 建置

需要 JDK 17、Android SDK 35、Python 3（`pip install onnx numpy`）。

```bash
cd APP/SpeakBible
bash scripts/fetch_models.sh          # 下載 sherpa-onnx AAR、Kokoro 與辨識模型（驗證 SHA-256，放在 app/models，不進 git）
python3 scripts/prepare_tts_assets.py # 精簡朗讀模型：只留 4 個聲音、去掉用不到的語言資料
./gradlew :core:test :app:assembleDebug
```

GitHub Actions（`.github/workflows/speakbible-android.yml`）每次推送都會測試並打包，APK 在該次執行的 Artifacts；
手動執行（workflow_dispatch）才會發布到 Release `speakbible-latest`。執行摘要裡有 APK 各部分的大小。

## 結構

| 路徑 | 內容 |
|---|---|
| `core/` | 純 Kotlin：經文資料、章節解析（含辨識近音錯字容錯）、搜尋、語音定位、OneShotGate。可在電腦上測試 |
| `app/` | Android（Jetpack Compose）：閱讀、選書、搜尋、設定、語音尋經（`voice/`）、朗讀（`tts/`） |
| `data/generated/` | 由 `scripts/build_bible.py`、`build_text_tables.py` 產生的經文與字表 |
| `data/tts/` | 修正破音字後的朗讀字典（`scripts/build_tts_lexicon.py`，報告見 `docs/tts-pronunciation-report.md`） |
| `data/test/asr_roundtrip.tsv` | 朗讀→辨識的回放資料（`scripts/make_asr_roundtrip.py`），供 `AsrRoundTripTest` 用 |

## 測試重點

- `LocatorTest`：清楚朗讀、前面夾雜講話、10% 同音錯字，都不可翻錯。
- `AsrRoundTripTest`：40 段經文用內建聲音唸、再用 App 的辨識模型逐 100ms 辨識，依 App 相同規則回放；
  另 6 句口說章節。目前 46 段：正確 44、跳錯 0、未定位 2（兩段是重複出現的經句與人名清單，寧可不跳）。
- `ReferenceParserTest`：近音錯字（「約翰府」「比賽亞書」「第八張」）可以解析；整本聖經逐節檢查不會誤觸發。
