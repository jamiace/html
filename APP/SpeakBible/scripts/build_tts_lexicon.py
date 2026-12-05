#!/usr/bin/env python3
"""為 Kokoro 中文朗讀產生「繁體經文用」的讀音字典。

問題：Kokoro v1.1-zh 的斷詞字典（jieba）與讀音字典（lexicon）幾乎都是簡體詞，
繁體經文斷不成詞，只能逐字查單字預設讀音，因此「耶和華」「差遣」「長久」這類破音字常唸錯。

做法（只改讀音資料，不改經文）：
1. 經文中每個 2–4 字的繁體片段，轉成簡體後若是字典裡的詞，就把繁體寫法加入兩個字典，
   讀音與詞頻沿用簡體詞（等於讓繁體經文得到和簡體一樣的斷詞與讀音）。
2. 少數聖經常用字改單字預設讀音、加入專有詞（見 MANUAL）。
3. 以 pypinyin（依詞組判斷讀音，用簡體字串計算）為參考估計讀錯的字數，列在報告中。
輸出：data/tts/lexicon-zh.txt、data/tts/user.dict.utf8、docs/tts-pronunciation-report.md
需求：pip install pypinyin；jieba 0.42.1（純 Python）；先執行 scripts/fetch_models.sh
"""
import collections
import os
import re
import sys

import jieba
import logging
from pypinyin import pinyin, Style

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
K = os.path.join(ROOT, "app", "models", "kokoro")
GEN = os.path.join(ROOT, "data", "generated")
OUT = os.path.join(ROOT, "data", "tts")
HAN = re.compile(r"[一-鿿]+")

jieba.setLogLevel(logging.WARNING)

# 單字預設讀音（聖經中絕大多數的用法）與專有詞
MANUAL_SINGLE = {
    "耶": "ye1",   # 耶和華、耶穌、耶利哥…
    "地": "di4",   # 天地、地上；副詞用法「大大地」另有詞條
    "差": "chai1", # 差遣、差他的兒子
    "得": "de2",   # 得着、得救、得勝；補語用法由詞條處理
    "乾": "gan1",  # 地乾了、乾地（乾坤少見）
    "蹟": "ji4", "跡": "ji4",
}
MANUAL_WORDS = {
    "耶和華": "ye1 he2 hua2", "耶穌": "ye1 su1", "基督": "ji1 du1", "以色列": "yi3 se4 lie4",
    "差遣": "chai1 qian3", "差派": "chai1 pai4", "差人": "chai1 ren2", "差他": "chai1 ta1",
    "長子": "zhang3 zi3", "長老": "zhang3 lao3", "長大": "zhang3 da4",
    "長久": "chang2 jiu3", "長遠": "chang2 yuan3", "長壽": "chang2 shou4", "長闊": "chang2 kuo4",
    "得着": "de2 zhao2", "得救": "de2 jiu4", "得勝": "de2 sheng4", "得罪": "de2 zui4",
    "曉得": "xiao3 de5", "記得": "ji4 de5", "覺得": "jue2 de5", "免得": "mian3 de5", "省得": "sheng3 de5",
    "大大地": "da4 da4 de5", "好好地": "hao3 hao3 de5", "切切地": "qie4 qie4 de5", "重重地": "zhong4 zhong4 de5",
    "暗暗地": "an4 an4 de5", "默默地": "mo4 mo4 de5", "慢慢地": "man4 man4 de5", "常常地": "chang2 chang2 de5",
    "天地": "tian1 di4", "地上": "di4 shang4", "遍地": "bian4 di4", "全地": "quan2 di4",
    "為甚麼": "wei4 shen2 me5", "甚麼": "shen2 me5", "少年": "shao4 nian2", "少年人": "shao4 nian2 ren2",
    "行走": "xing2 zou3", "正月": "zheng1 yue4", "名分": "ming2 fen4", "本分": "ben3 fen4",
    "傳道": "chuan2 dao4", "傳道書": "chuan2 dao4 shu1", "列王紀": "lie4 wang2 ji4",
    "降世": "jiang4 shi4", "降服": "xiang2 fu2", "投降": "tou2 xiang2",
    "應許": "ying1 xu3", "應當": "ying1 dang1", "應驗": "ying4 yan4",
    "祭司長": "ji4 si1 zhang3", "百夫長": "bai3 fu1 zhang3", "千夫長": "qian1 fu1 zhang3",
    "和散那": "he2 san3 na4", "神蹟": "shen2 ji4", "奇事": "qi2 shi4", "阿們": "a1 men2", "哈利路亞": "ha1 li4 lu4 ya4",
}

# 參考讀音（pypinyin）已知會判錯的情況：不採用
PYPINYIN_DISTRUST = {("行", "hang2"), ("的", "di1"), ("的", "di2"), ("了", "liao3"), ("落", "la4"),
                     ("切", "qie1"), ("重", "chong2"), ("得", "dei3"), ("地", "de5"), ("差", "cha4"), ("差", "cha1")}


