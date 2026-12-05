#!/usr/bin/env bash
# 下載離線語音模型與 sherpa-onnx Android 函式庫，並以 SHA-256 驗證。
# 輸出到 app/models/（不進 git）。在 APP/SpeakBible 目錄執行：bash scripts/fetch_models.sh
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=app/models
CACHE=${MODEL_CACHE:-$HOME/.cache/speakbible}
mkdir -p "$OUT" "$CACHE"

SHERPA_VERSION=2.0.3
REL=https://github.com/k2-fsa/sherpa-onnx/releases/download

fetch() { # url file sha256
  local url=$1 file=$2 sha=$3
  if [ ! -f "$CACHE/$file" ] || ! echo "$sha  $CACHE/$file" | sha256sum -c --quiet - 2>/dev/null; then
    echo "下載 $file"
    curl -fL --retry 3 -o "$CACHE/$file.part" "$url"
    mv "$CACHE/$file.part" "$CACHE/$file"
  fi
  echo "$sha  $CACHE/$file" | sha256sum -c -
}

fetch "$REL/v$SHERPA_VERSION/sherpa-onnx-$SHERPA_VERSION.aar" sherpa-onnx-$SHERPA_VERSION.aar \
  4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50
# Kokoro 只給 scripts/make_asr_roundtrip.py 產生測試語音用（App 不含）：WITH_KOKORO=1 才下載
if [ -n "${WITH_KOKORO:-}" ]; then
fetch "$REL/tts-models/kokoro-int8-multi-lang-v1_1.tar.bz2" kokoro-int8-multi-lang-v1_1.tar.bz2 \
  259c9c8bc906d6078e4e0570421885dabb68b539c2f970fcbb890a58eeaf3e9c
fi
fetch "$REL/asr-models/sherpa-onnx-streaming-zipformer-small-ctc-zh-int8-2025-04-01.tar.bz2" asr-zh-int8-2025-04-01.tar.bz2 \
  b3b309f7ce4a737195fcc6963ea19b0653a7d3401580af5ae0d3e284cbb71f0b

cp "$CACHE/sherpa-onnx-$SHERPA_VERSION.aar" "$OUT/sherpa-onnx.aar"
# 解壓：壓縮檔的最上層目錄名稱（以及是否有 ./ 開頭）不一定，找到含 model.int8.onnx 的資料夾再搬過去
extract() { # tarball dest
  local tb=$1 dest=$2 tmp
  [ -f "$dest/model.int8.onnx" ] && return
  tmp=$(mktemp -d)
  tar -xjf "$tb" -C "$tmp"
  rm -rf "$dest"
  mv "$(dirname "$(find "$tmp" -name model.int8.onnx | head -1)")" "$dest"
  rm -rf "$tmp"
}
[ -n "${WITH_KOKORO:-}" ] && extract "$CACHE/kokoro-int8-multi-lang-v1_1.tar.bz2" "$OUT/kokoro"
extract "$CACHE/asr-zh-int8-2025-04-01.tar.bz2" "$OUT/asr"
echo "完成：$(du -sh $OUT | cut -f1)"
