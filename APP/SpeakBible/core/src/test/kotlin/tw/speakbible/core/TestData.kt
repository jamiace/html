package tw.speakbible.core

import java.io.File

object TestData {
    private val dir = File(System.getProperty("speakbible.data") ?: "../data/generated")
    val bible: Bible by lazy { File(dir, "bible.tsv").bufferedReader().use { Bible.parse(it) } }
    val norm: TextNorm by lazy {
        TextNorm.load(File(dir, "t2s.tsv").bufferedReader(), File(dir, "pinyin.tsv").bufferedReader())
    }
    val parser by lazy { ReferenceParser(bible, norm) }
    val search by lazy { SearchEngine(bible, norm) }
    val locator by lazy { ScriptureLocator(bible, norm) }

    fun ref(id: String, c: Int, v: Int) = VerseRef(Books.indexOf(id), c, v)
}
