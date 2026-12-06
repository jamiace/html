package tw.speakbible.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tw.speakbible.core.Bible
import tw.speakbible.core.ReferenceParser
import tw.speakbible.core.ScriptureLocator
import tw.speakbible.core.SearchEngine
import tw.speakbible.core.TextNorm

/**
 * 經文與索引。啟動時只讀經文和字表就讓閱讀畫面出來；
 * 搜尋索引、簡繁對照與語音定位索引都在背景建立，不讓使用者等。
 */
class BibleRepository(private val context: Context, scope: CoroutineScope) {
    class Loaded(val bible: Bible, val norm: TextNorm, val parser: ReferenceParser) {
        /** 第一次用到才建立（啟動後背景會先建好）。 */
        val search: SearchEngine by lazy { SearchEngine(bible, norm) }
        private val s2t: Map<Char, Char> by lazy {
            val count = HashMap<Char, Int>()
            for (v in bible.verses) for (c in v.text) count[c] = (count[c] ?: 0) + 1
            val out = HashMap<Char, Char>()
            val best = HashMap<Char, Int>()
            for ((t, n) in count) {
                val sc = norm.normChar(t) ?: continue
                if (sc != t && n > (best[sc] ?: 0)) { best[sc] = n; out[sc] = t }
            }
            out
        }
        /** 辨識結果是簡體：每個簡體字換成經文裡最常用的對應繁體字，顯示給使用者看。 */
        fun toTraditional(s: String): String = buildString(s.length) { for (c in s) append(s2t[c] ?: c) }
    }

    private val _loaded = MutableStateFlow<Loaded?>(null)
    val loaded: StateFlow<Loaded?> = _loaded

    private val _locator = MutableStateFlow<ScriptureLocator?>(null)
    val locator: StateFlow<ScriptureLocator?> = _locator

    init {
        scope.launch(Dispatchers.Default) {
            val am = context.assets
            val bible = am.open("bible/bible.tsv").bufferedReader(Charsets.UTF_8).use { Bible.parse(it) }
            val norm = TextNorm.load(
                am.open("bible/t2s.tsv").bufferedReader(Charsets.UTF_8),
                am.open("bible/pinyin.tsv").bufferedReader(Charsets.UTF_8),
            )
            val l = Loaded(bible, norm, ReferenceParser(bible, norm))
            _loaded.value = l
            // 以下在背景做，閱讀畫面已經可以用了
            launch { _locator.value = ScriptureLocator(bible, norm) }
            launch { l.search; l.toTraditional("") }
        }
    }
}
