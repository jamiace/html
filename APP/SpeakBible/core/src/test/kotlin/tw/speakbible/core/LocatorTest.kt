package tw.speakbible.core

import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import tw.speakbible.core.TestData.bible
import tw.speakbible.core.TestData.locator
import tw.speakbible.core.TestData.norm
import tw.speakbible.core.TestData.parser
import tw.speakbible.core.TestData.ref

/**
 * 以固定文字模擬語音辨識結果（簡體、同音錯字、從節中間開始、前面夾雜講話），
 * 量測自動定位的正確率與「翻錯頁」比例。不涉及麥克風。
 */
class LocatorTest {
    private val homophones: Map<String, List<Char>> by lazy {
        val m = HashMap<String, MutableList<Char>>()
        File(System.getProperty("speakbible.data") ?: "../data/generated", "pinyin.tsv").forEachLine { l ->
            val c = l[0]
            if (c in '一'..'龥') m.getOrPut(l.substring(2).split(',')[0]) { ArrayList() }.add(c)
        }
        m
    }

    private fun corrupt(s: String, rate: Double, rnd: Random): String {
        val sb = StringBuilder()
        for (c in s) {
            if (rnd.nextDouble() < rate) {
                val r = norm.readings(c).firstOrNull()
                val alts = r?.let { homophones[it] }?.filter { it != c }
                if (!alts.isNullOrEmpty()) { sb.append(alts[rnd.nextInt(alts.size)]); continue }
            }
            sb.append(c)
        }
        return sb.toString()
    }

    data class Stats(var right: Int = 0, var wrong: Int = 0, var wait: Int = 0, val wrongCases: MutableList<String> = ArrayList())

    private fun run(name: String, n: Int, len: IntRange, rate: Double, prefix: String = "", seed: Int = 7): Stats {
        val rnd = Random(seed)
        val st = Stats()
        repeat(n) {
            val v = bible.verses[rnd.nextInt(bible.verses.size)]
            val nt = norm.norm(v.text)
            if (nt.length < 8) return@repeat
            val start = if (nt.length > 16) rnd.nextInt(0, nt.length / 2) else 0
            // 從這節某處開始，必要時接到下一節
            val tail = nt.substring(start) + (bible.verses.getOrNull(v.index + 1)?.takeIf { it.book == v.book }?.let { norm.norm(it.text) } ?: "")
            val l = len.random(rnd).coerceAtMost(tail.length)
            val q = prefix + corrupt(tail.substring(0, l), rate, rnd)
            val d = locator.evaluate(q, parser)
            if (d is LocateDecision.Navigate) {
                val t = d.target
                // 片段可能跨到下一節（甚至下一章），定位到接續的那節也算對
                val ti = bible.indexOf(t) ?: -1
                if (ti in (v.index - 1)..(v.index + 2) && bible.verses[ti].book == v.book) st.right++
                else { st.wrong++; if (st.wrongCases.size < 8) st.wrongCases += "$q => ${bible.refLabel(t)} (真: ${bible.refLabel(v.ref)})" }
            } else st.wait++
        }
        println("[$name] 正確 ${st.right}  翻錯 ${st.wrong}  等待/歧義 ${st.wait}")
        st.wrongCases.forEach { println("   翻錯: $it") }
        return st
    }

    @Test fun cleanReading() {
        val s = run("清楚朗讀 14-30 字", 400, 14..30, 0.0)
        assertTrue(s.right >= 340, "正確率太低")
        assertTrue(s.wrong <= 4, "翻錯太多")
    }

    @Test fun homophoneErrors() {
        val s = run("10% 同音錯字 16-32 字", 400, 16..32, 0.10, seed = 11)
        assertTrue(s.right >= 280, "正確率太低")
        assertTrue(s.wrong <= 6, "翻錯太多")
    }

    @Test fun withSpeechPrefix() {
        val s = run("前面夾雜講話", 200, 18..30, 0.05, prefix = "好我们现在一起来读", seed = 5)
        assertTrue(s.wrong <= 4, "翻錯太多")
    }

    @Test fun shortOrCommonPhrasesDoNotJump() {
        for (q in listOf("耶和華如此說", "我實在告訴你們", "耶和華對摩西說", "以色列人", "上帝愛世人", "阿們",
            "我實在告訴你們我實在告訴你們", "耶和華曉諭摩西說你曉諭以色列人說", "起初上帝創造天地")) {
            val d = locator.evaluate(q, parser)
            assertTrue(d !is LocateDecision.Navigate, "不該跳：$q -> $d")
        }
    }

    @Test fun famousVerses() {
        val cases = mapOf(
            "神爱世人甚至将他的独生子赐给他们" to ref("JHN", 3, 16),
            "耶和华是我的牧者我必不致缺乏" to ref("PSA", 23, 1),
            "耶和华是我的木者我必不至缺乏" to ref("PSA", 23, 1),
            "爱是恒久忍耐又有恩慈爱是不嫉妒" to ref("1CO", 13, 4),
            "起初上帝创造天地地是空虚混沌" to ref("GEN", 1, 1),
            "请翻到约翰福音第三章第十六节" to ref("JHN", 3, 16),
        )
        for ((q, r) in cases) {
            val d = locator.evaluate(q, parser)
            assertTrue(d is LocateDecision.Navigate, "應定位：$q -> $d")
            assertEquals(r, d.target, q)
        }
    }

    /** 一般講話、打亂順序的經文字詞：不可以跳頁。 */
    @Test fun nonScriptureDoesNotJump() {
        val talk = listOf(
            "今天天氣很好我們等一下去市場買菜順便看看有沒有新鮮的水果",
            "弟兄姊妹平安我們今天要一起來讀經請大家翻開聖經準備好",
            "孫子明天要回來吃飯我要先把房間整理乾淨再去煮一鍋湯",
            "牧師說這個禮拜的小組聚會改到星期四晚上七點在教會二樓",
            "我的眼睛不太好字太小了看不清楚可以幫我把字放大一點嗎",
            "主啊求你保守我們全家平安健康讓我們每天都有喜樂的心",
            "感謝主今天又是美好的一天我們要彼此相愛互相幫助",
        )
        val rnd = Random(7)
        val shuffled = (0 until 120).map {
            val v = bible.verses[rnd.nextInt(bible.verses.size)]
            val t = norm.norm(v.text).toList().shuffled(rnd).joinToString("")
            t.take(30)
        }
        var wrong = 0
        for (q in talk + shuffled) {
            for (k in 10..q.length step 3) {
                val d = locator.evaluate(q.substring(0, k), parser)
                if (d is LocateDecision.Navigate) { wrong++; println("[neg] 跳了：${q.substring(0, k)} -> ${d.target}"); break }
            }
        }
        println("[neg] 非經文誤跳 $wrong / ${talk.size + shuffled.size}")
        assertEquals(0, wrong, "非經文不該跳頁")
    }

    @Test fun timing() {
        val t0 = System.nanoTime()
        repeat(50) { locator.evaluate("我又看见一个新天新地因为先前的天地已经过去了海也不再有了", parser) }
        println("[timing] 每次 ${(System.nanoTime() - t0) / 50 / 1_000_000} ms（JVM，桌機）")
    }
}
