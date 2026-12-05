package tw.speakbible.app.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tw.speakbible.app.data.ReadRange
import tw.speakbible.core.Bible
import tw.speakbible.core.Books
import tw.speakbible.core.VerseRef

sealed interface ReadState {
    data object Idle : ReadState
    /** index：目前這一節在 Bible.verses 的位置。 */
    data class Active(
        val index: Int,
        val ref: VerseRef,
        val paused: Boolean,
        val preparing: Boolean,
        val range: ReadRange,
        val startIndex: Int,
        val endIndex: Int,
    ) : ReadState {
        val progress get() = if (endIndex > startIndex) (index - startIndex).toFloat() / (endIndex - startIndex) else 0f
    }
    data class Finished(val message: String) : ReadState
    data class Failed(val message: String) : ReadState
}

/**
 * 朗讀控制：依範圍逐節朗讀，讀完一章自動接下一章；目前那一節回報給畫面高亮並捲動。
 * 使用手機已下載的離線中文聲音，先排好後面幾節，節與節之間不用等。
 */
class ReadAloudController(private val context: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<ReadState>(ReadState.Idle)
    val state: StateFlow<ReadState> = _state

    val system = SystemTtsEngine(context)
    private var job: Job? = null
    /** 每次重新開始朗讀就加一；舊的朗讀工作不能再改狀態。 */
    @Volatile private var gen = 0
    private fun setState(g: Int, st: ReadState) { if (g == gen) _state.value = st }
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focus: AudioFocusRequest? = null

    private var bible: Bible? = null
    private var voice: VoiceInfo = VoiceInfo("system:", "手機的聲音", "", null)
    private var speed = 1f
    private var range = ReadRange.CHAPTER
    private var startIndex = 0
    private var endIndex = 0

    /** 先載入內建聲音模型（不播放）。 */
    fun warmUp() { scope.launch { runCatching { system.ensure() } } }

    fun configure(voice: VoiceInfo, speed: Float) { this.voice = voice; this.speed = speed }

    fun start(bible: Bible, from: VerseRef, range: ReadRange, voice: VoiceInfo, speed: Float) {
        this.bible = bible
        this.voice = voice
        this.speed = speed
        this.range = range
        val s = bible.indexOf(from) ?: return
        setRange(bible, from, s)
        playFrom(s)
    }

    private fun setRange(bible: Bible, from: VerseRef, s: Int) {
        startIndex = s
        endIndex = when (range) {
            ReadRange.CHAPTER -> bible.chapterRange(from.book, from.chapter).last
            ReadRange.BOOK -> bible.chapterRange(from.book, bible.chapterCounts[from.book]).last
            ReadRange.CONTINUOUS -> bible.verses.size - 1
        }
    }

    /** 暫停中用語音找到別處：把「繼續」的起點移到那一節（範圍依原設定重新計算）。 */
    fun seekPaused(ref: VerseRef) {
        val st = _state.value as? ReadState.Active ?: return
        if (!st.paused) return
        val b = bible ?: return
        val i = b.indexOf(ref) ?: return
        setRange(b, ref, i)
        _state.value = active(b, i, paused = true, preparing = false)
    }

    private fun playFrom(index: Int) {
        val b = bible ?: return
        val old = job
        val g = ++gen
        job = scope.launch {
            old?.cancelAndJoin()
            requestFocus()
            ReadAloudService.start(context)
            setState(g, active(b, index, paused = false, preparing = true))
            val ok = runSystem(b, index, g)
            if (ok && g == gen) {
                _state.value = ReadState.Finished(finishedMessage(b))
                stopService()
                abandonFocus()
            }
        }
    }

    private fun active(b: Bible, i: Int, paused: Boolean, preparing: Boolean) =
        ReadState.Active(i, b.verses[i].ref, paused, preparing, range, startIndex, endIndex)

    /** 要唸的文字：跨章時先報章名。 */
    private fun textFor(b: Bible, i: Int): String {
        val v = b.verses[i]
        val prev = b.verses.getOrNull(i - 1)
        val head = if (i == startIndex && v.verseStart != 1) "" else if (prev == null || prev.chapter != v.chapter || prev.book != v.book || i == startIndex) {
            val book = Books.all[v.book]
            "${book.name}，第${v.chapter}${if (book.id == "PSA") "篇" else "章"}。"
        } else ""
        // 引號、括號不影響朗讀；去掉以免被當成停頓或怪音
        val body = v.text.replace(Regex("[「」『』〔〕]"), "")
        return head + body
    }

    /**
     * 用手機的聲音朗讀：目前這節之後先排 2 節進系統佇列，節與節之間不用等。
     * 系統回報「開始唸第 i 節」時更新畫面高亮。
     */
    private suspend fun runSystem(b: Bible, from: Int, gen: Int): Boolean {
        val t = system.prepare(voice.systemVoiceName, speed) ?: run {
            setState(gen, ReadState.Failed("這支手機沒有可用的中文朗讀聲音，請到手機設定下載"))
            return false
        }
        val events = Channel<TtsEvent>(Channel.UNLIMITED)
        system.events = events
        val tag = "g$gen-"
        var next = from
        fun push(flush: Boolean): Boolean {
            if (next > endIndex) return true
            val ok = system.enqueue(t, textFor(b, next), tag + next, flush)
            next++
            return ok
        }
        try {
            if (!push(flush = true)) { setState(gen, ReadState.Failed("手機的聲音無法朗讀")); return false }
            push(false); push(false)
            while (true) {
                val e = events.receive()
                val id = when (e) { is TtsEvent.Start -> e.id; is TtsEvent.Done -> e.id; is TtsEvent.Error -> e.id }
                if (!id.startsWith(tag)) continue
                val i = id.removePrefix(tag).toInt()
                when (e) {
                    is TtsEvent.Start -> { setState(gen, active(b, i, paused = false, preparing = false)); push(false) }
                    is TtsEvent.Done -> if (i >= endIndex) return true
                    is TtsEvent.Error -> { setState(gen, ReadState.Failed("手機的聲音無法朗讀")); return false }
                }
            }
        } finally {
            if (system.events === events) system.events = null
        }
    }

    private fun finishedMessage(b: Bible): String {
        val v = b.verses[endIndex]
        val book = Books.all[v.book].name
        return when (range) {
            ReadRange.CHAPTER -> "已讀完$book ${v.chapter} ${if (Books.all[v.book].id == "PSA") "篇" else "章"}"
            ReadRange.BOOK -> "已讀完$book"
            ReadRange.CONTINUOUS -> "已讀到聖經最後"
        }
    }

    fun pause() {
        val s = _state.value as? ReadState.Active ?: return
        gen++
        job?.cancel()
        system.stop()
        _state.value = s.copy(paused = true, preparing = false)
    }

    fun resume() {
        val s = _state.value as? ReadState.Active ?: return
        if (s.paused) playFrom(s.index)
    }

    fun skip(delta: Int) {
        val s = _state.value as? ReadState.Active ?: return
        val i = (s.index + delta).coerceIn(startIndex, endIndex)
        if (s.paused) _state.value = s.copy(index = i, ref = bible!!.verses[i].ref) else playFrom(i)
    }

    /** 從某一節繼續（例如語音尋經找到的位置），範圍沿用原本的設定。 */
    fun restartFrom(ref: VerseRef) {
        val b = bible ?: return
        start(b, ref, range, voice, speed)
    }

    fun stop() {
        gen++
        job?.cancel()
        system.stop()
        _state.value = ReadState.Idle
        stopService()
        abandonFocus()
    }

    fun dismissMessage() {
        if (_state.value is ReadState.Finished || _state.value is ReadState.Failed) _state.value = ReadState.Idle
    }

    /** 試聽：唸一小段，唸完或被停止才返回。 */
    suspend fun preview(v: VoiceInfo, text: String): Boolean {
        val t = system.prepare(v.systemVoiceName, 1f) ?: return false
        val events = Channel<TtsEvent>(Channel.UNLIMITED)
        system.events = events
        return try {
            if (!system.enqueue(t, text, "preview", flush = true)) return false
            while (true) {
                when (val e = events.receive()) {
                    is TtsEvent.Done -> if (e.id == "preview") return true
                    is TtsEvent.Error -> if (e.id == "preview") return false
                    else -> {}
                }
            }
            @Suppress("UNREACHABLE_CODE") false
        } finally {
            system.stop()
            if (system.events === events) system.events = null
        }
    }

    private fun stopService() { ReadAloudService.stop(context) }

    /**
     * 只用同一個音訊焦點請求。每次都新建的話，第二次請求會讓第一個請求收到「失去焦點」，
     * 進而把剛繼續的朗讀又暫停（模擬器測試抓到：暫停後按繼續沒反應）。
     */
    private val focusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener { change ->
                // 來電、其他 App 播放：暫停朗讀
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) scope.launch { pause() }
            }
            .build()
    }

    private fun requestFocus() {
        focus = focusRequest
        audioManager.requestAudioFocus(focusRequest)
    }

    private fun abandonFocus() { focus?.let { audioManager.abandonAudioFocusRequest(it) }; focus = null }
}
