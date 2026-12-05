#!/usr/bin/env python3
"""
把下載的 Kokoro 多語模型整理成 App 需要的最小集合（輸出到 app/models/kokoro-app/）：

- 只留 4 個中文聲音：voices.bin 只取這 4 個說話者，並同步改寫模型裡的
  n_speakers / speaker_names / id2speaker / speaker2id（sherpa-onnx 會檢查兩者一致）。
- 使用本專案修正破音字後的 lexicon-zh.txt 與 jieba user.dict.utf8（data/tts/）。
- espeak-ng-data 只留音素表與英文字典（中文走字典，不用 espeak 的 cmn_dict）；
  不放英文 lexicon、pos_dict；idf 只放一行（sherpa 只需要檔案存在，不做關鍵詞抽取）。
  以上都用 Python 版 sherpa-onnx 實測過：精簡前後合成出的聲音逐點相同。

用法（在 APP/SpeakBible 目錄）：python3 scripts/prepare_tts_assets.py
需要 pip 套件 onnx。
"""
import os, shutil, sys
import numpy as np
import onnx

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'app/models/kokoro')
OUT = os.path.join(ROOT, 'app/models/kokoro-app')
TTS = os.path.join(ROOT, 'data/tts')

# App 內的順序＝新 sid：淑芬、雅婷、志明、建宏（挑選依據見 docs/voices.md）
VOICES = ['zf_003', 'zf_018', 'zm_010', 'zm_013']

STYLE = 510 * 256  # 每個說話者 510×256 個 float32


def main():
    shutil.rmtree(OUT, ignore_errors=True)
    os.makedirs(OUT)
    m = onnx.load(os.path.join(SRC, 'model.int8.onnx'))
    meta = {p.key: p for p in m.metadata_props}
    names = meta['speaker_names'].value.split(',')
    n = int(meta['n_speakers'].value)
    assert n == len(names), (n, len(names))
    dims = [int(x) for x in meta['style_dim'].value.split(',')]
    assert dims[0] * dims[-1] == STYLE, dims

    allv = np.fromfile(os.path.join(SRC, 'voices.bin'), dtype=np.float32)
    assert allv.size == n * STYLE, (allv.size, n)
    allv = allv.reshape(n, STYLE)
    ids = [names.index(v) for v in VOICES]
    allv[ids].astype(np.float32).tofile(os.path.join(OUT, 'voices.bin'))

    meta['n_speakers'].value = str(len(VOICES))
    meta['speaker_names'].value = ','.join(VOICES)
    meta['id2speaker'].value = ','.join(f'{i}->{v}' for i, v in enumerate(VOICES))
    meta['speaker2id'].value = ','.join(f'{v}->{i}' for i, v in enumerate(VOICES))
    onnx.save(m, os.path.join(OUT, 'model.int8.onnx'))

    for f in ['tokens.txt', 'date-zh.fst', 'number-zh.fst', 'phone-zh.fst', 'LICENSE']:
        shutil.copy(os.path.join(SRC, f), os.path.join(OUT, f))
    shutil.copy(os.path.join(TTS, 'lexicon-zh.txt'), os.path.join(OUT, 'lexicon-zh.txt'))

    es_src, es_out = os.path.join(SRC, 'espeak-ng-data'), os.path.join(OUT, 'espeak-ng-data')
    os.makedirs(es_out)
    for f in ['phondata', 'phonindex', 'phontab', 'phondata-manifest', 'intonations', 'en_dict']:
        shutil.copy(os.path.join(es_src, f), os.path.join(es_out, f))

    d_src, d_out = os.path.join(SRC, 'dict'), os.path.join(OUT, 'dict')
    os.makedirs(d_out)
    for f in ['jieba.dict.utf8', 'hmm_model.utf8', 'stop_words.utf8']:
        shutil.copy(os.path.join(d_src, f), os.path.join(d_out, f))
    shutil.copy(os.path.join(TTS, 'user.dict.utf8'), os.path.join(d_out, 'user.dict.utf8'))
    with open(os.path.join(d_out, 'idf.utf8'), 'w', encoding='utf-8') as fh:
        fh.write('的 1.0\n')

    total = 0
    for dp, _, fs in os.walk(OUT):
        for f in fs:
            total += os.path.getsize(os.path.join(dp, f))
    print(f'kokoro-app：{total / 1e6:.1f} MB，聲音 {VOICES}')


if __name__ == '__main__':
    sys.exit(main())
