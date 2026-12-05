package tw.speakbible.app.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

/** 一個可選的朗讀聲音。 */
data class VoiceInfo(
    val id: String,
    val name: String,
    val desc: String,
    val builtIn: Boolean,
    val recommended: Boolean = false,
    val kokoroSid: Int = -1,
    val systemVoiceName: String? = null,
)

/**
 * App 內建聲音（Kokoro v1.1-zh，離線）。名稱是 App 內的稱呼。
 * 從 100 個中文聲音以「合成→辨識」回測挑出最清楚的 2 女 2 男（見 docs/voices.md）：
 * sid 0 = zf_039、1 = zf_001、2 = zm_054、3 = zm_013（scripts/prepare_tts_assets.py 依此順序裁切）。
 */
object BuiltInVoices {
    val all = listOf(
        VoiceInfo("kokoro:shufen", "淑芬", "女聲 · 溫柔平穩", true, recommended = true, kokoroSid = 0),
        VoiceInfo("kokoro:yating", "雅婷", "女聲 · 明亮清楚", true, kokoroSid = 1),
        VoiceInfo("kokoro:zhiming", "志明", "男聲 · 沉穩厚實", true, kokoroSid = 2),
        VoiceInfo("kokoro:jianhong", "建宏", "男聲 · 低沉慢速", true, kokoroSid = 3),
    )
    /** 原本語速較快的聲音放慢一點，讓長輩聽得從容（1.0× 時大約每秒 3.5 字）。 */
    fun speedFactor(id: String) = when (id) {
        "kokoro:yating" -> 0.9f
        "kokoro:jianhong" -> 0.86f
        else -> 1f
    }
}

/**
 * Kokoro（sherpa-onnx）離線合成。模型、聲音、字典從 APK assets 直接讀；
 * espeak 與斷詞字典需要實體路徑，第一次使用時複製到 App 私有資料夾。
 */
class KokoroEngine(private val context: Context) {
    private var tts: OfflineTts? = null
    val sampleRate get() = tts?.sampleRate() ?: 24000

    @Synchronized
    fun ensure(): OfflineTts {
        tts?.let { return it }
        // 每個版本各自一份（字典可能更新）；舊版本的資料夾刪掉
        val base = File(context.filesDir, "tts-${tw.speakbible.app.BuildConfig.VERSION_CODE}")
        context.filesDir.listFiles()?.filter { it.name.startsWith("tts-") && it.name != base.name }?.forEach { it.deleteRecursively() }
        if (!File(base, ".done").exists()) {
            base.deleteRecursively()
            copyAssetDir("tts/kokoro/espeak-ng-data", File(base, "espeak-ng-data"))
            copyAssetDir("tts/kokoro/dict", File(base, "dict"))
            File(base, ".done").writeText("1")
        }
        val dir = "tts/kokoro"
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = "$dir/model.int8.onnx",
                    voices = "$dir/voices.bin",
                    tokens = "$dir/tokens.txt",
                    dataDir = File(base, "espeak-ng-data").absolutePath,
                    lexicon = "$dir/lexicon-zh.txt",
                    dictDir = File(base, "dict").absolutePath,
                ),
                numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
                debug = false,
                provider = "cpu",
            ),
            ruleFsts = "$dir/date-zh.fst,$dir/number-zh.fst,$dir/phone-zh.fst",
            maxNumSentences = 1,
        )
        return OfflineTts(context.assets, config).also { tts = it }
    }

    private fun copyAssetDir(path: String, dest: File) {
        val list = context.assets.list(path) ?: emptyArray()
        if (list.isEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(path).use { input -> dest.outputStream().use { input.copyTo(it) } }
            return
        }
        dest.mkdirs()
        for (name in list) copyAssetDir("$path/$name", File(dest, name))
    }

    /**
     * 合成一段文字；每完成一句就交給 onChunk（邊合成邊播放）。onChunk 回傳 false 表示停止。
     */
    fun synthesize(text: String, sid: Int, speed: Float, onChunk: (FloatArray) -> Boolean) {
        val t = ensure()
        t.generateWithCallback(text, sid, speed, ChunkCallback(onChunk))
    }
}

/**
 * sherpa-onnx 的原生程式用 JNI 找 `Integer invoke(float[])`。Kotlin 2 的 lambda 編成 invokedynamic，
 * 沒有這個方法會直接閃退（模擬器測試抓到），所以用具名類別實作。proguard-rules.pro 也保留它。
 */
