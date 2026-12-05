package tw.speakbible.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tw.speakbible.app.tts.BuiltInVoices
import tw.speakbible.app.tts.KokoroEngine
import tw.speakbible.app.voice.VoiceFinder
import tw.speakbible.core.Bible
import tw.speakbible.core.Books
import tw.speakbible.core.LocateDecision
import tw.speakbible.core.ReferenceParser
import tw.speakbible.core.ScriptureLocator
import tw.speakbible.core.TextNorm

/**
 * 在裝置上實際載入 App 內的模型：4 個內建聲音都能合成；
 * 合成的聲音交給 App 的辨識器，再交給定位，要找到約翰福音 3:16。
 */
@RunWith(AndroidJUnit4::class)
class EngineSmokeTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun builtInVoicesSynthesizeAndRoundTrip() {
        val kokoro = KokoroEngine(ctx)
        val t0 = System.currentTimeMillis()
        kokoro.ensure()
        println("SMOKE kokoro 載入 ${System.currentTimeMillis() - t0} ms")
        val text = "上帝愛世人，甚至將他的獨生子賜給他們，叫一切信他的，不致滅亡，反得永生。"
        var audio = FloatArray(0)
        for (v in BuiltInVoices.all) {
            val chunks = ArrayList<FloatArray>()
            val t1 = System.currentTimeMillis()
            kokoro.synthesize(if (v.kokoroSid == 0) text else "耶和華是我的牧者", v.kokoroSid, 1f) { chunks += it; true }
            val n = chunks.sumOf { it.size }
            println("SMOKE ${v.name} sid=${v.kokoroSid} 樣本 $n，耗時 ${System.currentTimeMillis() - t1} ms")
            assertTrue("${v.name} 沒有合成出聲音", n > kokoro.sampleRate / 2)
            if (v.kokoroSid == 0) audio = chunks.reduce { a, b -> a + b }
        }

        val rec = VoiceFinder.createRecognizer(ctx)
        val stream = rec.createStream()
        val sr = kokoro.sampleRate
        var i = 0
        while (i < audio.size) {
            val end = minOf(audio.size, i + sr / 10)
            stream.acceptWaveform(audio.copyOfRange(i, end), sr)
            while (rec.isReady(stream)) rec.decode(stream)
            i = end
        }
        stream.acceptWaveform(FloatArray(sr), sr)
        while (rec.isReady(stream)) rec.decode(stream)
        val heard = rec.getResult(stream).text
        println("SMOKE 辨識：$heard")
        assertTrue("辨識結果太短：$heard", heard.length >= 15)

        val am = ctx.assets
        val bible = am.open("bible/bible.tsv").bufferedReader().use { Bible.parse(it) }
        val norm = TextNorm.load(am.open("bible/t2s.tsv").bufferedReader(), am.open("bible/pinyin.tsv").bufferedReader())
        val locator = ScriptureLocator(bible, norm)
        val d = locator.evaluate(heard, ReferenceParser(bible, norm))
        assertTrue("定位失敗：$d", d is LocateDecision.Navigate)
        d as LocateDecision.Navigate
        assertEquals(Books.indexOf("JHN"), d.target.book)
        assertEquals(3, d.target.chapter)
        assertEquals(16, d.target.verse)
        stream.release()
        rec.release()
    }
}
