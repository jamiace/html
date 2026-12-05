package tw.speakbible.core

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** 一個候選經文位置與證據。分數不是機率。 */
data class MatchCandidate(
    val start: VerseRef,
    val end: VerseRef,
    val startIndex: Int,
    val endIndex: Int,
    val rawScore: Double,
    val alignment: Double,
    val coverage: Double,
    val exactCharRatio: Double,
    val gramEvidence: Double,
    val queryLength: Int,
    val indexTruncated: Boolean,
)

sealed interface LocateDecision {
    data object Wait : LocateDecision
    data class Ambiguous(val candidates: List<MatchCandidate>) : LocateDecision
    data class Navigate(
        val target: VerseRef,
        val endVerse: VerseRef,
        val evidence: MatchCandidate?,
        val explicit: Boolean,
        val chapterOnly: Boolean = false,
    ) : LocateDecision
}

/** 守門參數（初始值，需真人測試調整）。 */
data class GateParams(
    val minChars: Int = 10,
    val minRaw: Double = 0.83,
    val minCoverage: Double = 0.85,
    val minExact: Double = 0.60,
    val crossChapterMargin: Double = 0.12,
    val sameChapterMargin: Double = 0.08,
    // 寬鬆路徑：辨識錯字多、分數中等，但比其他所有位置都明顯好很多時也可以跳
    val looseMinChars: Int = 13,
    val looseMinRaw: Double = 0.62,
    val looseMinExact: Double = 0.45,
    val looseMargin: Double = 0.22,
    val candidateLimit: Int = 80,
)

/**
 * 經文定位引擎：把一段（可能有錯字、從節中間開始、跨節的）朗讀文字對到經文位置。
 * 1. 文字二元組＋拼音二元組倒排索引取候選對角線；
 * 2. 在候選窗口內做半全域加權編輯距離（同音字成本較低）；
 * 3. 依分數、差距與覆蓋率守門，不確定就等待。
 */
class ScriptureLocator(private val bible: Bible, private val norm: TextNorm, private val params: GateParams = GateParams()) {
    private val text: CharArray
    private val posVerse: IntArray
    private val bookStart = IntArray(66)
    private val bookEnd = IntArray(66)
    private val charIndex: LongArray
    private val pyIndex: LongArray
    private val pyIds: IntArray
    private val syllableIds = HashMap<String, Int>()
    private val readingCache = HashMap<Char, IntArray>()
    private val fuzzyCache = HashMap<Char, IntArray>()

    init {
        val sb = StringBuilder(1_100_000)
        val pv = ArrayList<Int>(1_100_000)
        var lastBook = -1
        for (v in bible.verses) {
            if (v.book != lastBook) {
                if (lastBook >= 0) bookEnd[lastBook] = sb.length
                sb.append('\u0001'); pv += v.index  // 書卷分隔，不會被比對到
                bookStart[v.book] = sb.length
                lastBook = v.book
            }
            val n = norm.norm(v.text)
            sb.append(n)
            repeat(n.length) { pv += v.index }
        }
        bookEnd[lastBook] = sb.length
        text = sb.toString().toCharArray()
        posVerse = pv.toIntArray()
        pyIds = IntArray(text.size) { primarySyllable(text[it]) }
        charIndex = buildIndex { i -> charKey(text[i], text[i + 1]) }
        pyIndex = buildIndex { i -> pyKey(pyIds[i], pyIds[i + 1]) }
    }

    val textLength get() = text.size

    private fun syllableId(s: String): Int = syllableIds.getOrPut(s) { syllableIds.size + 1 }

    private fun primarySyllable(c: Char): Int {
        val r = norm.readings(c)
        return if (r.isEmpty()) 0 else syllableId(r[0])
    }

    private fun readingIds(c: Char): IntArray = readingCache.getOrPut(c) {
        norm.readings(c).map { syllableId(it) }.toIntArray()
    }

    private fun fuzzyIds(c: Char): IntArray = fuzzyCache.getOrPut(c) {
        norm.readings(c).map { syllableId("~" + fuzzy(it)) }.toIntArray()
    }

