package tw.speakbible.core

/** 解析出的經文出處。verseStart 為 null 表示只有章。 */
data class ParsedReference(
    val book: Int,
    val chapter: Int,
    val verseStart: Int?,
    val verseEnd: Int?,
    /** 在輸入字串中的起訖位置（以清理後字串計）。 */
    val start: Int,
    val end: Int,
) {
    val target get() = VerseRef(book, chapter, verseStart ?: 1)
}

/** 結果：成功、或看得出是出處但章節超出範圍（不偷偷改正）。 */
sealed interface ReferenceResult {
    data class Ok(val ref: ParsedReference) : ReferenceResult
    data class OutOfRange(val bookName: String, val chapter: Int, val verse: Int?, val maxChapter: Int, val maxVerse: Int?) : ReferenceResult
}

/**
 * 章節引用解析（不用 AI，規則固定）。
 * - 手動輸入：接受縮寫與「約3:16」「詩23」「林前十三章」「約 3:16-18」等。
 * - 語音：只接受兩個字以上的書名，而且必須接著章數加「章／篇」或節數，避免一般講話誤觸發。
 */
class ReferenceParser(private val bible: Bible, private val norm: TextNorm) {

    private class Alias(val text: String, val book: Int, val spokenOk: Boolean)

    private val aliases: List<Alias>

    init {
        val list = ArrayList<Alias>()
        for (b in Books.all) {
            list += Alias(clean(b.name), b.index, true)
            list += Alias(clean(b.short), b.index, b.short.length >= 2 && b.short.length == b.name.length)
            for (a in b.spokenAliases) list += Alias(clean(a), b.index, a.length >= 2)
        }
        // 長的優先（「約翰一書」不可拆成「約翰」＋數字）
        aliases = list.distinctBy { it.text to it.book }.sortedByDescending { it.text.length }
    }

    /** 清理：繁→簡、全形→半形、去空白，保留冒號與連接號以便解析。 */
    fun clean(s: String): String {
        val sb = StringBuilder()
        for (c0 in s) {
            val c = when (c0) {
                '：', '∶', '﹕' -> ':'
                '－', '—', '–', '～', '~', '﹣' -> '-'
                '，', '、', ',' -> ','
                '.', '．', '‧', '·' -> ':'
                else -> c0
            }
            if (c == ':' || c == '-' || c == ',') { sb.append(c); continue }
            norm.normChar(c)?.let { sb.append(it) }
        }
        return sb.toString()
    }

    /** 手動輸入（搜尋框）。整串必須是一個出處，前後只允許空白。 */
    fun parseTyped(input: String): ReferenceResult? {
        val s = clean(input)
        if (s.isEmpty()) return null
        for (a in aliases) {
            if (!s.startsWith(a.text)) continue
            val r = parseNumbers(s, a.text.length, a.book, requireMarker = false) ?: continue
            if (r.second != s.length) continue
            return validate(r.first.copy(start = 0, end = r.second))
        }
        return null
    }

    /** 語音文字中尋找出處（例如「請翻到約翰福音第三章第十六節」）。回傳最後一個合法出處。 */
    fun findSpoken(text: String): ReferenceResult? {
        val s = clean(text)
        var best: ReferenceResult? = null
        var i = 0
        while (i < s.length) {
            var matched = false
            for (a in aliases) {
                if (!a.spokenOk || !s.startsWith(a.text, i)) continue
                val r = parseNumbers(s, i + a.text.length, a.book, requireMarker = true) ?: continue
                best = validate(r.first.copy(start = i, end = r.second))
                i = r.second
                matched = true
                break
            }
            if (!matched) i++
        }
        return best
    }

    private fun validate(p: ParsedReference): ReferenceResult {
        val name = Books.all[p.book].name
        val maxCh = bible.chapterCounts[p.book]
        if (p.chapter !in 1..maxCh) return ReferenceResult.OutOfRange(name, p.chapter, p.verseStart, maxCh, null)
        val maxV = bible.maxVerse(p.book, p.chapter)
        if (p.verseStart != null && p.verseStart !in 1..maxV) {
            return ReferenceResult.OutOfRange(name, p.chapter, p.verseStart, maxCh, maxV)
        }
        val end = p.verseEnd?.coerceAtMost(maxV)
        if (end != null && p.verseStart != null && end < p.verseStart) {
            return ReferenceResult.Ok(p.copy(verseEnd = null))
        }
        return ReferenceResult.Ok(p.copy(verseEnd = end))
    }

