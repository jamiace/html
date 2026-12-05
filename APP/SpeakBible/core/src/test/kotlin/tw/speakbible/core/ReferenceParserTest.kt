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
}
