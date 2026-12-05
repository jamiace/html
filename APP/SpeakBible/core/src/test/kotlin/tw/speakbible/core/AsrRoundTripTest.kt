package tw.speakbible.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import tw.speakbible.core.TestData.locator
import tw.speakbible.core.TestData.parser

/**
 * 端到端回放：經文用 App 內建聲音（Kokoro）唸出來，再用 App 的串流辨識模型逐 100ms 辨識，
 * 辨識過程（data/test/asr_roundtrip.tsv，由 scripts/make_asr_roundtrip.py 產生）
 * 依 VoiceFinder 相同的規則餵給定位與 OneShotGate。
 * 要求：不可跳錯地方；大部分要在讀完前找到。
 */
class AsrRoundTripTest {
    private class Partial(val t: Long, val endpoint: Boolean, val text: String)
    private class Case(val id: String, val expect: VerseRef, val kind: String, val parts: List<Partial>)

    private fun load(name: String): List<Case> {
        val f = File(System.getProperty("speakbible.testdata") ?: "../data/test", name)
        val map = LinkedHashMap<String, Triple<VerseRef, String, MutableList<Partial>>>()
        f.forEachLine { line ->
            if (line.startsWith("#") || line.isBlank()) return@forEachLine
            val p = line.split('\t')
            val e = map.getOrPut(p[0]) { Triple(TestData.ref(p[1], p[2].toInt(), p[3].toInt()), p[4], ArrayList()) }
            e.third += Partial(p[5].toLong(), p[6] == "1", p.getOrElse(7) { "" })
        }
        return map.map { (k, v) -> Case(k, v.first, v.second, v.third) }
    }

    /** 與 VoiceFinder 相同：endpoint 後保留最後 30 字當上下文；有新文字時每 200ms 最多定位一次，沒有新文字也每 400ms 再確認一次。 */
    /** 最近一次回放：跳轉當下已辨識出的字數、時間。 */
    private var lastChars = 0
    private var lastMs = 0L

    private fun replay(c: Case): LocateDecision.Navigate? {
        val gate = OneShotGate()
        var prior = ""
        var last = ""
        var lastAt = -10_000L
        for (p in c.parts) {
            val full = (prior + p.text).takeLast(60)
            if (p.endpoint) prior = full.takeLast(30)
            if ((full != last || p.endpoint || p.t - lastAt >= 400) && p.t - lastAt >= 200 && full.isNotBlank()) {
                last = full
                lastAt = p.t
                val d = locator.evaluate(full, parser)
                gate.feed(d, full, p.t, p.endpoint)?.let { lastChars = full.length; lastMs = p.t; return it }
            }
        }
        return null
    }

    @Test fun roundTrip() = check("asr_roundtrip.tsv", 0.85)

    /** 加噪音、不同語速、100 個不同聲音（比較接近長輩在客廳唸）。 */
    @Test fun roundTripNoisy() {
        if (File(System.getProperty("speakbible.testdata") ?: "../data/test", "asr_roundtrip_noisy.tsv").exists()) check("asr_roundtrip_noisy.tsv", 0.75)
    }

    /** 開發時比較模型：-Dspeakbible.extra=檔名1,檔名2（只列數字，不判定）。 */
    @Test fun compare() {
        val extra = System.getProperty("speakbible.extra")?.takeIf { it.isNotBlank() } ?: return
        for (n in extra.split(',')) runCatching { check(n.trim(), 0.0) }.onFailure { println("$n：${it.message}") }
    }

    private fun check(name: String, minOk: Double) {
        val cases = load(name)
        assertTrue(cases.size >= 20, "回放資料太少")
        var ok = 0; var wrong = 0; var miss = 0
        val chars = ArrayList<Int>(); val times = ArrayList<Long>()
        val bible = TestData.bible
        for (c in cases) {
            val d = replay(c)
            when {
                d == null -> {
                    miss++
                    val last = c.parts.lastOrNull { it.text.isNotBlank() }?.text.orEmpty()
                    val q = TestData.norm.norm(last).takeLast(22)
                    val top = locator.locate(q).firstOrNull()
                    val exp = bible.verses[bible.indexOf(c.expect)!!].text
                    println("未定位 ${c.id} 期望 ${bible.refLabel(c.expect)} 「${exp.take(24)}」｜聽到「$last」｜最佳 ${top?.let { bible.refLabel(it.start) + " raw=%.2f cov=%.2f ex=%.2f".format(it.rawScore, it.coverage, it.exactCharRatio) }}")
                }
                else -> {
                    val gi = bible.indexOf(d.target)!!
                    val ei = bible.indexOf(c.expect)!!
                    // 讀的是「這一節＋下一節開頭」，跳到這節或下一節都算對
                    if (c.kind == "ref") {
                        if (d.target.book == c.expect.book && d.target.chapter == c.expect.chapter && (d.chapterOnly || d.target.verse == c.expect.verse)) ok++
                        else { wrong++; println("錯 ${c.id} → ${bible.refLabel(d.target)}") }
                    } else if (gi - ei in 0..1) { ok++; chars += lastChars; times += lastMs }
                    else { wrong++; println("錯 ${c.id} 期望 ${bible.refLabel(c.expect)} 得到 ${bible.refLabel(d.target)}") }
                }
            }
        }
        println("[$name] ASR 回放：${cases.size} 段，正確 $ok、跳錯 $wrong、未定位 $miss")
        if (chars.isNotEmpty()) {
            chars.sort(); times.sort()
            println("找到時已辨識字數：中位數 ${chars[chars.size / 2]}、最慢 1/4 ${chars[chars.size * 3 / 4]}；開口後秒數：中位數 ${times[times.size / 2] / 1000.0}、最慢 1/4 ${times[times.size * 3 / 4] / 1000.0}")
        }
        assertEquals(0, wrong, "不可跳錯地方")
        assertTrue(ok >= cases.size * minOk, "定位成功率太低：$ok / ${cases.size}")
    }
}
