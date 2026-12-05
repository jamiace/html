package tw.speakbible.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import tw.speakbible.core.TestData.locator
import tw.speakbible.core.TestData.parser
import tw.speakbible.core.TestData.ref

class OneShotGateTest {
    @Test fun needsTwoRevisions() {
        val g = OneShotGate()
        val t1 = "神爱世人甚至将他的独生子赐给"
        val t2 = "神爱世人甚至将他的独生子赐给他们叫一切"
        assertNull(g.feed(locator.evaluate(t1, parser), t1, 0))
        assertNull(g.feed(locator.evaluate(t1, parser), t1, 500)) // 同樣文字不算新證據
        val d = g.feed(locator.evaluate(t2, parser), t2, 700)
        assertNotNull(d)
        assertEquals(ref("JHN", 3, 16), d.target)
    }

    @Test fun chapterOnlyWaitsForVerse() {
        val g = OneShotGate()
        val a = "请翻到约翰福音第三章"
        assertNull(g.feed(locator.evaluate(a, parser), a, 0))
        val b = "请翻到约翰福音第三章第十六节"
        assertNull(g.feed(locator.evaluate(b, parser), b, 200))
        val d = g.feed(locator.evaluate(b, parser), b, 600)
        assertEquals(ref("JHN", 3, 16), d?.target)
    }
}
