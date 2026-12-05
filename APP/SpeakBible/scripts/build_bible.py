#!/usr/bin/env python3
"""從 eBible cmn-cu89t 的 USFM 產生 App 使用的經文資料。

用法：python3 scripts/build_bible.py
輸入：data/source/cmn-cu89t-usfm/*.usfm（eBible.org 原始檔，未修改）
輸出：data/generated/bible.tsv、data/generated/manifest.json

bible.tsv 每列一節（節橋合為一列），欄位以 TAB 分隔：
  book  chapter  verse_start  verse_end  flags  heading  text  note
flags：p = 這節開始新段落。heading：節前的小標題（多個以 ¶ 連接）。
text：顯示用原文（已移除註腳、專名線等標記，不改任何字）。
note：註腳文字（多個以 ¶ 連接）。

經文只來自來源檔；本程式不新增、不改寫任何經文字句。
"""
import hashlib
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "data", "source", "cmn-cu89t-usfm")
OUT = os.path.join(ROOT, "data", "generated")

BOOKS = ("GEN EXO LEV NUM DEU JOS JDG RUT 1SA 2SA 1KI 2KI 1CH 2CH EZR NEH EST JOB PSA PRO ECC SNG ISA JER LAM "
         "EZK DAN HOS JOL AMO OBA JON MIC NAM HAB ZEP HAG ZEC MAL MAT MRK LUK JHN ACT ROM 1CO 2CO GAL EPH PHP COL "
         "1TH 2TH 1TI 2TI TIT PHM HEB JAS 1PE 2PE 1JN 2JN 3JN JUD REV").split()

FOOTNOTE = re.compile(r"\\f\s.*?\\f\*", re.S)
INLINE_MARK = re.compile(r"\\\+?(pn|add|qs|wj|nd|k|w|tl|qt|bk|it|bd|em|sc)\*?\s?")


def clean_inline(s: str) -> str:
    s = INLINE_MARK.sub("", s)
    s = s.replace("\\fv", "").replace("\\fv*", "")
    s = re.sub(r"\s+", "", s)  # 中文經文不需要空白；來源中的空白只是排版
    return s


def note_text(raw: str) -> str:
    # \f - \fr 1:16 \ft 髒物：或譯翎毛\f*
    body = re.sub(r"^\\f\s+\S+\s*", "", raw)
    body = re.sub(r"\\fr\s+\S+\s*", "", body)
    body = body.replace("\\f*", "")
    body = re.sub(r"\\fv\*?\s?", "", body)
    body = re.sub(r"\\f[tqk]\s?", "", body)
    return re.sub(r"\s+", "", body)


def parse_book(path: str, code: str):
    with open(path, encoding="utf-8") as f:
        data = f.read()
    name = re.search(r"^\\h\s+(.+?)\s*$", data, re.M).group(1).strip()
    rows = []
    chapter = 0
    state = {"heading": [], "para": True}

    def cont(text):
        # 接續文字屬於目前（最後一個）節
        if not rows or rows[-1]["c"] != chapter:
            raise ValueError(f"text without verse in {code} {chapter}: {text!r}")
        append_text(rows[-1], text)

    def verse(text):
        handle_verse(text, code, chapter, state["heading"], state["para"], rows)
        state["heading"] = []
        state["para"] = False

    # 依「行首反斜線」切開；沒有標記的行會併入前一個片段
    for tok in re.split(r"(?m)^(?=\\)", data):
        m = re.match(r"\\(\w+)\s?(.*)", tok, re.S)
        if not m:
            continue
        tag, rest = m.group(1), m.group(2)
        if tag in ("pn", "add", "qs", "wj", "nd", "f"):
            cont(tok)
        elif tag == "c":
            chapter = int(rest.strip())
            state["para"] = True
        elif tag in ("s1", "s2", "ms1", "d", "sp"):
            state["heading"].append(clean_inline(rest))
            state["para"] = True
        elif tag in ("p", "m", "b", "q1", "q2", "q"):
            if tag in ("p", "m", "b"):
                state["para"] = True
            r = rest.strip()
            if not r:
                continue
            if r.startswith("\\v "):
                verse(r[3:])
            else:
                cont(rest)  # 節中換段或詩歌下一行
        elif tag == "v":
            verse(rest)
        elif tag in ("id", "h", "toc1", "toc2", "toc3", "mt1", "mt", "r", "ide", "rem"):
            continue
        else:
            raise ValueError(f"unknown tag \\{tag} in {code}")
    return name, rows


