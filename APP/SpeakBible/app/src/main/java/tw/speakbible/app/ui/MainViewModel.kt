package tw.speakbible.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.speakbible.app.SpeakBibleApp
import tw.speakbible.app.data.LineSpacing
import tw.speakbible.app.data.ThemeMode
import tw.speakbible.app.data.UserSettings
import tw.speakbible.core.ChapterRef
import tw.speakbible.core.VerseRef

enum class Screen { Reader, Picker, Search, Voices, About }
enum class Sheet { None, Settings, ReadAloud }

/** 閱讀器要捲到哪裡；token 每次跳轉都不同，畫面據此執行一次捲動。 */
data class ScrollRequest(val verse: Int, val token: Long, val animate: Boolean)

/** 經節標示：語音定位（金黃）。 */
data class LocatedMark(val ref: VerseRef, val endVerse: Int)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val sb = app as SpeakBibleApp
    val repo = sb.repo
    val store = sb.settings

    val settings: StateFlow<UserSettings?> = store.flow.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var screenStack by mutableStateOf(listOf(Screen.Reader))
        private set
    val screen get() = screenStack.last()
    var sheet by mutableStateOf(Sheet.None)

    var chapter by mutableStateOf<ChapterRef?>(null)
        private set
    var scroll by mutableStateOf<ScrollRequest?>(null)
        private set
    var located by mutableStateOf<LocatedMark?>(null)
    /** 語音跳轉前的位置，可「撤銷」。 */
    var undoTarget by mutableStateOf<VerseRef?>(null)

    /** 拖動字級時即時生效，停手後才寫入設定。 */
    var liveFontSize by mutableStateOf<Float?>(null)
        private set
    private var fontSaveJob: Job? = null

    var lastSearch = ""

    /** 閱讀器目前畫面最上方那一節（用來記住位置）。 */
    var firstVisibleVerse = 1
    private var token = 0L

    init {
        viewModelScope.launch {
            val s = store.current()
            openChapter(ChapterRef(s.position.book, s.position.chapter), s.position.verse, animate = false, remember = false)
        }
    }

    fun fontSize(s: UserSettings) = liveFontSize ?: s.fontSize

    fun setFontSize(v: Float) {
        val f = (Math.round(v * 2f) / 2f).coerceIn(16f, 32f)
        liveFontSize = f
        fontSaveJob?.cancel()
        fontSaveJob = viewModelScope.launch {
            delay(400)
            store.setFontSize(f)
        }
    }

    fun setTheme(t: ThemeMode) = viewModelScope.launch { store.setTheme(t) }
    fun setSpacing(l: LineSpacing) = viewModelScope.launch { store.setSpacing(l) }
    fun introDone() = viewModelScope.launch { store.setIntroSeen() }

    fun push(s: Screen) { screenStack = screenStack + s }
    fun back(): Boolean {
        if (sheet != Sheet.None) { sheet = Sheet.None; return true }
        if (screenStack.size > 1) { screenStack = screenStack.dropLast(1); return true }
        return false
    }
    private fun toReader() { screenStack = listOf(Screen.Reader) }

    /** 唯一的翻頁入口：手動與語音都經過這裡。 */
    fun openChapter(c: ChapterRef, verse: Int = 1, animate: Boolean = false, remember: Boolean = true) {
        val loaded = repo.loaded.value
        if (loaded != null && !loaded.bible.isValidChapter(c.book, c.chapter)) return
        if (chapter != c) located = null
        chapter = c
        scroll = ScrollRequest(verse, ++token, animate)
        firstVisibleVerse = verse
        viewModelScope.launch {
            store.setPosition(VerseRef(c.book, c.chapter, verse))
            if (remember) store.addRecent(VerseRef(c.book, c.chapter, verse))
        }
    }

    fun goTo(ref: VerseRef, fromUser: Boolean = true) {
        toReader()
        openChapter(ChapterRef(ref.book, ref.chapter), ref.verse, animate = !fromUser)
    }

    fun nextChapter() {
        val b = repo.loaded.value?.bible ?: return
        val c = chapter ?: return
        b.nextChapter(c)?.let { openChapter(it) }
    }

    fun previousChapter() {
        val b = repo.loaded.value?.bible ?: return
        val c = chapter ?: return
        b.previousChapter(c)?.let { openChapter(it) }
    }

    /** 閱讀器回報捲動位置（節號），存成閱讀位置。 */
    fun onVisibleVerse(v: Int) {
        if (v == firstVisibleVerse) return
        firstVisibleVerse = v
        val c = chapter ?: return
        viewModelScope.launch { store.setPosition(VerseRef(c.book, c.chapter, v)) }
    }

    /** 語音定位：先記下原位置以便撤銷，再跳轉並標示。 */
    fun locate(target: VerseRef, endVerse: Int) {
        val c = chapter
        undoTarget = c?.let { VerseRef(it.book, it.chapter, firstVisibleVerse) }
        goTo(target, fromUser = false)
        located = LocatedMark(target, endVerse)
    }

    fun undoLocate() {
        val u = undoTarget ?: return
        undoTarget = null
        located = null
        goTo(u)
    }
}
