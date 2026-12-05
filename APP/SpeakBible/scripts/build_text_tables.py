#!/usr/bin/env python3
"""產生搜尋與語音比對用的字表（只用於索引與查詢，不改經文顯示）。

輸出：
  data/generated/t2s.tsv     繁→簡單字對照（來源 OpenCC TSCharacters.txt，Apache-2.0）
  data/generated/pinyin.tsv  單字→無聲調拼音（可多個，以逗號分隔；來源 pypinyin，MIT）
需求：pip install pypinyin
"""
import os
import pypinyin
from pypinyin import Style

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GEN = os.path.join(ROOT, "data", "generated")

t2s = {}
with open(os.path.join(ROOT, "data", "source", "opencc", "TSCharacters.txt"), encoding="utf-8") as f:
    for line in f:
        if line.startswith("#") or not line.strip():
            continue
        k, v = line.rstrip("\n").split("\t")
        if len(k) == 1:
            t2s[k] = v.split(" ")[0]
# 經文常見但 OpenCC 單字表沒有的異體（只影響搜尋正規化）
for k, v in {"裡": "里", "着": "着", "祂": "他", "衪": "他"}.items():
    t2s.setdefault(k, v)

with open(os.path.join(GEN, "t2s.tsv"), "w", encoding="utf-8", newline="\n") as f:
    for k in sorted(t2s):
        if t2s[k] != k:
            f.write(f"{k}\t{t2s[k]}\n")

chars = set()
with open(os.path.join(GEN, "bible.tsv"), encoding="utf-8") as f:
    for line in f:
        chars.update(line)
chars.update(t2s.keys())
chars.update(t2s.values())
for cp in range(0x4E00, 0xA000):  # CJK 基本區，涵蓋 ASR 可能輸出的簡體字
    chars.add(chr(cp))

n = 0
with open(os.path.join(GEN, "pinyin.tsv"), "w", encoding="utf-8", newline="\n") as f:
    for ch in sorted(chars):
        if not ("一" <= ch <= "鿿" or "㐀" <= ch <= "䶿"):
            continue
        r = pypinyin.pinyin(ch, style=Style.NORMAL, heteronym=True, errors="ignore")
        if not r or not r[0]:
            continue
        ys = []
        for y in r[0]:
            y = y.replace("ü", "v")
            if y and y not in ys:
                ys.append(y)
        f.write(f"{ch}\t{','.join(ys)}\n")
        n += 1
print("t2s", len(t2s), "pinyin", n, "pypinyin", pypinyin.__version__)
