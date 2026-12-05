#!/usr/bin/env python3
"""
把 make_asr_roundtrip.py 存下的錄音（SAVE_WAV 資料夾）用指定的辨識模型重新串流辨識，
輸出 AsrRoundTripTest 可讀的回放檔，用來比較不同模型與聖經用詞偏向（hotwords）。
用法：python3 scripts/asr_replay.py 模型種類(ctc|transducer) 模型資料夾 錄音資料夾 輸出檔 [hotwords 檔] [hotwords 分數]
"""
import os, sys, glob
import numpy as np, soundfile as sf
import sherpa_onnx

kind, mdir, wdir, out = sys.argv[1:5]
hot = sys.argv[5] if len(sys.argv) > 5 else ''
score = float(sys.argv[6]) if len(sys.argv) > 6 else 1.5


def pick(pat):
    c = sorted(glob.glob(os.path.join(mdir, pat)))
    i8 = [x for x in c if 'int8' in x]
    return (i8 or c)[0]


common = dict(tokens=os.path.join(mdir, 'tokens.txt'), num_threads=2, enable_endpoint_detection=True,
              rule1_min_trailing_silence=2.4, rule2_min_trailing_silence=1.2, rule3_min_utterance_length=20.0)
if kind == 'ctc':
    rec = sherpa_onnx.OnlineRecognizer.from_zipformer2_ctc(model=pick('model*.onnx'), **common)
else:
    extra = {}
    if hot:
        extra = dict(decoding_method='modified_beam_search', hotwords_file=hot, hotwords_score=score,
                     modeling_unit=os.environ.get('UNIT', 'cjkchar'), bpe_vocab=os.environ.get('BPE_VOCAB', ''), max_active_paths=4)
    rec = sherpa_onnx.OnlineRecognizer.from_transducer(
        encoder=pick('encoder*.onnx'), decoder=pick('decoder*.onnx'), joiner=pick('joiner*.onnx'), **common, **extra)

idx = [l.rstrip('\n').split('\t') for l in open(os.path.join(wdir, 'index.tsv'), encoding='utf-8')]
with open(out, 'w', encoding='utf-8') as f:
    f.write('# id\tbook\tchapter\tverse\tkind\tt_ms\tendpoint\tasr_text\n')
    for cid, b, c, v, k, text in idx:
        x, sr = sf.read(os.path.join(wdir, cid + '.wav'), dtype='float32')
        s = rec.create_stream()
        hop = sr // 10
        for j in range(0, len(x), hop):
            s.accept_waveform(sr, x[j:j + hop])
            while rec.is_ready(s):
                rec.decode_stream(s)
            t = rec.get_result(s)
            ep = rec.is_endpoint(s)
            f.write(f'{cid}\t{b}\t{c}\t{v}\t{k}\t{(j // hop + 1) * 100}\t{1 if ep else 0}\t{t}\n')
            if ep:
                rec.reset(s)
print('ok', out)
