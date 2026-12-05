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

    /**
     * 語音文字中尋找出處（例如「請翻到約翰福音第三章第十六節」）。回傳最後一個合法出處。
     * 先找寫法完全正確的；找不到時再容許辨識的同音、近音錯字（「約翰府第三張」「比賽亞書」）。
     */
    fun findSpoken(text: String): ReferenceResult? {
        val s = clean(text)
        return findExact(s) ?: findFuzzy(s)
    }

    private fun findExact(s: String): ReferenceResult? {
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

    // ── 容錯（近音）比對 ──

    private class SpokenName(val book: Int, val syl: List<List<String>>, val single: Boolean)

    private val spokenNames: List<SpokenName> by lazy {
        val out = ArrayList<SpokenName>()
        for (b in Books.all) {
            val names = (listOf(b.name) + b.spokenAliases).map { clean(it) }.filter { it.length >= 2 }.distinct()
            for (n in names) out += SpokenName(b.index, n.map { norm.readings(it) }, false)
        }
        // 「詩」單字只在後面是「篇」時才算（例如辨識成「師第二十三篇」）
        out += SpokenName(Books.indexOf("PSA"), listOf(norm.readings('诗')), true)
        out
    }

    private fun hasReading(c: Char, vararg py: String): Boolean = norm.readings(c).any { it in py }

    private fun readingFinal(c: Char, fin: String): Boolean = norm.readings(c).any { final(it) == fin }

    /**
     * 把「數字旁邊」的近音字換成標準字：數字後的 zhang→章、pian→篇、jie→節；數字前的 di/de→第。
     * 只換緊貼數字的字，一般經文不受影響。
     */
    private fun canonicalizeMarkers(s: String): String {
        val a = s.toCharArray()
        var i = 0
        while (i < a.size) {
            val n = readNumber(String(a), i)
            if (n == null || (i > 0 && readNumber(String(a), i - 1)?.second == n.second)) { i++; continue }
            val q = n.second
            if (i > 0 && a[i - 1] != '第' && hasReading(a[i - 1], "di", "de")) a[i - 1] = '第'
            // 「兩張桌子」「一片雲」不是章節：zhang／pian 只有在前面是「第」、或後面接著「N節」時才算
            // 強形式：「N X [第] M 節」，X 幾乎一定是章／篇，連韻母相同的誤聽（篇→天、章→當）也接受
            val strong = run {
                var r = q + 1
                if (r < a.size && (a[r] == '第' || hasReading(a[r], "di"))) r++
                val v = readNumber(String(a), r)
                v != null && v.second < a.size && (a[v.second] == '节' || hasReading(a[v.second], "jie"))
            }
            val chapterLike = (i > 0 && a[i - 1] == '第') || strong
            if (q < a.size) when {
                a[q] == '章' || a[q] == '篇' || a[q] == '节' -> {}
                chapterLike && hasReading(a[q], "zhang") -> a[q] = '章'
                chapterLike && hasReading(a[q], "pian") -> a[q] = '篇'
                hasReading(a[q], "jie") -> a[q] = '节'
                strong && a[q] !in "第节" && readingFinal(a[q], "ian") -> a[q] = '篇'
                strong && a[q] !in "第节" && readingFinal(a[q], "ang") -> a[q] = '章'
            }
            i = q
        }
        return String(a)
    }

    private fun sylCost(x: List<String>, y: List<String>): Double {
        if (x.isEmpty() || y.isEmpty()) return 1.0
        if (x.any { it in y }) return 0.0
        val fx = x.map { ScriptureLocator.fuzzy(it) }
        val fy = y.map { ScriptureLocator.fuzzy(it) }
        if (fx.any { it in fy }) return 0.3
        if (x.any { a -> y.any { b -> final(a) == final(b) && final(a).length >= 1 } }) return 0.6
        return 1.0
    }

    private fun final(py: String): String {
        for (ini in INITIALS) if (py.startsWith(ini) && py.length > ini.length) return py.substring(ini.length)
        return py
    }

    /** 書名音節與 s[from, to) 的編輯距離。 */
    private fun nameDistance(n: SpokenName, s: String, from: Int, to: Int): Double {
        val m = n.syl.size
        val k = to - from
        val d = Array(m + 1) { DoubleArray(k + 1) }
        for (i in 0..m) d[i][0] = i.toDouble()
        for (j in 0..k) d[0][j] = j.toDouble()
        for (i in 1..m) for (j in 1..k) {
            val c = sylCost(n.syl[i - 1], norm.readings(s[from + j - 1]))
            d[i][j] = minOf(d[i - 1][j - 1] + c, d[i - 1][j] + 1.0, d[i][j - 1] + 1.0)
        }
        return d[m][k]
    }

    private fun findFuzzy(raw: String): ReferenceResult? {
        val s = canonicalizeMarkers(raw)
        var best: ReferenceResult? = null
        var i = 1
        while (i < s.length) {
            // 錨點：「第」或數字開頭、後面能解析出「N章／篇／:」或單章書卷的「N節」
            val isAnchor = (s[i] == '第' && readNumber(s, i + 1) != null) ||
                (readNumber(s, i) != null && s[i - 1] != '第' && readNumber(s, i - 1) == null)
            if (!isAnchor) { i++; continue }
            var found: Pair<ReferenceResult, Int>? = null
            var bestCost = Double.MAX_VALUE
            for (n in spokenNames) {
                val m = n.syl.size
                val limit = when {
                    n.single -> 0.0
                    m == 2 -> 0.6
                    m == 3 -> 1.0
                    else -> 1.3
                }
                for (len in maxOf(1, m - 1)..(m + 1)) {
                    val from = i - len
                    if (from < 0) continue
                    val cost = nameDistance(n, s, from, i)
                    if (cost > limit || cost >= bestCost) continue
                    val r = parseNumbers(s, i, n.book, requireMarker = true) ?: continue
                    // 口說不會有冒號：一定要有「章／篇／節」
                    if (s.substring(i, r.second).none { it == '章' || it == '篇' || it == '节' }) continue
                    if (n.single && s.getOrNull(r.second - 1) != '篇' && !s.substring(i, r.second).contains('篇')) continue
                    val v = validate(r.first.copy(start = from, end = r.second))
                    if (v !is ReferenceResult.Ok) continue
                    bestCost = cost
                    found = v to r.second
                }
            }
            if (found != null) { best = found.first; i = found.second } else i++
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
        private val INITIALS = listOf("zh", "ch", "sh", "b", "p", "m", "f", "d", "t", "n", "l", "g", "k", "h", "j", "q", "x", "r", "z", "c", "s", "y", "w")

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
