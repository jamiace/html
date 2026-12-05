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
    class Loaded(val bible: Bible, val norm: TextNorm, val search: SearchEngine, val parser: ReferenceParser)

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
            _loaded.value = Loaded(bible, norm, search, search.parser)
            _locator.value = ScriptureLocator(bible, norm)
        }
    }
}
