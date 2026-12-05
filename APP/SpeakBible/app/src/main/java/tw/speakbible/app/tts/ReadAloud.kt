package tw.speakbible.app.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tw.speakbible.app.data.ReadRange
import tw.speakbible.core.Bible
import tw.speakbible.core.Books
import tw.speakbible.core.VerseRef
import java.util.concurrent.Executors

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
 * 內建聲音邊合成邊播放，並預先合成下一節，減少節與節之間的停頓。
 */
class ReadAloudController(private val context: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<ReadState>(ReadState.Idle)
    val state: StateFlow<ReadState> = _state

    private val kokoro = KokoroEngine(context)
    val system = SystemTtsEngine(context)
    private val synthDispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "tts").apply { priority = Thread.MAX_PRIORITY } }.asCoroutineDispatcher()
    private val playDispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "tts-play") }.asCoroutineDispatcher()
    private var job: Job? = null
    /** 每次重新開始朗讀就加一；舊的朗讀工作不能再改狀態。 */
    @Volatile private var gen = 0
    private fun setState(g: Int, st: ReadState) { if (g == gen) _state.value = st }
    private var player: PcmPlayer? = null
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focus: AudioFocusRequest? = null

    private var bible: Bible? = null
    private var voice: VoiceInfo = BuiltInVoices.all[0]
    private var speed = 1f
    private var range = ReadRange.CHAPTER
    private var startIndex = 0
    private var endIndex = 0

    /** 先載入內建聲音模型（不播放）。 */
    fun warmUp() { scope.launch(synthDispatcher) { runCatching { kokoro.ensure() } } }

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
            val ok = if (voice.builtIn) runKokoro(b, index, g) else runSystem(b, index, g)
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

    private suspend fun runKokoro(b: Bible, from: Int, gen: Int): Boolean = withContext(Dispatchers.Default) {
        val sr = runCatching { withContext(synthDispatcher) { kokoro.ensure(); kokoro.sampleRate } }.getOrElse {
            setState(gen, ReadState.Failed("內建聲音載入失敗，可以改用手機的聲音"))
            return@withContext false
        }
        val p = PcmPlayer(sr).also { player = it }
        // 合成在 tts 執行緒，播放在另一條執行緒。每合成好一句就送去播放，
        // 佇列裡最多先備好幾句＝邊播邊預先合成下一節。
        class Piece(val index: Int, val samples: FloatArray?, val verseEnd: Boolean)
        val queue = Channel<Piece>(capacity = 6)
        val sid = voice.kokoroSid
        val spd = speed * BuiltInVoices.speedFactor(voice.id)
        val producer = launch(synthDispatcher) {
            for (i in from..endIndex) {
                kokoro.synthesize(textFor(b, i), sid, spd) { s ->
                    // 這裡是原生回呼，不能掛起：佇列滿了就小睡等待
                    var sent = false
                    while (isActive && !sent) {
                        val r = queue.trySend(Piece(i, s, false))
                        if (r.isSuccess) sent = true else if (r.isClosed) break else Thread.sleep(15)
                    }
                    sent && isActive
                }
                if (!isActive) break
                queue.send(Piece(i, null, true))
            }
            queue.close()
        }
        var completed = true
        try {
            withContext(playDispatcher) {
                var current = -1
                for (piece in queue) {
                    if (!isActive) break
                    if (piece.index != current) {
                        current = piece.index
                        setState(gen, active(b, current, paused = false, preparing = false))
                    }
                    if (piece.samples != null) p.write(piece.samples)
                    // 節與節之間留一點空白，聽起來比較從容
                    else p.write(FloatArray(sr / 5))
                }
                if (!isActive) completed = false
                p.drain { isActive }
                if (!isActive) completed = false
            }
        } catch (t: kotlinx.coroutines.CancellationException) {
            completed = false
            throw t
        } finally {
            producer.cancel()
            queue.cancel()
            p.stop()
            p.release()
            player = null
        }
        completed
    }

    private suspend fun runSystem(b: Bible, from: Int, gen: Int): Boolean {
        for (i in from..endIndex) {
            setState(gen, active(b, i, paused = false, preparing = false))
            val ok = system.speak(textFor(b, i), voice.systemVoiceName, speed)
            if (!ok) {
                setState(gen, ReadState.Failed("手機的聲音無法朗讀，請改用內建聲音"))
                return false
            }
        }
        return true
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
        player?.stop()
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
        player?.stop()
        _state.value = ReadState.Idle
        stopService()
        abandonFocus()
    }

    fun dismissMessage() {
        if (_state.value is ReadState.Finished || _state.value is ReadState.Failed) _state.value = ReadState.Idle
    }

    /** 試聽：唸一小段，回傳是否完整播完。 */
    suspend fun preview(v: VoiceInfo, text: String): Boolean {
        if (!v.builtIn) return system.speak(text, v.systemVoiceName, 1f)
        return withContext(synthDispatcher) {
            val sr = kokoro.ensure().let { kokoro.sampleRate }
            val p = PcmPlayer(sr)
            try {
                kokoro.synthesize(text, v.kokoroSid, BuiltInVoices.speedFactor(v.id)) { s -> if (isActive) { p.write(s); true } else false }
                p.drain { isActive }
                isActive
            } finally { p.stop(); p.release() }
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
