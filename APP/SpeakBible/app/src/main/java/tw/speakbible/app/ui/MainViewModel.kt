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
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.speakbible.app.SpeakBibleApp
import tw.speakbible.app.data.LineSpacing
import tw.speakbible.app.data.ReadRange
import tw.speakbible.app.tts.ReadState
import tw.speakbible.app.tts.SystemVoiceNames
import tw.speakbible.app.tts.VoiceInfo
import tw.speakbible.app.voice.VoiceState
import tw.speakbible.core.Books
import tw.speakbible.core.LocateDecision
import tw.speakbible.app.data.ThemeMode
import tw.speakbible.app.data.UserSettings
import tw.speakbible.core.ChapterRef
import tw.speakbible.core.VerseRef

enum class Screen { Reader, Picker, Search, Voices, About, Marks }
enum class Sheet { None, Settings, ReadAloud }

/** 閱讀器要捲到哪裡；token 每次跳轉都不同，畫面據此執行一次捲動。 */
data class ScrollRequest(val verse: Int, val token: Long, val animate: Boolean)

/** 經節標示：語音定位（金黃）。 */
data class LocatedMark(val ref: VerseRef, val endVerse: Int)

/** 語音找到經文後的提示列（8 秒內可撤銷）。readingPaused：朗讀被麥克風暫停中，可「從這節朗讀」。 */
data class FoundBanner(val label: String, val readingPaused: Boolean, val token: Long)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val sb = app as SpeakBibleApp
    val repo = sb.repo
    val store = sb.settings

    val settings: StateFlow<UserSettings?> = store.flow.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var screenStack by mutableStateOf(listOf(Screen.Reader))
        private set
    val screen get() = screenStack.last()
    var sheet by mutableStateOf(Sheet.None)
    /** 從選單再看一次使用教學。 */
    var showTutorial by mutableStateOf(false)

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

    // ── 選取、標記 ──
    /** 已選取的經節（Bible.verses 的位置）。 */
    var selected by mutableStateOf<Set<Int>>(emptySet())
        private set
    /** 正在看註腳的經節。 */
    var noteVerses by mutableStateOf<List<tw.speakbible.core.Verse>?>(null)
    val highlights: StateFlow<Map<VerseRef, Int>> = store.highlights.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun toggleSelect(v: tw.speakbible.core.Verse) { selected = if (v.index in selected) selected - v.index else selected + v.index }
    fun clearSelection() { selected = emptySet() }
    fun selectedVerses(): List<tw.speakbible.core.Verse> {
        val b = repo.loaded.value?.bible ?: return emptyList()
        return selected.sorted().map { b.verses[it] }
    }
    /** color = null：清除標記。 */
    fun highlightSelected(color: Int?) {
        val refs = selectedVerses().map { it.ref }
        viewModelScope.launch { store.setHighlight(refs, color) }
        clearSelection()
    }

    // ── 語音尋經與朗讀 ──
    val voice = sb.voice
    val readAloud = sb.readAloud
    var found by mutableStateOf<FoundBanner?>(null)
        private set
    private var foundJob: Job? = null
    /** 系統的離線中文聲音（進入選聲音畫面時才查詢）。 */
    var systemVoices by mutableStateOf<List<VoiceInfo>>(emptyList())
        private set
    var previewing by mutableStateOf<String?>(null)
        private set
    private var previewJob: Job? = null

    /** 閱讀器目前畫面最上方那一節（用來記住位置）。 */
    var firstVisibleVerse = 1
    /** 畫面上最後一個看得到的節。 */
    var lastVisibleVerse = 1
    private var token = 0L

    init {
        viewModelScope.launch {
            val s = store.current()
            openChapter(ChapterRef(s.position.book, s.position.chapter), s.position.verse, animate = false, remember = false)
        }
        // 語音找到經文：跳過去、標示、顯示可撤銷的提示列
        viewModelScope.launch {
            voice.state.collect { st -> if (st is VoiceState.Found) onFound(st.decision) }
        }
        // 朗讀換章時，畫面跟著翻到那一章
        viewModelScope.launch {
            readAloud.state.collect { st ->
                if (st is ReadState.Active && !st.paused) {
                    val c = chapter
                    if (c == null || c.book != st.ref.book || c.chapter != st.ref.chapter) {
                        toReader()
                        openChapter(ChapterRef(st.ref.book, st.ref.chapter), st.ref.verse, animate = false)
                    } else {
                        viewModelScope.launch { store.setPosition(st.ref) }
                    }
                }
            }
        }
        // 先在背景載入辨識模型，第一次按麥克風比較快
        viewModelScope.launch { delay(1500); voice.warmUp() }
        loadSystemVoices()
    }

    /** 按下「語音尋經」（已有麥克風權限）。朗讀中就先暫停朗讀。 */
    fun startVoice() {
        val rs = readAloud.state.value
        if (rs is ReadState.Active && !rs.paused) readAloud.pause()
        clearFound()
        voice.start {
            val l = repo.loaded.filterNotNull().first()
            repo.locator.filterNotNull().first() to l.parser
        }
    }

    fun stopVoice() = voice.stop()
    fun chooseOption(o: VoiceState.Option) = voice.choose(o)
    /** 沒找到時：帶著聽到的字去文字搜尋（可以再改字）。 */
    fun searchHeard(heard: String) {
        lastSearch = repo.loaded.value?.toTraditional(heard) ?: heard
        voice.clear()
        push(Screen.Search)
    }
    fun dismissVoiceError() = voice.clear()

    private fun onFound(d: LocateDecision.Navigate) {
        val b = repo.loaded.value?.bible ?: return
        val t = d.target
        val end = if (d.endVerse.book == t.book && d.endVerse.chapter == t.chapter) d.endVerse.verse else b.maxVerse(t.book, t.chapter)
        locate(t, if (d.chapterOnly) t.verse else end)
        voice.clear()
        val rs = readAloud.state.value
        val paused = rs is ReadState.Active && rs.paused
        if (paused) readAloud.seekPaused(t)
        val label = if (d.chapterOnly) "${Books.all[t.book].name} ${t.chapter} ${if (Books.all[t.book].id == "PSA") "篇" else "章"}" else b.refLabel(t)
        val f = FoundBanner(label, paused, ++token)
        found = f
        foundJob?.cancel()
        foundJob = viewModelScope.launch {
            delay(8000)
            if (found?.token == f.token) { found = null; undoTarget = null }
        }
    }

    fun clearFound() { foundJob?.cancel(); found = null }

    /** 從語音找到的那一節開始（繼續）朗讀。 */
    fun readFromFound() {
        clearFound()
        val rs = readAloud.state.value
        if (rs is ReadState.Active && rs.paused) readAloud.resume()
    }

    // ── 朗讀 ──
    /** 目前選的聲音；沒選過或已不存在時用第一個可用的手機聲音。 */
    fun voiceFor(s: UserSettings): VoiceInfo =
        systemVoices.firstOrNull { it.id == s.voiceId } ?: systemVoices.firstOrNull()
            ?: VoiceInfo(s.voiceId.ifEmpty { "system:" }, "手機的聲音", "", s.voiceId.removePrefix("system:").ifEmpty { null })

    /**
     * 朗讀起點：
     * 1. 有選取經節 → 最前面的選取；
     * 2. 語音定位的那一節還在畫面上 → 那一節；
     * 3. 否則畫面上第一個看得到開頭的節（捲到畫面上方的就跳過）。
     */
    fun readStart(): VerseRef? {
        val c = chapter ?: return null
        selectedVerses().firstOrNull()?.let { return it.ref }
        val loc = located
        if (loc != null && loc.ref.book == c.book && loc.ref.chapter == c.chapter &&
            loc.ref.verse in firstVisibleVerse..lastVisibleVerse) return loc.ref
        return VerseRef(c.book, c.chapter, firstVisibleVerse)
    }

    /** 按「朗讀」：馬上從 readStart() 開始，範圍、語速沿用上次的設定。 */
    fun readNow(s: UserSettings) {
        val b = repo.loaded.value?.bible ?: return
        val from = readStart() ?: return
        voice.stop()
        clearFound()
        clearSelection()
        sheet = Sheet.None
        readAloud.start(b, from, s.readRange, voiceFor(s), s.ttsSpeed)
    }

    /** 朗讀設定面板的「套用」：朗讀中就從目前這一節依新設定接著讀。 */
    fun startReading(s: UserSettings, range: ReadRange, speed: Float) {
        val b = repo.loaded.value?.bible ?: return
        voice.stop()
        clearFound()
        val rs = readAloud.state.value
        val from = if (rs is ReadState.Active) rs.ref else readStart() ?: return
        viewModelScope.launch { store.setRange(range); store.setSpeed(speed) }
        sheet = Sheet.None
        clearSelection()
        readAloud.start(b, from, range, voiceFor(s), speed)
    }

    fun setVoice(v: VoiceInfo) = viewModelScope.launch { store.setVoice(v.id) }

    fun loadSystemVoices() = viewModelScope.launch {
        val list = readAloud.system.offlineChineseVoices()
        val saved = SystemVoiceNames.decode(store.voiceNames())
        val names = SystemVoiceNames.assign(list.map { it.name }, saved)
        if (names != saved) store.setVoiceNames(SystemVoiceNames.encode(names))
        val confirmed = SystemVoiceNames.genderConfirmed(names)
        systemVoices = list.mapNotNull { v -> names[v.name]?.takeIf { !it.hidden }?.let { SystemVoiceNames.info(v, it, confirmed) } }
    }

    fun preview(v: VoiceInfo) {
        val rs = readAloud.state.value
        if (rs is ReadState.Active && !rs.paused) readAloud.pause()
        previewJob?.cancel()
        if (previewing == v.id) { previewing = null; return }
        previewing = v.id
        previewJob = viewModelScope.launch {
            try { readAloud.preview(v, "上帝愛世人，甚至將他的獨生子賜給他們，叫一切信他的，不致滅亡，反得永生。") }
            catch (_: Throwable) {}
            finally { if (previewing == v.id) previewing = null }
        }
    }

    fun stopPreview() { previewJob?.cancel(); previewing = null }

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
        if (chapter != c) { located = null; selected = emptySet() }
        chapter = c
        scroll = ScrollRequest(verse, ++token, animate)
        firstVisibleVerse = verse
        lastVisibleVerse = verse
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

    /** 閱讀器回報畫面上看得到的節（first：開頭在畫面內的第一節），並存成閱讀位置。 */
    fun onVisibleRange(first: Int, last: Int) {
        lastVisibleVerse = last
        if (first == firstVisibleVerse) return
        firstVisibleVerse = first
        val c = chapter ?: return
        viewModelScope.launch { store.setPosition(VerseRef(c.book, c.chapter, first)) }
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
