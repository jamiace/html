#!/usr/bin/env python3
"""
產生語音尋經的端到端回放資料 data/test/asr_roundtrip.tsv：
1. 隨機抽經文（固定種子），用 Kokoro 的 100 個中文聲音隨機挑一個唸「這一節＋下一節開頭」，
   語速隨機、加上環境噪音與音量變化（模擬長輩在客廳拿手機唸）；另外唸幾句「書卷章節」口說。
   （Kokoro 只用來產生測試語音，App 本身不含。）
2. 用 App 的串流辨識模型每 100ms 餵一次，記下每一刻的辨識文字與 endpoint。
Kotlin 測試 AsrRoundTripTest 依 VoiceFinder 的規則回放。
用法：python3 scripts/make_asr_roundtrip.py [數量] [輸出檔名] [噪音 SNR dB，0=不加] [種子]
"""
import os, sys, random, re
import numpy as np
import sherpa_onnx

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
K = os.path.join(ROOT, 'app/models/kokoro/')
A = os.path.join(ROOT, 'app/models/asr/')
N = int(sys.argv[1]) if len(sys.argv) > 1 else 40
OUTNAME = sys.argv[2] if len(sys.argv) > 2 else 'asr_roundtrip.tsv'
SNR = float(sys.argv[3]) if len(sys.argv) > 3 else 0.0
SEED = int(sys.argv[4]) if len(sys.argv) > 4 else 20261205

tts = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(
    model=sherpa_onnx.OfflineTtsModelConfig(kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(
        model=K + 'model.int8.onnx', voices=K + 'voices.bin', tokens=K + 'tokens.txt',
        data_dir=K + 'espeak-ng-data', dict_dir=K + 'dict', lexicon=K + 'lexicon-zh.txt'), num_threads=4),
    rule_fsts=f'{K}date-zh.fst,{K}number-zh.fst,{K}phone-zh.fst', max_num_sentences=1))
rec = sherpa_onnx.OnlineRecognizer.from_zipformer2_ctc(
    tokens=A + 'tokens.txt', model=A + 'model.int8.onnx', num_threads=2,
    enable_endpoint_detection=True, rule1_min_trailing_silence=2.4, rule2_min_trailing_silence=1.2,
    rule3_min_utterance_length=20.0)

rows = []
for line in open(os.path.join(ROOT, 'data/generated/bible.tsv'), encoding='utf-8'):
    p = line.rstrip('\n').split('\t')
    if p[0].startswith('#') or len(p) < 7:
        continue
    rows.append((p[0], int(p[1]), int(p[2]), p[6]))

books = {}
for line in open(os.path.join(ROOT, 'core/src/main/kotlin/tw/speakbible/core/Books.kt'), encoding='utf-8'):
    for m in re.finditer(r'"([A-Z0-9]{3})\|([^|"]+)\|', line):
        books[m.group(1)] = m.group(2)

rnd = random.Random(SEED)
NSPK = tts.num_speakers
cases = []
for _ in range(N):
    i = rnd.randrange(len(rows) - 1)
    b, c, v, t = rows[i]
    nb, nc, _, nt = rows[i + 1]
    text = t + (nt[:12] if (nb, nc) == (b, c) else '')
    sid = rnd.randrange(3, NSPK) if SNR else rnd.randrange(4)
    cases.append((f'v{i}_s{sid}', b, c, v, 'verse', re.sub('[「」『』〔〕]', '', text), sid))
for b, c, v in [('JHN', 3, 16), ('PSA', 23, 1), ('ROM', 8, 28), ('GEN', 1, 1), ('MAT', 5, 3), ('ISA', 40, 31)]:
    if books:
        name = books[b]
        unit = '篇' if b == 'PSA' else '章'
        cases.append((f'ref_{b}{c}_{v}', b, c, v, 'ref', f'{name}第{c}{unit}第{v}節' if SNR else f'請翻到{name}第{c}{unit}第{v}節', rnd.randrange(3, NSPK) if SNR else 0))


def degrade(x, sr):
    """噪音（粉紅噪音，指定 SNR）＋隨機音量。"""
    if not SNR:
        return x
    w = np.random.default_rng(rnd.randrange(1 << 30)).standard_normal(len(x) + sr).astype(np.float32)
    f = np.fft.rfft(w); f[1:] /= np.sqrt(np.arange(1, len(f))); w = np.fft.irfft(f, n=len(x) + sr).astype(np.float32)
    px = np.mean(x ** 2) + 1e-9
    w *= np.sqrt(px / (np.mean(w ** 2) * 10 ** (SNR / 10)))
    y = np.concatenate([np.zeros(sr // 2, np.float32), x, np.zeros(sr // 2, np.float32)]) + w
    return (y * rnd.uniform(0.3, 1.0)).astype(np.float32)


def stream(x, sr):
    s = rec.create_stream()
    x = np.concatenate([np.zeros(int(sr * 0.3), np.float32), x, np.zeros(int(sr * 1.5), np.float32)]) if not SNR else x
    hop = sr // 10
    out = []
    for k in range(0, len(x), hop):
        s.accept_waveform(sr, x[k:k + hop])
        while rec.is_ready(s):
            rec.decode_stream(s)
        txt = rec.get_result(s)
        ep = rec.is_endpoint(s)
        out.append(((k // hop + 1) * 100, ep, txt))
        if ep:
            rec.reset(s)
    return out


os.makedirs(os.path.join(ROOT, 'data/test'), exist_ok=True)
with open(os.path.join(ROOT, 'data/test', OUTNAME), 'w', encoding='utf-8') as f:
    f.write('# id\tbook\tchapter\tverse\tkind\tt_ms\tendpoint\tasr_text（由 scripts/make_asr_roundtrip.py 產生）\n')
    for cid, b, c, v, kind, text, sid in cases:
        a = tts.generate(text, sid=sid, speed=rnd.uniform(0.8, 1.15) if SNR else 1.0)
        x = degrade(np.array(a.samples, dtype=np.float32), a.sample_rate)
        if os.environ.get('SAVE_WAV'):  # 另存語音，供比較不同辨識模型
            import soundfile as sf
            os.makedirs(os.environ['SAVE_WAV'], exist_ok=True)
            sf.write(os.path.join(os.environ['SAVE_WAV'], f'{cid}.wav'), x, a.sample_rate)
            with open(os.path.join(os.environ['SAVE_WAV'], 'index.tsv'), 'a', encoding='utf-8') as ix:
                ix.write(f'{cid}\t{b}\t{c}\t{v}\t{kind}\t{text}\n')
        for t, ep, txt in stream(x, a.sample_rate):
            f.write(f'{cid}\t{b}\t{c}\t{v}\t{kind}\t{t}\t{1 if ep else 0}\t{txt}\n')
        print(cid, text[:20], '→', txt if txt else '(endpoint)', flush=True)