    /**
     * 從 pos 解析「[第] N [章|篇|:] [[第] M [節]] [-|到|至 [第] K [節]]」。
     * requireMarker：語音模式要求章後面有「章／篇」或冒號，或者是單章書卷的「N節」。
     */
    private fun parseNumbers(s: String, pos0: Int, book: Int, requireMarker: Boolean): Pair<ParsedReference, Int>? {
        var pos = pos0
        val singleChapter = bible.chapterCounts[book] == 1
        if (pos < s.length && s[pos] == '第') pos++
        val n1 = readNumber(s, pos) ?: return null
        pos = n1.second
        var chapter = n1.first
        var verse: Int? = null
        var verseEnd: Int? = null
        var hasMarker = false
        when {
            pos < s.length && (s[pos] == '章' || s[pos] == '篇') -> { pos++; hasMarker = true }
            pos < s.length && s[pos] == ':' -> { pos++; hasMarker = true }
            pos < s.length && (s[pos] == '节') -> {
                // 「猶大書第六節」：單章書卷，數字是節
                if (!singleChapter) return null
                pos++
                verse = chapter; chapter = 1; hasMarker = true
            }
        }
        if (requireMarker && !hasMarker) return null
        if (verse == null && hasMarker) {
            val afterSep = s[pos - 1] == ':'
            var p = pos
            if (p < s.length && s[p] == '第') p++
            val n2 = readNumber(s, p)
            if (n2 != null) {
                val q = n2.second
                val hasJie = q < s.length && s[q] == '节'
                // 「四到七節」：起始節後面直接接範圍，節字在最後
                val rangeThenJie = q < s.length && s[q] in "-到至" && run {
                    var r = q + 1
                    if (r < s.length && s[r] == '第') r++
                    val n3 = readNumber(s, r)
                    n3 != null && n3.second < s.length && s[n3.second] == '节'
                }
                if (afterSep || hasJie || rangeThenJie || !requireMarker) {
                    verse = n2.first
                    pos = if (hasJie) q + 1 else q
                }
            }
        } else if (verse == null && singleChapter && !requireMarker && chapter > 1) {
            // 手動「猶6」：單章書卷的數字視為節
            verse = chapter; chapter = 1
        }
        if (verse != null && pos < s.length && (s[pos] == '-' || s[pos] == '到' || s[pos] == '至')) {
            var p = pos + 1
            if (p < s.length && s[p] == '第') p++
            val n3 = readNumber(s, p)
            if (n3 != null) {
                var q = n3.second
                if (q < s.length && s[q] == '节') q++
                verseEnd = n3.first
                pos = q
            }
        }
        if (chapter <= 0 || (verse != null && verse <= 0)) return null
        return ParsedReference(book, chapter, verse, verseEnd, pos0, pos) to pos
    }

    companion object {
        private const val DIGITS = "零〇一二两三四五六七八九"

        private fun digitValue(c: Char): Int? = when (c) {
            '零', '〇' -> 0
            '一', '壹' -> 1
            '二', '两', '贰' -> 2
            '三', '叁' -> 3
            '四' -> 4
            '五' -> 5
            '六' -> 6
            '七' -> 7
            '八' -> 8
            '九' -> 9
            else -> null
        }

        /** 讀阿拉伯數字或中文數字（十六、二十三、一百一十九、一一九）。回傳 (值, 結束位置)。 */
        fun readNumber(s: String, pos: Int): Pair<Int, Int>? {
            if (pos >= s.length) return null
            if (s[pos].isDigit()) {
                var p = pos
                var v = 0
                while (p < s.length && s[p].isDigit() && p - pos < 4) { v = v * 10 + (s[p] - '0'); p++ }
                return v to p
            }
            var p = pos
            var total = 0
            var current = -1 // 尚未讀到的個位數
            var seq = 0       // 逐位唸法「一一九」
            var seqLen = 0
            var usedUnit = false
            while (p < s.length) {
                val c = s[p]
                val d = digitValue(c)
                when {
                    d != null -> {
                        if (current >= 0 && !usedUnit) { seq = seq * 10 + d; seqLen++ } else { seq = d; seqLen = 1 }
                        current = d
                    }
                    c == '十' -> { total += (if (current < 0) 1 else current) * 10; current = -1; usedUnit = true; seqLen = 0 }
                    c == '百' -> { if (current < 0) return null; total += current * 100; current = -1; usedUnit = true; seqLen = 0 }
                    else -> break
                }
                p++
            }
            if (p == pos) return null
            if (!usedUnit && seqLen >= 2) return seq to p
            if (current > 0) total += current
            if (total == 0 && current != 0) return null
            return total to p
        }
    }
}