def load_lex(path):
    lex = {}
    order = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            p = line.split()
            if not p:
                continue
            if p[0] not in lex:
                lex[p[0]] = " ".join(p[1:])
                order.append(p[0])
    return lex, order


def load_t2s():
    m = {}
    with open(os.path.join(GEN, "t2s.tsv"), encoding="utf-8") as f:
        for line in f:
            k, v = line.rstrip("\n").split("\t")
            m[k] = v
    return m


def main():
    lex, order = load_lex(os.path.join(K, "lexicon-zh.txt"))
    t2s = load_t2s()
    # 詞頻：jieba 主字典＋原 user dict
    freq = {}
    for name in ("jieba.dict.utf8", "user.dict.utf8"):
        with open(os.path.join(K, "dict", name), encoding="utf-8") as f:
            for line in f:
                p = line.split()
                if len(p) >= 2 and p[1].isdigit():
                    freq.setdefault(p[0], (int(p[1]), p[2] if len(p) > 2 else "n"))
                elif p:
                    freq.setdefault(p[0], (10000, "n"))

    # 拼音 -> Kokoro phones（由無歧義單字推得）
    vote = collections.defaultdict(collections.Counter)
    for ch, ph in lex.items():
        if len(ch) == 1 and "一" <= ch <= "鿿":
            hs = pinyin(ch, style=Style.TONE3, heteronym=True, neutral_tone_with_five=True)[0]
            if len(hs) == 1:
                vote[hs[0]][ph] += 1
    syl = {s: c.most_common(1)[0][0] for s, c in vote.items()}
    for base in list(syl):
        for t in "12345":
            k = base[:-1] + t
            if k not in syl:
                syl[k] = syl[base].rsplit(" ", 1)[0] + " " + t

    def phones(readings):
        out = []
        for r in readings.split():
            if r not in syl:
                return None
            out.append(syl[r])
        return " ".join(out)

    verses = []
    with open(os.path.join(GEN, "bible.tsv"), encoding="utf-8") as f:
        for line in f:
            if line.startswith("#"):
                continue
            p = line.rstrip("\n").split("\t")
            verses.append((f"{p[0]} {p[1]}:{p[2]}", p[6]))

    # 1. 繁體 n-gram -> 簡體詞
    added_lex = {}
    added_dict = {}
    seen = set()
    for _, text in verses:
        for chunk in HAN.findall(text):
            for n in (2, 3, 4):
                for i in range(len(chunk) - n + 1):
                    g = chunk[i:i + n]
                    if g in seen:
                        continue
                    seen.add(g)
                    s = "".join(t2s.get(c, c) for c in g)
                    if s == g:
                        continue
                    if s in lex and g not in lex:
                        added_lex[g] = lex[s]
                    if s in freq and g not in freq:
                        added_dict[g] = freq[s]
    n_transfer = len(added_lex)

    # 2. 手動
    changed_single = {}
    for ch, r in MANUAL_SINGLE.items():
        ph = phones(r)
        changed_single[ch] = (lex.get(ch), ph)
        lex[ch] = ph
    for w, r in MANUAL_WORDS.items():
        ph = phones(r)
        if ph is None:
            sys.exit(f"no phones for {w} {r}")
        added_lex[w] = ph
        added_dict[w] = (200000, "n")

    # 3. 模擬 Kokoro 前端，與 pypinyin 比對
    def setup_jieba():
        jieba.set_dictionary(os.path.join(K, "dict", "jieba.dict.utf8"))
        jieba.initialize()
        jieba.load_userdict(os.path.join(K, "dict", "user.dict.utf8"))
        for w, (fq, tag) in added_dict.items():
            jieba.add_word(w, freq=fq, tag=tag)

    def tts_readings(text, L):
        res = []
        for seg in jieba.cut(text, HMM=True):
            if seg in L:
                ph = L[seg].split()
                chunks, cur = [], []
                for x in ph:
                    cur.append(x)
                    if x in "12345":
                        chunks.append(" ".join(cur))
                        cur = []
                if len(chunks) == len(seg):
                    res += list(zip(seg, chunks, [seg] * len(seg)))
                    continue
            for ch in seg:
                res.append((ch, L.get(ch), seg))
        return res

    def is_real_error(ch, exp, got_ph):
        if got_ph is None or exp is None:
            return False
        e_ph = syl.get(exp)
        if e_ph is None or e_ph == got_ph:
            return False
        if (ch, exp) in PYPINYIN_DISTRUST or ch in "一不":
            return False
        e_base, e_t = e_ph.rsplit(" ", 1)
        g_base, g_t = got_ph.rsplit(" ", 1)
        if e_base == g_base:
            if "5" in (e_t, g_t) and ch != "得":
                return False      # 輕聲差異
            if g_t == "2" and e_t == "3":
                return False      # 三聲變調
        return True

    lex_all = dict(lex)
    lex_all.update(added_lex)

    def evaluate(L, collect=False):
        bad = collections.Counter()
        examples = {}
        total = 0
        fixes = collections.defaultdict(collections.Counter)
        for ref, text in verses:
            for chunk in HAN.findall(text):
                # 參考讀音用簡體字串計算（pypinyin 的詞組資料以簡體為主）
                exp = [x[0] for x in pinyin("".join(t2s.get(c, c) for c in chunk), style=Style.TONE3, neutral_tone_with_five=True)]
                got = tts_readings(chunk, L)
                if len(got) != len(chunk):
                    continue
                for i, (ch, g, seg) in enumerate(got):
                    total += 1
                    if is_real_error(ch, exp[i], g):
                        bad[(ch, exp[i])] += 1
                        examples.setdefault((ch, exp[i]), (ref, chunk[max(0, i - 4):i + 5]))
                        if collect:
                            # 修正用詞：取前後各一字組成的雙字詞，讀音用 pypinyin
                            for a, b in ((i - 1, i + 1), (i, i + 2)):
                                if a >= 0 and b <= len(chunk) and b - a == 2:
                                    w = chunk[a:b]
                                    fixes[w][" ".join(exp[a:b])] += 1
        return total, bad, examples, fixes

    setup_jieba()
    total0, bad0, _, _ = evaluate(load_lex(os.path.join(K, "lexicon-zh.txt"))[0])
    total1, bad1, ex1, fixes = evaluate(lex_all, collect=True)

    # 對殘餘錯誤加入雙字詞修正（只收出現 2 次以上、讀音一致的）
    n_fix = 0
    for w, c in fixes.items():
        r, cnt = c.most_common(1)[0]
        if True:  # 實測：自動加雙字詞會打亂斷詞、反而變差，因此不採用（保留程式供參考）
            continue
        if cnt < 2 or w in added_lex or w in lex:
            continue
        if any((ch, rr) in PYPINYIN_DISTRUST for ch, rr in zip(w, r.split())):
            continue
        ph = phones(r)
        if ph is None:
            continue
        added_lex[w] = ph
        added_dict[w] = (150000, "n")
        jieba.add_word(w, freq=150000, tag="n")
        n_fix += 1
    lex_all.update(added_lex)
    total2, bad2, ex2, _ = evaluate(lex_all)

    os.makedirs(OUT, exist_ok=True)
    with open(os.path.join(OUT, "lexicon-zh.txt"), "w", encoding="utf-8", newline="\n") as f:
        for k in order:
            f.write(f"{k} {lex[k]}\n")
        for k in sorted(added_lex):
            if k not in lex:
                f.write(f"{k} {added_lex[k]}\n")
    with open(os.path.join(OUT, "user.dict.utf8"), "w", encoding="utf-8", newline="\n") as f:
        with open(os.path.join(K, "dict", "user.dict.utf8"), encoding="utf-8") as src:
            f.write(src.read().rstrip("\n") + "\n")
        for k in sorted(added_dict):
            fq, tag = added_dict[k]
            f.write(f"{k} {fq} {tag}\n")

    rep = os.path.join(ROOT, "docs", "tts-pronunciation-report.md")
    with open(rep, "w", encoding="utf-8") as f:
        f.write("# 朗讀讀音實測報告（Kokoro v1.1-zh，繁體和合本）\n\n")
        f.write("以 Kokoro 的實際斷詞與讀音字典模擬全本經文的讀音，和 pypinyin 依詞組判斷的讀音比對。"
                "只計算確定是讀錯的情況（不同音節，或有意義的聲調差異；輕聲與三聲變調不算錯）。"
                "pypinyin 也會判錯，下表的數字是估計，不是真人聽測。\n\n")
        f.write(f"| 階段 | 比對字數 | 可能讀錯 |\n|---|---:|---:|\n")
        f.write(f"| 原始字典 | {total0:,} | {sum(bad0.values()):,} |\n")
        f.write(f"| 加入繁體詞（{n_transfer:,} 詞）與手動修正 | {total1:,} | {sum(bad1.values()):,} |\n")
        f.write("\n")
        f.write("## 單字預設讀音調整\n\n| 字 | 原本 | 改為 |\n|---|---|---|\n")
        for ch, (a, b) in changed_single.items():
            f.write(f"| {ch} | {a} | {b} |\n")
        f.write("\n## 原始字典最常讀錯的字（修正前）\n\n| 字 | 應讀 | 次數 |\n|---|---|---:|\n")
        for (ch, e), v in bad0.most_common(25):
            f.write(f"| {ch} | {e} | {v} |\n")
        f.write("\n## 修正後仍可能讀錯（前 40 項，含 pypinyin 本身判錯的情況）\n\n| 字 | 參考讀音 | 次數 | 例 |\n|---|---|---:|---|\n")
        for (ch, e), v in bad2.most_common(40):
            r, ctx = ex2[(ch, e)]
            f.write(f"| {ch} | {e} | {v} | {r}「{ctx}」 |\n")
    print(f"before {sum(bad0.values())} after-transfer {sum(bad1.values())} final {sum(bad2.values())}; transfer {n_transfer} fixes {n_fix}")


if __name__ == "__main__":
    main()