def handle_verse(rest, code, chapter, heading, para, rows):
    vm = re.match(r"(\d+)(?:-(\d+))?\s*(.*)", rest, re.S)
    vs = int(vm.group(1))
    ve = int(vm.group(2) or vs)
    row = {"book": code, "c": chapter, "vs": vs, "ve": ve, "p": para,
           "heading": list(heading), "text": "", "notes": []}
    append_text(row, vm.group(3))
    rows.append(row)


def append_text(row, s):
    for n in FOOTNOTE.findall(s):
        row["notes"].append(note_text(n))
    s = FOOTNOTE.sub("", s)
    row["text"] += clean_inline(s)


def main():
    os.makedirs(OUT, exist_ok=True)
    files = sorted(os.listdir(SRC))
    by_code = {}
    for f in files:
        if f.endswith(".usfm"):
            by_code[f[3:6]] = os.path.join(SRC, f)
    missing = [b for b in BOOKS if b not in by_code]
    if missing:
        sys.exit(f"missing books: {missing}")

    src_hash = hashlib.sha256()
    out_rows = []
    names = {}
    chapters = 0
    for code in BOOKS:
        with open(by_code[code], "rb") as fh:
            src_hash.update(fh.read())
        name, rows = parse_book(by_code[code], code)
        names[code] = name
        chapters += len({r["c"] for r in rows})
        keys = set()
        for r in rows:
            k = (r["c"], r["vs"])
            if k in keys:
                sys.exit(f"duplicate verse {code} {k}")
            keys.add(k)
            if not r["text"]:
                sys.exit(f"empty verse {code} {k}")
            for field in ("text",):
                if "\\" in r[field] or "\t" in r[field]:
                    sys.exit(f"marker left in {code} {k}: {r[field]}")
            out_rows.append(r)

    if chapters != 1189:
        sys.exit(f"chapter count {chapters} != 1189")

    tsv = os.path.join(OUT, "bible.tsv")
    with open(tsv, "w", encoding="utf-8", newline="\n") as f:
        f.write("#cmn-cu89t\n")
        for r in out_rows:
            f.write("\t".join([
                r["book"], str(r["c"]), str(r["vs"]), str(r["ve"]), "p" if r["p"] else "",
                "¶".join(r["heading"]), r["text"], "¶".join(r["notes"])]) + "\n")
    with open(tsv, "rb") as fh:
        tsv_sha = hashlib.sha256(fh.read()).hexdigest()

    manifest = {
        "edition_id": "cmn-cu89t",
        "display_name": "新標點和合本（繁體，上帝版）",
        "source_url": "https://ebible.org/find/details.php?id=cmn-cu89t",
        "source_license_label": "Public Domain (eBible.org copyright page, see data/source/cmn-cu89t-copr.htm)",
        "source_files": "data/source/cmn-cu89t-usfm (66 USFM files, unmodified)",
        "source_sha256": src_hash.hexdigest(),
        "generated_sha256": tsv_sha,
        "book_count": len(BOOKS),
        "chapter_count": chapters,
        "verse_row_count": len(out_rows),
        "bridged_rows": sum(1 for r in out_rows if r["ve"] != r["vs"]),
        "footnote_rows": sum(1 for r in out_rows if r["notes"]),
        "schema_version": 1,
    }
    with open(os.path.join(OUT, "manifest.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
    print(json.dumps(manifest, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
