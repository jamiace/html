package tw.speakbible.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import tw.speakbible.core.VerseRef

enum class ThemeMode { LIGHT, DARK, SYSTEM }
enum class LineSpacing(val label: String, val mul: Float) { COMPACT("緊湊", 1.5f), STANDARD("標準", 1.75f), LOOSE("寬鬆", 2.0f) }
enum class ReadRange(val title: String) { CHAPTER("讀到本章結束"), BOOK("讀完整卷"), CONTINUOUS("一直讀下去") }

data class UserSettings(
    val theme: ThemeMode = ThemeMode.LIGHT,
    val fontSize: Float = 22f,
    val lineSpacing: LineSpacing = LineSpacing.STANDARD,
    val position: VerseRef = VerseRef(0, 1, 1), // 首次：創世記 1:1
    val recent: List<VerseRef> = emptyList(),
    val introSeen: Boolean = false,
    val voiceId: String = "",
    val ttsSpeed: Float = 1.0f,
    val readRange: ReadRange = ReadRange.CHAPTER,
    val micPrimerSeen: Boolean = false,
)

private val Context.store by preferencesDataStore(name = "settings")

/** 使用者設定、閱讀位置與最近閱讀（只存在手機，不備份上傳）。 */
class SettingsStore(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val font = floatPreferencesKey("font")
        val spacing = stringPreferencesKey("spacing")
        val pos = stringPreferencesKey("pos")
        val recent = stringPreferencesKey("recent")
        // 換成三步教學後改用新的 key：從舊版升級的人也會看到一次新教學
        val intro = booleanPreferencesKey("tutorial_v2")
        val voice = stringPreferencesKey("voice")
        val speed = floatPreferencesKey("speed")
        val range = stringPreferencesKey("range")
        val micPrimer = booleanPreferencesKey("mic_primer")
        val schema = intPreferencesKey("schema")
        val voiceNames = stringPreferencesKey("voice_names")
        val highlights = stringPreferencesKey("highlights")
    }

    val flow: Flow<UserSettings> = context.store.data.map { p -> read(p) }

    suspend fun current(): UserSettings = flow.first()

    private fun read(p: Preferences) = UserSettings(
        theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.LIGHT,
        fontSize = (p[K.font] ?: 22f).coerceIn(16f, 32f),
        lineSpacing = p[K.spacing]?.let { runCatching { LineSpacing.valueOf(it) }.getOrNull() } ?: LineSpacing.STANDARD,
        position = p[K.pos]?.let { decode(it) } ?: VerseRef(0, 1, 1),
        recent = p[K.recent]?.split(';')?.mapNotNull { decode(it) } ?: emptyList(),
        introSeen = p[K.intro] ?: false,
        voiceId = p[K.voice]?.takeIf { it.startsWith("system:") } ?: "",
        ttsSpeed = p[K.speed] ?: 1.0f,
        readRange = p[K.range]?.let { runCatching { ReadRange.valueOf(it) }.getOrNull() } ?: ReadRange.CHAPTER,
        micPrimerSeen = p[K.micPrimer] ?: false,
    )

    private fun encode(r: VerseRef) = "${r.book}.${r.chapter}.${r.verse}"
    private fun decode(s: String): VerseRef? = s.split('.').takeIf { it.size == 3 }?.let {
        val b = it[0].toIntOrNull() ?: return null
        val c = it[1].toIntOrNull() ?: return null
        val v = it[2].toIntOrNull() ?: return null
        if (b in 0..65 && c > 0 && v > 0) VerseRef(b, c, v) else null
    }

    suspend fun setTheme(t: ThemeMode) = context.store.edit { it[K.theme] = t.name }
    suspend fun setFontSize(f: Float) = context.store.edit { it[K.font] = f.coerceIn(16f, 32f) }
    suspend fun setSpacing(s: LineSpacing) = context.store.edit { it[K.spacing] = s.name }
    suspend fun setIntroSeen() = context.store.edit { it[K.intro] = true }
    suspend fun setMicPrimerSeen() = context.store.edit { it[K.micPrimer] = true }
    suspend fun setVoice(id: String) = context.store.edit { it[K.voice] = id }

    /** 手機聲音的配名表（見 SystemVoiceNames）。 */
    suspend fun voiceNames(): String? = context.store.data.first()[K.voiceNames]
    suspend fun setVoiceNames(s: String) = context.store.edit { it[K.voiceNames] = s }

    /** 標記：每行「書.章.節\t顏色」。 */
    val highlights: Flow<Map<VerseRef, Int>> = context.store.data.map { p ->
        p[K.highlights].orEmpty().split('\n').mapNotNull { line ->
            val parts = line.split('\t')
            val r = decode(parts[0]) ?: return@mapNotNull null
            r to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        }.toMap()
    }

    suspend fun setHighlight(refs: List<VerseRef>, color: Int?) = context.store.edit { p ->
        val m = p[K.highlights].orEmpty().split('\n').mapNotNull { line ->
            val parts = line.split('\t')
            val r = decode(parts[0]) ?: return@mapNotNull null
            r to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
        }.toMap().toMutableMap()
        for (r in refs) if (color == null) m.remove(r) else m[r] = color
        p[K.highlights] = m.entries.joinToString("\n") { "${encode(it.key)}\t${it.value}" }
    }
    suspend fun setSpeed(s: Float) = context.store.edit { it[K.speed] = s }
    suspend fun setRange(r: ReadRange) = context.store.edit { it[K.range] = r.name }

    suspend fun setPosition(r: VerseRef) = context.store.edit { it[K.pos] = encode(r) }

    /** 最近閱讀：同一章只留一筆，最多 8 筆。 */
    suspend fun addRecent(r: VerseRef) = context.store.edit { p ->
        val list = (p[K.recent]?.split(';')?.mapNotNull { decode(it) } ?: emptyList())
            .filterNot { it.book == r.book && it.chapter == r.chapter }
        p[K.recent] = (listOf(r) + list).take(8).joinToString(";") { encode(it) }
    }
}
