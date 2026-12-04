# Local VTuber 完整版安裝包

這個資料夾只放程式、知識庫、題庫（含小測驗 1.1 與 199 道複驗題）和教師與訓練工具。第一次執行 install 時，會自動依電腦的硬體裝好**能用的最高品質版本**，所有東西都下載到**這個資料夾裡**。裝好之後，整個資料夾可以直接搬到另一台同系統的電腦使用。

## 安裝與啟動

| 系統 | 第一次安裝 | 之後啟動 |
|---|---|---|
| Windows 10/11 | 雙擊 `install.cmd` | 雙擊 `Vtuber.cmd` |
| macOS 12 以上（Apple Silicon / Intel） | 雙擊 `install.command` | 雙擊 `Vtuber.command` |
| Linux（x86_64 / aarch64，桌面環境） | 終端機執行 `./install.sh` | `./vtuber.sh` |

- 安裝時只會詢問一件事：是否同意 Live2D 使用條款，直接按 Enter 就是同意。其餘全部自動安裝。如果要無人值守安裝，可以加上 `--yes`，例如 `./install.sh --yes`。
- 整個安裝約需 30–90 分鐘，主要取決於網速。安裝中斷或失敗時，再執行一次 install 即可，已經完成的步驟會自動略過。安裝紀錄在 `.internal/install.log`。
- 請把資料夾放在**路徑沒有空白**的位置，例如 `C:\VTuber` 或 `~/VTuber`。

## 自動安裝的內容

| 元件 | 大小（約） | 什麼情況會安裝 |
|---|---|---|
| Miniforge + Python 3.10 專用環境 | 0.5 GB | 全部（放在 `conda/`、`env/`，不會動到系統原有的 Python） |
| 介面與文字套件（pywebview、OpenCC、fugashi/UniDic、pykakasi、onnxruntime、pypinyin） | 0.3 GB | 全部（Linux 另含 Qt WebEngine） |
| Live2D Cubism Core + 官方範例角色 Haru、Hiyori、Mao、Wanko | 15 MB | 全部 |
| Ollama + 聊天模型 `qwen3.5:4b` | 3.5 GB | 全部 |
| Breeze2-VITS 中文語音 | 120 MB | 全部 |
| g2pW 破音字模型 + OpenVoice 角色音色轉換 + PyTorch | 1.5 GB | 全部 |
| CosyVoice 3（日文語音、CosyVoice 中文語音） | 10 GB | 偵測到 NVIDIA 顯示卡時（Windows / Linux） |
| Whisper 語音輸入模型 | 0.6 GB | 偵測到 NVIDIA 顯示卡時（Windows / Linux） |
| WebView2 執行階段 | — | Windows 缺少時才安裝（Windows 11 已內建） |

## 各平台的功能

| 功能 | Windows / Linux + NVIDIA | Windows / Linux 無 NVIDIA | macOS |
|---|---|---|---|
| 單人與雙人聊天、小測驗 1.1、診斷評量、Live2D | ✓ | ✓ | ✓ |
| 中文語音（Breeze2 + g2pW 破音字） | ✓ | ✓ | ✓ |
| OpenVoice 角色音色 | ✓（GPU） | 使用原聲 | 使用原聲 |
| 日文語音、CosyVoice 中文語音、麥克風語音輸入 | ✓ | ✗ | ✗ |

CosyVoice 和 Whisper 需要 NVIDIA 顯示卡（CUDA），所以 macOS 無法使用。沒有這兩項時，語音選單請用「中文（Breeze2）」（預設就是這個）。如果選到「日文」或「中文」，畫面會顯示提示，文字聊天不受影響。

## 小測驗 1.1

- 199 道跨次複驗題已設為正式可用。題庫在 `quiz_bank/`，備課資料在 `knowledge/`。
- 教師審核工具在 `teacher/`，說明文件在 `docs/`。
- 模型評測：先關掉 VTuber，然後在這個資料夾執行 `env/bin/python training/eval_quiz_model.py`（Windows 用 `env\python.exe training\eval_quiz_model.py`）。

## 沿用原本電腦上的角色與聲音

- 角色：把原本的 `models/` 複製進來，就不會再下載範例角色。
- 角色聲音：WAV 檔放進 `WAV/`（中文聲音放 `WAV/中文/`）。
- 聊天模型：把原本的 `ollama_models/` 整個複製進來，就不必重新下載。
- CosyVoice：Windows 可以把原本的 `CosyVoice3/` 複製進來，省下約 9 GB 的下載。

## 各平台注意事項

- **macOS**：第一次雙擊 `.command` 如果被系統擋下，在 Finder 對檔案按右鍵選「打開」，或在終端機執行 `xattr -dr com.apple.quarantine <這個資料夾>`。
- **Linux**：介面使用 Qt WebEngine，需要桌面環境。如果啟動時提示缺少 `libxcb`、`libnss3` 之類的函式庫，Ubuntu/Debian 可執行：`sudo apt install libxcb-cursor0 libnss3 libxkbcommon-x11-0 libxcomposite1 libxdamage1 libxrandr2 libgbm1 libasound2`。Ollama 會放在這個資料夾裡，不會安裝成系統服務。
- **NVIDIA 驅動**：需要能執行 `nvidia-smi` 的驅動程式，CUDA 12.1 以上。

## 授權

Live2D Cubism Core 與範例角色依 Live2D 官方條款使用，安裝時會詢問是否同意。Breeze2-VITS、g2pW、OpenVoice、CosyVoice、Whisper、Ollama 以及聊天模型，各依其原始授權使用。
