package tw.speakbible.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tw.speakbible.app.voice.VoiceFinder
import tw.speakbible.core.Bible
import tw.speakbible.core.Books
import tw.speakbible.core.LocateDecision
import tw.speakbible.core.OneShotGate
import tw.speakbible.core.ReferenceParser
import tw.speakbible.core.ScriptureLocator
import tw.speakbible.core.TextNorm
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 在裝置上實際載入 App 的辨識模型：一段約翰福音 3:16 的錄音逐 100ms 餵進去，
 * 依 App 相同的方式邊聽邊定位，要在唸完前找到約翰福音 3:16。
 */
@RunWith(AndroidJUnit4::class)
class EngineSmokeTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val testCtx = InstrumentationRegistry.getInstrumentation().context

    private fun wav(name: String): FloatArray {
        val bytes = testCtx.assets.open(name).use { it.readBytes() }
        val bb = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray((bytes.size - 44) / 2) { bb.short / 32768f }
    }

    @Test fun recognizeAndLocateWhileListening() {
        val am = ctx.assets
        val bible = am.open("bible/bible.tsv").bufferedReader().use { Bible.parse(it) }
        val norm = TextNorm.load(am.open("bible/t2s.tsv").bufferedReader(), am.open("bible/pinyin.tsv").bufferedReader())
        val locator = ScriptureLocator(bible, norm)
        val parser = ReferenceParser(bible, norm)

        val t0 = System.currentTimeMillis()
        val rec = VoiceFinder.createRecognizer(ctx)
        println("SMOKE 辨識模型載入 ${System.currentTimeMillis() - t0} ms")
        val stream = rec.createStream()
        val audio = wav("jhn3_16.wav")
        val gate = OneShotGate()
        var found: LocateDecision.Navigate? = null
        var foundAtMs = 0L
        var text = ""
        val hop = 1600
        var i = 0
        val t1 = System.currentTimeMillis()
        while (i < audio.size && found == null) {
            val end = minOf(audio.size, i + hop)
            stream.acceptWaveform(audio.copyOfRange(i, end), 16000)
            while (rec.isReady(stream)) rec.decode(stream)
            text = rec.getResult(stream).text
            val ms = end * 1000L / 16000
            if (ms % 200 == 0L && text.isNotBlank()) {
                gate.feed(locator.evaluate(text, parser), text, ms)?.let { found = it; foundAtMs = ms }
            }
            i = end
        }
        val took = System.currentTimeMillis() - t1
        println("SMOKE 辨識：$text；在錄音第 ${foundAtMs / 1000.0} 秒找到；處理 ${audio.size / 16000.0} 秒錄音花 $took ms")
        val d = found
        assertTrue("沒有在唸完前找到：$text", d != null)
        assertEquals(Books.indexOf("JHN"), d!!.target.book)
        assertEquals(3, d.target.chapter)
        assertEquals(16, d.target.verse)
        stream.release()
        rec.release()
    }
}
