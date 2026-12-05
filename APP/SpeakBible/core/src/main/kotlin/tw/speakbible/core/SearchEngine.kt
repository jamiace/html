package tw.speakbible.core

enum class SearchScope { ALL, OLD, NEW }

/** 一筆全文搜尋結果；hits 是命中範圍（以原文 text 的字元位置計，含頭不含尾）。 */
data class SearchHit(val verse: Verse, val hits: List<IntRange>)

data class SearchResult(
    val query: String,
    val reference: ReferenceResult?,
    val hits: List<SearchHit>,
    val total: Int,
)

/**
 * 全文搜尋：繁簡都能找到（索引與查詢都轉成同一份正規化字串），
 * 空白分隔的多個詞須同時出現在同一節。結果依正典順序。
 */
class SearchEngine(private val bible: Bible, private val norm: TextNorm) {
    private val normTexts: Array<TextNorm.Normalized> = Array(bible.verses.size) { norm.normalize(bible.verses[it].text) }
    val parser = ReferenceParser(bible, norm)

    fun normalizedText(index: Int) = normTexts[index]

    fun search(query: String, scope: SearchScope = SearchScope.ALL, limit: Int = 300): SearchResult {
        val q = query.trim()
        val ref = parser.parseTyped(q)
        val terms = q.split(' ', '　').map { norm.norm(it) }.filter { it.isNotEmpty() }
        if (terms.isEmpty()) return SearchResult(q, ref, emptyList(), 0)
        val out = ArrayList<SearchHit>()
        var total = 0
        val range = when (scope) {
            SearchScope.ALL -> bible.verses.indices
            SearchScope.OLD -> 0 until bible.chapterRange(39, 1).first
            SearchScope.NEW -> bible.chapterRange(39, 1).first until bible.verses.size
        }
        for (i in range) {
            val nt = normTexts[i]
            var ok = true
            val ranges = ArrayList<IntRange>(terms.size)
            for (t in terms) {
                var from = 0
                var found = false
                while (true) {
                    val p = nt.text.indexOf(t, from)
                    if (p < 0) break
                    found = true
                    val s = nt.offsets[p]
                    val e = nt.offsets[p + t.length - 1]
                    ranges += s..e
                    from = p + 1
                }
                if (!found) { ok = false; break }
            }
            if (!ok) continue
            total++
            if (out.size < limit) out += SearchHit(bible.verses[i], ranges.sortedBy { it.first })
        }
        return SearchResult(q, ref, out, total)
    }
}