    private fun charKey(a: Char, b: Char): Long = (a.code.toLong() shl 16) or b.code.toLong()
    private fun pyKey(a: Int, b: Int): Long = if (a == 0 || b == 0) -1L else (a.toLong() shl 20) or b.toLong()

    /** 以排序過的 (key<<24 | 位置) 陣列當作倒排索引，記憶體小、建置快。 */
    private inline fun buildIndex(key: (Int) -> Long): LongArray {
        val tmp = LongArray(text.size)
        var n = 0
        for (i in 0 until text.size - 1) {
            if (text[i] == '\u0001' || text[i + 1] == '\u0001') continue
            val k = key(i)
            if (k < 0) continue
            tmp[n++] = (k shl 21) or i.toLong()
        }
        val arr = tmp.copyOf(n)
        arr.sort()
        return arr
    }

    private fun postings(index: LongArray, key: Long): IntRange {
        val lo = lowerBound(index, key shl 21)
        val hi = lowerBound(index, (key + 1) shl 21)
        return lo until hi
    }

    private fun lowerBound(a: LongArray, v: Long): Int {
        var lo = 0
        var hi = a.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (a[mid] < v) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun idf(df: Int): Double {
        val n = text.size.toDouble()
        return ln(1 + (n - df + 0.5) / (df + 0.5))
    }

    /** 回傳排序後的候選（每個起始節一筆）。query 為原始文字（會正規化）。 */
    fun locate(rawQuery: String, contextChapter: ChapterRef? = null): List<MatchCandidate> {
        val q = norm.norm(rawQuery).toCharArray()
        val m = q.size
        if (m < 4) return emptyList()
        val qpy = IntArray(m) { primarySyllable(q[it]) }

        // 階段 A：對角線投票
        val votes = HashMap<Int, Double>()
        var truncated = false
        var totalIdf = 0.0
        val gramIdf = DoubleArray(m - 1)
        for (i in 0 until m - 1) {
            val r = postings(charIndex, charKey(q[i], q[i + 1]))
            val w = idf(r.count().coerceAtLeast(1))
            gramIdf[i] = w
            totalIdf += w
            if (r.count() > 6000) { truncated = true } else {
                for (k in r) {
                    val p = (charIndex[k] and 0x1FFFFF).toInt()
                    val d = p - i
                    votes[d] = (votes[d] ?: 0.0) + w
                }
            }
            val pk = pyKey(qpy[i], qpy[i + 1])
            if (pk >= 0) {
                val pr = postings(pyIndex, pk)
                if (pr.count() > 8000) { truncated = true } else {
                    val pw = idf(pr.count().coerceAtLeast(1)) * 0.6
                    for (k in pr) {
                        val p = (pyIndex[k] and 0x1FFFFF).toInt()
                        val d = p - i
                        votes[d] = (votes[d] ?: 0.0) + pw
                    }
                }
            }
        }
        if (votes.isEmpty()) return emptyList()
        // 相鄰對角線（插入／刪除造成的偏移）合併計分
        val smoothed = HashMap<Int, Double>(votes.size)
        for ((d, v) in votes) for (o in -2..2) smoothed[d + o] = (smoothed[d + o] ?: 0.0) + v * (if (o == 0) 1.0 else 0.5)
        val ordered = smoothed.entries.sortedByDescending { it.value }
        val chosen = ArrayList<Int>()
        for (e in ordered) {
            if (chosen.size >= params.candidateLimit) break
            if (chosen.any { kotlin.math.abs(it - e.key) <= 4 }) continue
            chosen += e.key
        }

        // 階段 B：局部對齊
        val byVerse = HashMap<Int, MatchCandidate>()
        for (d in chosen) {
            val anchor = d.coerceIn(0, text.size - 1)
            val book = bible.verses[posVerse[anchor]].book
            val ws = max(bookStart[book], d - 8)
            val we = min(bookEnd[book], d + m + 8)
            if (we - ws < 2) continue
            val c = align(q, ws, we, gramIdf, totalIdf, truncated) ?: continue
            val prev = byVerse[c.startIndex]
            if (prev == null || c.rawScore > prev.rawScore) byVerse[c.startIndex] = c
        }
        return byVerse.values.sortedByDescending { it.rawScore }
    }

    private fun subCost(a: Char, b: Char): Double {
        if (a == b) return 0.0
        val ra = readingIds(a)
        val rb = readingIds(b)
        if (ra.isEmpty() || rb.isEmpty()) return 1.0
        for (x in ra) for (y in rb) if (x == y) return 0.35
        val fa = fuzzyIds(a)
        val fb = fuzzyIds(b)
        for (x in fa) for (y in fb) if (x == y) return 0.65
        return 1.0
    }

    private fun align(q: CharArray, ws: Int, we: Int, gramIdf: DoubleArray, totalIdf: Double, truncated: Boolean): MatchCandidate? {
        val m = q.size
        val n = we - ws
        val w = CharArray(n) { text[ws + it] }
        val inf = 1e9
        val dp = Array(m + 1) { DoubleArray(n + 1) }
        val op = Array(m + 1) { ByteArray(n + 1) } // 0 起點 1 對角 2 query 刪除 3 窗口插入 4 神→上帝 5 上帝→神
        for (i in 1..m) { dp[i][0] = i.toDouble(); op[i][0] = 2 }
        for (i in 1..m) {
            for (j in 1..n) {
                var best = dp[i - 1][j - 1] + subCost(q[i - 1], w[j - 1]); var o: Byte = 1
                val del = dp[i - 1][j] + 1.0; if (del < best) { best = del; o = 2 }
                val ins = dp[i][j - 1] + 1.0; if (ins < best) { best = ins; o = 3 }
                if (q[i - 1] == '神' && j >= 2 && w[j - 2] == '上' && w[j - 1] == '帝') {
                    val v = dp[i - 1][j - 2] + 0.4; if (v < best) { best = v; o = 4 }
                }
                if (i >= 2 && q[i - 2] == '上' && q[i - 1] == '帝' && w[j - 1] == '神') {
                    val v = dp[i - 2][j - 1] + 0.4; if (v < best) { best = v; o = 5 }
                }
                dp[i][j] = best; op[i][j] = o
            }
        }
        var endJ = 1
        var cost = inf
        for (j in 1..n) if (dp[m][j] < cost) { cost = dp[m][j]; endJ = j }
        // traceback
        var i = m
        var j = endJ
        var exact = 0
        var deleted = 0
        var startJ = endJ
        while (i > 0 && j >= 0) {
            when (op[i][j].toInt()) {
                1 -> { if (q[i - 1] == w[j - 1]) exact++; startJ = j - 1; i--; j-- }
                2 -> { deleted++; i-- }
                3 -> { j--; }
                4 -> { exact++; startJ = j - 2; i--; j -= 2 }
                5 -> { exact += 2; startJ = j - 1; i -= 2; j-- }
                else -> break
            }
        }
        val alignment = (1.0 - cost / m).coerceIn(0.0, 1.0)
        val exactRatio = exact.toDouble() / m
        val coverage = (m - deleted).toDouble() / m
        // 命中的二元組權重比例
        val seg = String(w, startJ, max(1, endJ - startJ))
        var hit = 0.0
        for (k in 0 until m - 1) {
            if (seg.contains(String(charArrayOf(q[k], q[k + 1])))) hit += gramIdf[k]
        }
        val gram = if (totalIdf > 0) hit / totalIdf else 0.0
        val raw = 0.60 * alignment + 0.20 * exactRatio + 0.10 * coverage + 0.10 * gram
        var sIdx = posVerse[ws + startJ.coerceIn(0, n - 1)]
        // 開頭只沾到前一節最後一兩個字（多半是誤聽的字剛好對上），起點算下一節
        run {
            var b = startJ.coerceIn(0, n - 1)
            while (b < endJ - 1 && posVerse[ws + b] == sIdx) b++
            if (posVerse[ws + b] != sIdx && b - startJ <= 2) sIdx = posVerse[ws + b]
        }
        val eIdx = posVerse[ws + (endJ - 1).coerceIn(0, n - 1)]
        return MatchCandidate(
            start = bible.verses[sIdx].ref, end = bible.verses[eIdx].ref,
            startIndex = sIdx, endIndex = eIdx,
            rawScore = raw, alignment = alignment, coverage = coverage, exactCharRatio = exactRatio,
            gramEvidence = gram, queryLength = m, indexTruncated = truncated,
        )
    }

    /** 對一組候選做守門判斷（一次尋經）。 */
    fun decide(cands: List<MatchCandidate>, queryLength: Int): LocateDecision {
        if (queryLength < params.minChars || cands.isEmpty()) return LocateDecision.Wait
        val top = cands[0]
        if (top.rawScore < params.minRaw || top.coverage < params.minCoverage || top.exactCharRatio < params.minExact) {
            if (looseAccept(cands, queryLength)) return LocateDecision.Navigate(top.start, top.end, top, explicit = false)
            return if (top.rawScore >= params.minRaw - 0.1) LocateDecision.Ambiguous(cands.take(3)) else LocateDecision.Wait
        }
        val topV = bible.verses[top.startIndex]
        val otherChapter = cands.drop(1).firstOrNull { val v = bible.verses[it.startIndex]; v.book != topV.book || v.chapter != topV.chapter }
        val sameChapter = cands.drop(1).firstOrNull { val v = bible.verses[it.startIndex]; v.book == topV.book && v.chapter == topV.chapter }
        if (otherChapter != null && top.rawScore - otherChapter.rawScore < params.crossChapterMargin) {
            return LocateDecision.Ambiguous(cands.take(3))
        }
        if (sameChapter != null && top.rawScore - sameChapter.rawScore < params.sameChapterMargin) {
            // 章確定但節不確定：不標假節
            return LocateDecision.Ambiguous(cands.take(3))
        }
        return LocateDecision.Navigate(top.start, top.end, top, explicit = false)
    }

    private fun looseAccept(cands: List<MatchCandidate>, queryLength: Int): Boolean {
        val top = cands[0]
        if (queryLength < params.looseMinChars || top.rawScore < params.looseMinRaw ||
            top.coverage < params.minCoverage || top.exactCharRatio < params.looseMinExact) return false
        // 相鄰節也要分得出來，不然寧可不跳
        val neighbour = cands.drop(1).firstOrNull { it.startIndex != top.startIndex }
        if (neighbour != null && top.rawScore - neighbour.rawScore < params.sameChapterMargin) return false
        // 與「不相鄰」的最佳候選比，差距要夠大
        val rival = cands.drop(1).firstOrNull {
            it.startIndex > top.endIndex + 1 || it.endIndex < top.startIndex - 1
        } ?: return top.rawScore >= params.minRaw - 0.1
        return top.rawScore - rival.rawScore >= params.looseMargin
    }

    /**
     * 依最新的語音文字判斷：先看是否明確報出章節，再試幾個不同長度的最近片段。
     */
    fun evaluate(asrText: String, parser: ReferenceParser): LocateDecision {
        when (val r = parser.findSpoken(asrText)) {
            is ReferenceResult.Ok -> return LocateDecision.Navigate(
                r.ref.target, VerseRef(r.ref.book, r.ref.chapter, r.ref.verseEnd ?: r.ref.target.verse), null,
                explicit = true, chapterOnly = r.ref.verseStart == null,
            )
            else -> {}
        }
        val n = norm.norm(asrText)
        if (n.length < params.minChars) return LocateDecision.Wait
        var fallback: LocateDecision = LocateDecision.Wait
        for (len in intArrayOf(14, 22, 32, 48)) {
            val part = if (n.length > len) n.substring(n.length - len) else n
            val d = decide(locate(part), part.length)
            if (d is LocateDecision.Navigate) return d
            if (d is LocateDecision.Ambiguous && fallback is LocateDecision.Wait) fallback = d
            if (n.length <= len) break
        }
        return fallback
    }

    companion object {
        /** 近音：zh/z、ch/c、sh/s、n/l、後鼻音／前鼻音。 */
        fun fuzzy(py: String): String {
            var s = py
            s = when {
                s.startsWith("zh") -> "z" + s.substring(2)
                s.startsWith("ch") -> "c" + s.substring(2)
                s.startsWith("sh") -> "s" + s.substring(2)
                s.startsWith("n") -> "l" + s.substring(1)
                else -> s
            }
            if (s.endsWith("ng") && (s.endsWith("ing") || s.endsWith("eng") || s.endsWith("ang"))) s = s.dropLast(1)
            return s
        }
    }
}
