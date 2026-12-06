package tw.speakbible.app.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tw.speakbible.core.LocateDecision
import tw.speakbible.core.VerseRef
import tw.speakbible.core.OneShotGate
import tw.speakbible.core.ReferenceParser
import tw.speakbible.core.ScriptureLocator
import java.util.concurrent.Executors
import kotlin.math.sqrt

/** 語音尋經的狀態（只在使用者按下後聆聽，找到就停）。 */
sealed interface VoiceState {
    data object Idle : VoiceState
    data object Preparing : VoiceState
    /** level 0..1；hint：低音量、多處相似等提示。 */
    data class Listening(
        val level: Float,
        val hint: Hint = Hint.None,
        /** 最近的音量（每 100ms 一筆，最多 40 筆），畫聲波用。 */
        val levels: List<Float> = emptyList(),
        /** 目前聽到的字（簡體，畫面上轉繁體顯示）。 */
        val text: String = "",
        /** 拿不準時最像的幾處，讓使用者直接點。 */
        val options: List<Option> = emptyList(),
    ) : VoiceState
    data class Found(val decision: LocateDecision.Navigate) : VoiceState
    /** heard／options：逾時沒找到時，聽到的字與最接近的幾處。 */
    data class Failed(val reason: Reason, val heard: String = "", val options: List<Option> = emptyList()) : VoiceState

    data class Option(val start: VerseRef, val end: VerseRef)

    enum class Hint { None, TooQuiet, Ambiguous, Slow }
    enum class Reason { MicBusy, InitFailed, TimedOut }
}

/**
 * 離線串流辨識（sherpa-onnx Zipformer CTC 中文）＋經文定位。
 * 音訊執行緒只收音；辨識在單一 worker 執行緒；定位在 Default 上只算最新一次。
 * 不保存音訊或辨識文字。
 */