class ChunkCallback(private val onChunk: (FloatArray) -> Boolean) : (FloatArray) -> Int {
    override fun invoke(samples: FloatArray): Int = if (onChunk(samples)) 1 else 0
}

/** 以 AudioTrack 播放浮點 PCM。 */
class PcmPlayer(sampleRate: Int) {
    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
        )
        .setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
        )
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT) * 4, sampleRate))
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()
    private var written = 0L
    @Volatile private var stopped = false

    /**
     * 寫入聲音。用非阻塞寫入加小睡：暫停（stop）時立刻返回。
     * 阻塞寫入在 AudioTrack 暫停後會一直卡住，造成「繼續朗讀」沒反應（模擬器測試抓到）。
     */
    fun write(samples: FloatArray) {
        if (stopped) return
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
        var off = 0
        while (off < samples.size && !stopped) {
            val n = track.write(samples, off, samples.size - off, AudioTrack.WRITE_NON_BLOCKING)
            if (n < 0) break
            if (n == 0) Thread.sleep(10) else { off += n; written += n }
        }
    }

    /** 等到已寫入的聲音都播完。 */
    fun drain(isActive: () -> Boolean) {
        while (isActive() && !stopped) {
            val head = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            if (head >= written) break
            Thread.sleep(20)
        }
    }

    fun stop() { stopped = true; runCatching { track.pause(); track.flush() } }
    fun release() { stopped = true; runCatching { track.stop() }; track.release() }
}

/** 手機系統的離線中文聲音（Android TextToSpeech）。 */
class SystemTtsEngine(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = CompletableDeferred<Boolean>()
    private var pending: ((Boolean) -> Unit)? = null

    suspend fun ensure(): TextToSpeech? {
        if (tts == null) {
            ready = CompletableDeferred()
            tts = TextToSpeech(context.applicationContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { pending?.invoke(true); pending = null }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { pending?.invoke(false); pending = null }
                override fun onError(utteranceId: String?, errorCode: Int) { pending?.invoke(false); pending = null }
                override fun onStop(utteranceId: String?, interrupted: Boolean) { pending?.invoke(false); pending = null }
            })
        }
        return if (ready.await()) tts else null
    }

    /** 只列出不需要網路、已下載的中文聲音。 */
    suspend fun offlineChineseVoices(): List<Voice> {
        val t = ensure() ?: return emptyList()
        return runCatching {
            t.voices.orEmpty().filter { v ->
                v.locale.language in listOf("zh", "cmn") && !v.isNetworkConnectionRequired &&
                    !v.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }.sortedWith(compareBy({ if (it.locale.country == "TW") 0 else 1 }, { it.name }))
        }.getOrDefault(emptyList())
    }

    /** 唸一段文字，唸完（或被停止）才返回；回傳是否完整唸完。 */
    suspend fun speak(text: String, voiceName: String?, speed: Float): Boolean {
        val t = ensure() ?: return false
        if (voiceName != null) t.voices.orEmpty().firstOrNull { it.name == voiceName }?.let { t.voice = it }
        else t.language = Locale.TAIWAN
        t.setSpeechRate(speed)
        return suspendCancellableCoroutine { cont ->
            pending = { ok -> if (cont.isActive) cont.resume(ok) }
            val r = t.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "u" + System.nanoTime())
            if (r != TextToSpeech.SUCCESS) { pending = null; cont.resume(false) }
            cont.invokeOnCancellation { runCatching { t.stop() } }
        }
    }

    fun stop() { runCatching { tts?.stop() } }
}

/** 系統聲音的顯示名稱：用台灣常見名字稱呼，不用編號。 */
object SystemVoiceNames {
    private val names = listOf("美玲", "俊傑", "怡君", "家豪", "淑惠", "冠宇", "雅琪", "承恩")
    fun info(index: Int, v: Voice): VoiceInfo {
        val accent = when (v.locale.country) {
            "TW" -> "台灣口音"
            "HK" -> "香港口音"
            else -> "普通話"
        }
        return VoiceInfo(
            id = "system:${v.name}", name = names[index % names.size],
            desc = "$accent（手機內建）", builtIn = false, systemVoiceName = v.name,
        )
    }
}
