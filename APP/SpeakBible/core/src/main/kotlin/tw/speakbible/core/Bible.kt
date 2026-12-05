package tw.speakbible.core

import java.io.BufferedReader

/** 經節位置。verse 為節號（節橋時為起始節）。 */
data class VerseRef(val book: Int, val chapter: Int, val verse: Int) : Comparable<VerseRef> {
    override fun compareTo(other: VerseRef): Int =
        compareValuesBy(this, other, { it.book }, { it.chapter }, { it.verse })
}

data class ChapterRef(val book: Int, val chapter: Int)

/** 一列經文（可能是節橋，例如 3–4 節合併）。text 是唯一用於顯示的原文。 */
class Verse(
    val index: Int,
    val book: Int,
    val chapter: Int,
    val verseStart: Int,
    val verseEnd: Int,
    val paragraphStart: Boolean,
    val headings: List<String>,
    val text: String,
    val notes: List<String>,
) {
    val ref get() = VerseRef(book, chapter, verseStart)
    val label: String get() = if (verseEnd != verseStart) "$verseStart-$verseEnd" else "$verseStart"
    fun contains(v: Int) = v in verseStart..verseEnd
}

/**
 * 全本經文（唯讀，載入後常駐記憶體，約 4 MB 文字）。
 * 資料由 scripts/build_bible.py 從 eBible cmn-cu89t 產生。
 */
class Bible(val verses: List<Verse>) {
    /** chapterStart[book][chapter-1] = 該章第一列的 index；最後多一個哨兵。 */
    private val chapterStarts: Array<IntArray>
    val chapterCounts: IntArray

    init {
        val starts = Array(66) { ArrayList<Int>() }
        var lastBook = -1
        var lastChapter = -1
        verses.forEachIndexed { i, v ->
            require(v.index == i)
            if (v.book != lastBook || v.chapter != lastChapter) {
                require(v.chapter == starts[v.book].size + 1) { "chapter order broken at ${v.book} ${v.chapter}" }
                starts[v.book].add(i)
                lastBook = v.book
                lastChapter = v.chapter
            }
        }
        chapterCounts = IntArray(66) { starts[it].size }
        chapterStarts = Array(66) { b ->
            val next = if (b < 65) starts[b + 1].firstOrNull() ?: verses.size else verses.size
            (starts[b] + next).toIntArray()
        }
        require(chapterCounts.sum() == 1189) { "expected 1189 chapters, got ${chapterCounts.sum()}" }
    }

    fun chapterRange(book: Int, chapter: Int): IntRange {
        val s = chapterStarts[book]
        return s[chapter - 1] until s[chapter]
    }

    fun chapterVerses(book: Int, chapter: Int): List<Verse> = verses.subList(
        chapterRange(book, chapter).first, chapterRange(book, chapter).last + 1,
    )

    fun maxVerse(book: Int, chapter: Int): Int = verses[chapterRange(book, chapter).last].verseEnd

    fun isValidChapter(book: Int, chapter: Int) = book in 0..65 && chapter in 1..chapterCounts[book]

    /** 找到包含該節的那一列；節不存在（例如被移到註腳的節）時回傳最接近的下一列。 */
    fun indexOf(ref: VerseRef): Int? {
        if (!isValidChapter(ref.book, ref.chapter)) return null
        val r = chapterRange(ref.book, ref.chapter)
        for (i in r) if (verses[i].verseEnd >= ref.verse) return i
        return null
    }

    fun nextChapter(c: ChapterRef): ChapterRef? = when {
        c.chapter < chapterCounts[c.book] -> ChapterRef(c.book, c.chapter + 1)
        c.book < 65 -> ChapterRef(c.book + 1, 1)
        else -> null
    }

    fun previousChapter(c: ChapterRef): ChapterRef? = when {
        c.chapter > 1 -> ChapterRef(c.book, c.chapter - 1)
        c.book > 0 -> ChapterRef(c.book - 1, chapterCounts[c.book - 1])
        else -> null
    }

    fun refLabel(ref: VerseRef): String = "${Books.all[ref.book].name} ${ref.chapter}:${ref.verse}"

    companion object {
        fun parse(reader: BufferedReader): Bible {
            val idIndex = Books.all.associate { it.id to it.index }
            val list = ArrayList<Verse>(31100)
            reader.forEachLine { line ->
                if (line.isEmpty() || line.startsWith("#")) return@forEachLine
                val f = line.split('\t')
                require(f.size == 8) { "bad line: $line" }
                list += Verse(
                    index = list.size,
                    book = idIndex.getValue(f[0]),
                    chapter = f[1].toInt(),
                    verseStart = f[2].toInt(),
                    verseEnd = f[3].toInt(),
                    paragraphStart = f[4] == "p",
                    headings = if (f[5].isEmpty()) emptyList() else f[5].split('¶'),
                    text = f[6],
                    notes = if (f[7].isEmpty()) emptyList() else f[7].split('¶'),
                )
            }
            return Bible(list)
        }
    }
}
