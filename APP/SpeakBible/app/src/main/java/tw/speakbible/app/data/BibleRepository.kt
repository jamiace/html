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

/** 經文與搜尋索引。啟動時在背景載入（約 0.5 秒），定位索引隨後建立。 */
class BibleRepository(private val context: Context, scope: CoroutineScope) {
    class Loaded(val bible: Bible, val norm: TextNorm, val search: SearchEngine, val parser: ReferenceParser, val s2t: Map<Char, Char>) {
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
            val search = SearchEngine(bible, norm)
            val count = HashMap<Char, Int>()
            for (v in bible.verses) for (c in v.text) count[c] = (count[c] ?: 0) + 1
            val s2t = HashMap<Char, Char>()
            val best = HashMap<Char, Int>()
            for ((t, n) in count) {
                val sc = norm.normChar(t) ?: continue
                if (sc != t && n > (best[sc] ?: 0)) { best[sc] = n; s2t[sc] = t }
            }
            _loaded.value = Loaded(bible, norm, search, search.parser, s2t)
            _locator.value = ScriptureLocator(bible, norm)
        }
    }
}
