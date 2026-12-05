#!/usr/bin/env python3
"""
從和合本全文挑「聖經用詞」給辨識器偏向（hotwords，sherpa-onnx contextual biasing）：
書卷名、常見人名地名與信仰用詞（經文中常出現、一般說話少見的 2–4 字詞）。
輸出簡體（辨識模型輸出簡體）到 data/generated/hotwords.txt。
"""
import os, re, collections
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
t2s = {}
for l in open(os.path.join(ROOT, 'data/generated/t2s.tsv'), encoding='utf-8'):
    p = l.rstrip('\n').split('\t')
    if len(p) >= 2: t2s[p[0]] = p[1]
S = lambda s: ''.join(t2s.get(c, c) for c in s)
text = []
for l in open(os.path.join(ROOT, 'data/generated/bible.tsv'), encoding='utf-8'):
    if l.startswith('#'): continue
    p = l.rstrip('\n').split('\t')
    if len(p) > 6: text.append(S(p[6]))
segs = [x for t in text for x in re.split(r'[^一-鿿]+', t) if x]
cnt = collections.Counter()
for s in segs:
    for n in (2, 3, 4):
        for i in range(len(s) - n + 1):
            cnt[s[i:i + n]] += 1
# 只保留「不是更長詞一部分」的高頻片段（去掉「耶和」這種被「耶和華」包住的）
words = set()
for w, c in cnt.items():
    n = len(w)
    if (n == 2 and c >= 150) or (n == 3 and c >= 40) or (n == 4 and c >= 25):
        words.add(w)
def contained(w):
    return any(w != o and w in o and cnt[o] >= 0.8 * cnt[w] for o in words if len(o) > len(w))
# 一般中文常用（jieba 詞頻高）的不算聖經用詞；頭尾是虛詞的片段也不要
general = {}
jd = os.path.join(ROOT, 'app/models/kokoro/dict/jieba.dict.utf8')
if os.path.exists(jd):
    for l in open(jd, encoding='utf-8'):
        p = l.split()
        if len(p) >= 2: general[p[0]] = int(p[1])
EDGE = set('的了们在是就也和与为于之所要必这那有说我你他她它把被向从对给将又都还而且并')
def biblical(w):
    if w[0] in EDGE or w[-1] in EDGE: return False
    g = general.get(w, 0)
    return g < 2000 or cnt[w] * 50 > g
keep = sorted((w for w in words if not contained(w) and biblical(w)), key=lambda w: -cnt[w])
books = []
for l in open(os.path.join(ROOT, 'core/src/main/kotlin/tw/speakbible/core/Books.kt'), encoding='utf-8'):
    books += [S(m.group(1)) for m in re.finditer(r'"[A-Z0-9]{3}\|([^|"]+)\|', l)]
out = list(dict.fromkeys(books + keep))
with open(os.path.join(ROOT, 'data/generated/hotwords.txt'), 'w', encoding='utf-8') as f:
    f.write('\n'.join(out) + '\n')
print(len(out), out[:80])
