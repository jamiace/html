package tw.speakbible.app.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import java.util.Locale

/** 一個可選的朗讀聲音（手機已下載、可離線的中文聲音）。 */
data class VoiceInfo(
    val id: String,
    val name: String,
    val desc: String,
    val systemVoiceName: String?,
    /** 頭像圖（只有確認過男女的聲音才有）。 */
    val avatar: Int? = null,
)

/** 朗讀進度事件（由系統 TTS 的回呼送出）。 */
sealed interface TtsEvent {
    data class Start(val id: String) : TtsEvent
    data class Done(val id: String) : TtsEvent
    data class Error(val id: String) : TtsEvent
}

/**
 * 手機系統的離線中文聲音（Android TextToSpeech）。
 * 朗讀時把後面幾節先排進佇列（QUEUE_ADD），節與節之間不必等合成。
 */
class SystemTtsEngine(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = CompletableDeferred<Boolean>()
    /** 回呼事件；同一時間只有一個朗讀工作在收。 */
    @Volatile var events: Channel<TtsEvent>? = null

    suspend fun ensure(): TextToSpeech? {
        if (tts == null) {
            ready = CompletableDeferred()
            tts = TextToSpeech(context.applicationContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { utteranceId?.let { events?.trySend(TtsEvent.Start(it)) } }
                override fun onDone(utteranceId: String?) { utteranceId?.let { events?.trySend(TtsEvent.Done(it)) } }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { utteranceId?.let { events?.trySend(TtsEvent.Error(it)) } }
                override fun onError(utteranceId: String?, errorCode: Int) { utteranceId?.let { events?.trySend(TtsEvent.Error(it)) } }
                override fun onStop(utteranceId: String?, interrupted: Boolean) { utteranceId?.let { events?.trySend(TtsEvent.Error(it)) } }
            })
        }
        return if (ready.await()) tts else null
    }

    /** 只列出不需要網路、已下載的中文聲音（排序固定：台灣口音在前，再依名稱）。 */
    suspend fun offlineChineseVoices(): List<Voice> {
        val t = ensure() ?: return emptyList()
        return runCatching {
            t.voices.orEmpty().filter { v ->
                v.locale.language in listOf("zh", "cmn") && !v.isNetworkConnectionRequired &&
                    !v.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }.sortedWith(compareBy({ if (it.locale.country == "TW") 0 else 1 }, { it.name }))
        }.getOrDefault(emptyList())
    }

    /** 設定聲音與語速，回傳是否成功。 */
    suspend fun prepare(voiceName: String?, speed: Float): TextToSpeech? {
        val t = ensure() ?: return null
        val v = voiceName?.let { n -> t.voices.orEmpty().firstOrNull { it.name == n } }
        if (v != null) t.voice = v else t.language = Locale.TAIWAN
        t.setSpeechRate(speed)
        return t
    }

    fun enqueue(t: TextToSpeech, text: String, id: String, flush: Boolean): Boolean =
        t.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), id) == TextToSpeech.SUCCESS

    fun stop() { runCatching { tts?.stop() } }
}

/**
 * 系統聲音的顯示名稱：用台灣常見名字稱呼，不用編號。
 * 名稱一旦配好就依聲音代號記住（換手機語音包也不會亂跳）。
 * 第一次配名時，若正好是 9 個聲音（與使用者回饋時的手機相同），
 * 依回饋：第 4、7、9 個不顯示；第 3 個是男聲、第 8 個是女聲。
 */
object SystemVoiceNames {
    data class Entry(val name: String, val female: Boolean?, val hidden: Boolean)

    private val femaleNames = listOf("美玲", "淑惠", "淑芬", "雅婷", "怡萱", "佩君")
    private val maleNames = listOf("俊傑", "冠宇", "志明", "建宏", "家銘", "宗翰")
    private val plainNames = listOf("美玲", "俊傑", "淑惠", "冠宇", "淑芬", "志明", "雅婷", "建宏", "怡萱", "家銘")

    /** 依目前的聲音清單（已排序）與已記住的配名，算出新的配名表。 */
    fun assign(voices: List<String>, saved: Map<String, Entry>): Map<String, Entry> {
        val out = LinkedHashMap(saved)
        val fresh = voices.filter { it !in saved }
        if (saved.isEmpty() && voices.size == 9) {
            // 使用者回饋對應（依當時的顯示順序）
            val plan = listOf(
                Entry("美玲", true, false), Entry("俊傑", false, false), Entry("志明", false, false),
                Entry("家豪", null, true), Entry("淑惠", true, false), Entry("冠宇", false, false),
                Entry("雅琪", null, true), Entry("淑芬", true, false), Entry("美玲", null, true),
            )
            voices.forEachIndexed { i, v -> out[v] = plan[i] }
            return out
        }
        val used = out.values.map { it.name }.toMutableSet()
        for (v in fresh) {
            val n = plainNames.firstOrNull { it !in used } ?: "聲音${used.size + 1}"
            used += n
            out[v] = Entry(n, when (n) { in femaleNames -> true; in maleNames -> false; else -> null }, false)
        }
        return out
    }

    /** 使用者手機上確認過的六個聲音，各有一張頭像。 */
    private val avatars = mapOf(
        "美玲" to tw.speakbible.app.R.drawable.voice_f1, "淑惠" to tw.speakbible.app.R.drawable.voice_f2, "淑芬" to tw.speakbible.app.R.drawable.voice_f3,
        "俊傑" to tw.speakbible.app.R.drawable.voice_m1, "志明" to tw.speakbible.app.R.drawable.voice_m2, "冠宇" to tw.speakbible.app.R.drawable.voice_m3,
    )

    /**
     * 這份配名是不是來自使用者確認過男女的那組（只有那組會有隱藏的聲音）。
     * 其他手機的男女是照名字順序配的，不一定對，所以不放頭像。
     */
    fun genderConfirmed(m: Map<String, Entry>): Boolean = m.values.any { it.hidden }

    fun info(v: Voice, e: Entry, withAvatar: Boolean = false): VoiceInfo {
        val accent = when (v.locale.country) {
            "TW" -> "台灣口音"
            "HK" -> "香港口音"
            else -> "普通話"
        }
        val g = when (e.female) { true -> "女聲 · "; false -> "男聲 · "; null -> "" }
        return VoiceInfo(id = "system:${v.name}", name = e.name, desc = "$g$accent", systemVoiceName = v.name, avatar = if (withAvatar) avatars[e.name] else null)
    }

    fun encode(m: Map<String, Entry>): String =
        m.entries.joinToString("\n") { (k, e) -> "$k\t${e.name}\t${e.female ?: ""}\t${e.hidden}" }

    fun decode(s: String?): Map<String, Entry> {
        if (s.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, Entry>()
        for (line in s.split('\n')) {
            val p = line.split('\t')
            if (p.size < 4) continue
            out[p[0]] = Entry(p[1], p[2].toBooleanStrictOrNull(), p[3] == "true")
        }
        return out
    }
}
