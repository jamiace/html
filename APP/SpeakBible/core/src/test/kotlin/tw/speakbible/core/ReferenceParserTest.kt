package tw.speakbible.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import tw.speakbible.core.TestData.parser
import tw.speakbible.core.TestData.ref

class ReferenceParserTest {
    private fun typed(s: String): ParsedReference? = (parser.parseTyped(s) as? ReferenceResult.Ok)?.ref
    private fun spoken(s: String): ParsedReference? = (parser.findSpoken(s) as? ReferenceResult.Ok)?.ref

    @Test fun chineseNumbers() {
        val cases = mapOf("十六" to 16, "二十三" to 23, "一百一十九" to 119, "二十" to 20, "十" to 10, "一一九" to 119, "三" to 3, "一百五十" to 150, "两" to 2)
        for ((k, v) in cases) assertEquals(v, ReferenceParser.readNumber(k, 0)?.first, k)
    }

    @Test fun typedForms() {
        assertEquals(ref("JHN", 3, 16), typed("約3:16")?.target)
        assertEquals(ref("JHN", 3, 16), typed("約翰福音 3章16節")?.target)
        assertEquals(ref("PSA", 23, 1), typed("詩23")?.target)
        assertEquals(null, typed("詩23")?.verseStart)
        assertEquals(ref("1CO", 13, 1), typed("林前十三章")?.target)
        val r = typed("約 3:16-18")!!
        assertEquals(16, r.verseStart); assertEquals(18, r.verseEnd)
        assertEquals(ref("1JN", 4, 8), typed("約一4:8")?.target)
        assertEquals(ref("JUD", 1, 6), typed("猶6")?.target)
        assertEquals(ref("JHN", 3, 16), typed("约翰福音3:16")?.target) // 簡體
        assertTrue(parser.parseTyped("約翰福音99章") is ReferenceResult.OutOfRange)
        assertNull(parser.parseTyped("上帝愛世人"))
    }

    @Test fun spokenForms() {
        assertEquals(ref("JHN", 3, 16), spoken("請翻到約翰福音第三章第十六節")?.target)
        val r = spoken("哥林多前書十三章四到七節")!!
        assertEquals(ref("1CO", 13, 4), r.target); assertEquals(7, r.verseEnd)
        assertEquals(ref("PSA", 23, 1), spoken("詩篇第二十三篇第一節")?.target)
        assertEquals(ref("1JN", 4, 8), spoken("约翰一书四章八节")?.target)
        assertEquals(ref("JUD", 1, 6), spoken("猶大書第六節")?.target)
        assertEquals(ref("JHN", 3, 1), spoken("約翰福音第三章")?.target)
        assertNull(spoken("我們今天談到約翰"))
        assertNull(spoken("三章十六節"))
        assertNull(spoken("約3章16節")) // 語音不接受單字縮寫
        assertNull(spoken("雅各有十二個兒子"))
    }

    /** 辨識常見的近音錯字（實際由 App 的辨識模型產生）。 */
    @Test fun spokenFuzzy() {
        fun chk(s: String, id: String, c: Int, v: Int?) {
            val r = spoken(s)
            assertEquals(Books.indexOf(id), r?.book, s)
            assertEquals(c, r?.chapter, s)
            assertEquals(v, r?.verseStart, s)
        }
        chk("请翻到约翰府第三章第十六节", "JHN", 3, 16)
        chk("请翻到师第二十三篇第一节", "PSA", 23, 1)
        chk("请翻道罗骂书第八张第二十八节", "ROM", 8, 28)
        chk("请翻到创世继第一章第一节", "GEN", 1, 1)
        chk("请翻到马太府因第五章第三节", "MAT", 5, 3)
        chk("请翻到比赛亚书第四十张第三十一节", "ISA", 40, 31)
        chk("约翰福音三张十六届", "JHN", 3, 16)
        chk("哥林多前书地十三章", "1CO", 13, null)
        chk("请翻到十天第二十三天第一节", "PSA", 23, 1)
        chk("请翻到罗马书第八当第二十八节", "ROM", 8, 28)
    }

    /** 容錯比對不可以在一般經文裡誤觸發（整本聖經逐節測）。 */
    @Test fun noFalseTriggerInScripture() {
        var hits = 0
        for (v in TestData.bible.verses) {
            val r = parser.findSpoken(v.text)
            if (r is ReferenceResult.Ok) { hits++; println("誤觸發：${TestData.bible.refLabel(v.ref)} ${v.text}") }
        }
        assertTrue(hits <= 3, "經文中誤觸發 $hits 次")
    }
}