class VoiceFinder(private val context: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state

    private val asrThread = Executors.newSingleThreadExecutor { r -> Thread(r, "asr").apply { priority = Thread.MAX_PRIORITY } }
    private val asrDispatcher = asrThread.asCoroutineDispatcher()
    private var recognizer: OnlineRecognizer? = null
    private val initLock = Mutex()
    private var job: Job? = null
    @Volatile private var running = false
    @Volatile private var sessionId = 0

    /** 先在背景載入模型（不收音），讓按下麥克風時更快。 */
    fun warmUp() {
        scope.launch(asrDispatcher) { runCatching { ensureRecognizer() } }
    }

    private suspend fun ensureRecognizer(): OnlineRecognizer = initLock.withLock {
        recognizer ?: createRecognizer(context).also { recognizer = it }
    }

    companion object {
        /** 建立串流辨識器（App 與裝置上的測試共用同一組設定）。 */
        fun createRecognizer(context: Context): OnlineRecognizer = OnlineRecognizer(
            context.assets,
            OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    zipformer2Ctc = OnlineZipformer2CtcModelConfig(model = "asr/model.int8.onnx"),
                    tokens = "asr/tokens.txt",
                    numThreads = 2,
                    provider = "cpu",
                    debug = false,
                ),
                endpointConfig = EndpointConfig(
                    rule1 = EndpointRule(false, 2.4f, 0.0f),
                    rule2 = EndpointRule(true, 1.2f, 0.0f),
                    rule3 = EndpointRule(false, 0.0f, 20.0f),
                ),
                enableEndpoint = true,
                decodingMethod = "greedy_search",
            ),
        )
    }

    @SuppressLint("MissingPermission")
    fun start(prepare: suspend () -> Pair<ScriptureLocator, ReferenceParser>) {
        if (running) return
        running = true
        _state.value = VoiceState.Preparing
        val old = job
        val session = ++sessionId
        job = scope.launch(asrDispatcher) {
            // 剛找到經文就馬上再按：等上一次把麥克風放掉
            old?.cancelAndJoin()
            val rec = try { ensureRecognizer() } catch (t: Throwable) {
                if (session == sessionId) running = false
                _state.value = VoiceState.Failed(VoiceState.Reason.InitFailed)
                return@launch
            }
            // 定位索引在啟動後背景建立；第一次很快按下麥克風時在這裡等它
            val (locator, parser) = prepare()
            if (!running) { _state.value = VoiceState.Idle; return@launch }
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val audio = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 2, 6400))
            } catch (t: Throwable) { null }
            if (audio == null || audio.state != AudioRecord.STATE_INITIALIZED) {
                audio?.release()
                if (session == sessionId) running = false
                _state.value = VoiceState.Failed(VoiceState.Reason.MicBusy)
                return@launch
            }
            val stream = rec.createStream()
            val gate = OneShotGate()
            val buf = ShortArray(1600) // 100ms
            var prior = ""            // 之前語句（endpoint 前）的最近文字
            var lastText = ""
            var lastLocateAt = 0L
            var quietSince = SystemClock.elapsedRealtime()
            val startedAt = SystemClock.elapsedRealtime()
            var locateJob: Job? = null
            var lastChangeAt = startedAt  // 聽到的字上次改變的時間
            var shownOptions = emptyList<VoiceState.Option>()
            var heardAll = ""
            val levels = ArrayDeque<Float>()
            try {
                audio.startRecording()
                if (audio.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    _state.value = VoiceState.Failed(VoiceState.Reason.MicBusy)
                    return@launch
                }
                _state.value = VoiceState.Listening(0f)
                var hint = VoiceState.Hint.None
                while (running && isActive) {
                    val n = audio.read(buf, 0, buf.size)
                    if (n < 0) { _state.value = VoiceState.Failed(VoiceState.Reason.MicBusy); break }
                    if (n == 0) continue
                    val f = FloatArray(n)
                    var sum = 0.0
                    for (i in 0 until n) { val v = buf[i] / 32768f; f[i] = v; sum += v * v }
                    val rms = sqrt(sum / n).toFloat()
                    val now = SystemClock.elapsedRealtime()
                    if (rms > 0.01f) quietSince = now
                    stream.acceptWaveform(f, sampleRate)
                    while (rec.isReady(stream)) rec.decode(stream)
                    val text = rec.getResult(stream).text
                    val endpoint = rec.isEndpoint(stream)
                    val full = (prior + text).takeLast(60)
                    if (full.isNotBlank()) heardAll = full
                    if (endpoint) {
                        prior = full.takeLast(30)
                        rec.reset(stream)
                    }
                    hint = when {
                        now - quietSince > 3000 -> VoiceState.Hint.TooQuiet
                        hint == VoiceState.Hint.TooQuiet -> VoiceState.Hint.None
                        else -> hint
                    }
                    val lv = (sqrt(rms * 12f)).coerceIn(0f, 1f)
                    levels.addLast(lv); if (levels.size > 40) levels.removeFirst()
                    val cur = _state.value
                    if (cur is VoiceState.Listening) _state.value = VoiceState.Listening(lv, hint, levels.toList(), full.takeLast(24), shownOptions)
                    // 靜音 5 秒：清掉尚未確認的上下文
                    if (now - quietSince > 5000) { prior = ""; gate.reset() }
                    if (full != lastText) lastChangeAt = now
                    // 定位：有新文字（或 400ms 沒新文字時再確認一次，讓「報章節」穩定後能跳轉）、
                    // 距上次 200ms 以上、上一個還沒算完就跳過（只算最新）。規則與 AsrRoundTripTest 相同。
                    if ((full != lastText || endpoint || now - lastLocateAt >= 400) && now - lastLocateAt >= 200 && locateJob?.isActive != true && full.isNotBlank()) {
                        lastText = full
                        lastLocateAt = now
                        val snapshot = full
                        val settled = now - lastChangeAt >= 700
                        locateJob = scope.launch(Dispatchers.Default) {
                            val d = locator.evaluate(snapshot, parser)
                            val go = gate.feed(d, snapshot, SystemClock.elapsedRealtime(), endpoint)
                            if (go != null && running && session == sessionId) {
                                running = false
                                _state.value = VoiceState.Found(go)
                            } else if (running) {
                                val h = if (d is LocateDecision.Ambiguous) VoiceState.Hint.Ambiguous else VoiceState.Hint.None
                                // 停下來還是拿不準：把最像的幾處列出來給使用者點。
                                // 只在字不再變動時更新，按鈕才不會一直跳。
                                if (d is LocateDecision.Ambiguous && settled) shownOptions = toOptions(d.candidates, 0.7)
                                val s = _state.value
                                if (s is VoiceState.Listening && s.hint != VoiceState.Hint.TooQuiet) _state.value = s.copy(hint = h)
                                hint = if (hint == VoiceState.Hint.TooQuiet) hint else h
                            }
                        }
                    }
                    if (now - startedAt > 60_000) {
                        // 沒找到也不讓使用者白唸：附上聽到的字和最接近的幾處
                        val near = if (heardAll.length >= 6) runCatching { toOptions(locator.locate(heardAll.takeLast(32)), 0.5) }.getOrDefault(emptyList()) else emptyList()
                        _state.value = VoiceState.Failed(VoiceState.Reason.TimedOut, heardAll.takeLast(24), near)
                        break
                    }
                }
            } finally {
                runCatching { audio.stop() }
                audio.release()
                stream.release()
                if (session == sessionId) {
                    running = false
                    if (_state.value is VoiceState.Listening || _state.value is VoiceState.Preparing) _state.value = VoiceState.Idle
                }
            }
        }
    }

    /** 使用者按停止、離開前景或來電時呼叫。 */
    fun stop() {
        running = false
        if (_state.value is VoiceState.Listening || _state.value is VoiceState.Preparing) _state.value = VoiceState.Idle
    }

    fun clear() { if (!running) _state.value = VoiceState.Idle }

    /** 使用者從「是不是這裡？」點了一處：停止聆聽，當作找到。 */
    fun choose(o: VoiceState.Option) {
        running = false
        _state.value = VoiceState.Found(LocateDecision.Navigate(o.start, o.end, null, explicit = false))
    }

    private fun toOptions(cands: List<tw.speakbible.core.MatchCandidate>, minRaw: Double): List<VoiceState.Option> =
        cands.asSequence().filter { it.rawScore >= minRaw }.map { VoiceState.Option(it.start, it.end) }
            .distinctBy { it.start }.take(3).toList()
}
