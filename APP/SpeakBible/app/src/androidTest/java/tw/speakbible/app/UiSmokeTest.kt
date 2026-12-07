package tw.speakbible.app

import android.Manifest
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import tw.speakbible.app.tts.ReadState
import tw.speakbible.app.voice.VoiceState

/** 從首次開啟一路點到朗讀、暫停、語音尋經，確認不會閃退、狀態正確。 */
@RunWith(AndroidJUnit4::class)
class UiSmokeTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(
            if (android.os.Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
            else GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO),
        )
        .around(compose)

    private fun waitText(t: String, ms: Long = 30_000) =
        compose.waitUntil(ms) {
            // 模擬器剛開 App 時畫面可能還沒掛上，先當作「還沒出現」繼續等
            runCatching { compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
        }

    private fun sh(cmd: String) {
        val fd = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
    }

    /**
     * 存一張整個螢幕的截圖（含底部面板），CI 會拉回來給人看。
     * 用 shell 的 screencap 存到 /sdcard/Download：測試跑完 App 會被移除，App 自己的資料夾留不住。
     */
    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(600)
        sh("screencap -p /sdcard/Download/speakbible-shots/$name.png")
        println("SMOKE 截圖 $name")
    }

    private fun scrollTo(i: Int) = compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToIndex(i)

    @Test fun readAloudAndVoiceFind() {
        val app = compose.activity.application as SpeakBibleApp
        sh("mkdir -p /sdcard/Download/speakbible-shots")
        // 首次開啟：說明頁
        waitText("說話找經文", 60_000)
        shot("01_intro")
        compose.onNodeWithText("下一步").performClick()
        waitText("朗讀給你聽")
        compose.onNodeWithText("下一步").performClick()
        waitText("標記與分享")
        compose.onNodeWithText("開始閱讀").performClick()
        waitText("語音尋經")
        shot("02_reader")
        // 字體大小面板（看窄螢幕排版），看完按返回關掉
        compose.onNodeWithContentDescription("字體大小", substring = true).performClick()
        waitText("特大")
        shot("02b_fontsize")
        sh("input keyevent 4")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("特大").fetchSemanticsNodes().isEmpty() }

        // 朗讀：從畫面上第一節開始（捲到第 5 節在最上面）
        scrollTo(5)
        compose.waitForIdle()
        compose.onNodeWithText("朗讀經文").performClick()
        compose.waitUntil(180_000) {
            val s = app.readAloud.state.value
            (s is ReadState.Active && !s.preparing) || s is ReadState.Failed
        }
        val st = app.readAloud.state.value
        assertTrue("朗讀沒有開始：$st", st is ReadState.Active)
        println("SMOKE 朗讀中：$st")
        assertTrue("應從畫面上第一節（5）開始：$st", (st as ReadState.Active).ref.verse == 5)
        waitText("正在朗讀", 60_000)
        shot("03_reading")

        // 朗讀中按麥克風：朗讀暫停、開始聆聽
        compose.onNodeWithContentDescription("暫停朗讀並語音尋經").performClick()
        compose.waitUntil(60_000) {
            val v = app.voice.state.value
            v is VoiceState.Listening || v is VoiceState.Failed
        }
        val rs = app.readAloud.state.value
        assertTrue("朗讀應該暫停：$rs", rs is ReadState.Active && rs.paused)
        println("SMOKE 語音狀態：${app.voice.state.value}")
        Thread.sleep(1500)
        shot("04_listening")
        if (app.voice.state.value is VoiceState.Listening) {
            compose.onNodeWithText("停止").performClick()
            compose.waitUntil(10_000) { app.voice.state.value is VoiceState.Idle }
        } else {
            compose.onNodeWithContentDescription("關閉").performClick()
        }

        // 繼續、再停止
        compose.waitUntil(10_000) { compose.onAllNodesWithText("已暫停", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("繼續朗讀").performClick()
        compose.waitUntil(60_000) { (app.readAloud.state.value as? ReadState.Active)?.paused == false }
        // 連續暫停／繼續幾次（曾經卡住過）
        repeat(4) {
            Thread.sleep(1500)
            compose.onNodeWithContentDescription("暫停朗讀").performClick()
            compose.waitUntil(10_000) { (app.readAloud.state.value as? ReadState.Active)?.paused == true }
            compose.onNodeWithContentDescription("繼續朗讀").performClick()
            compose.waitUntil(30_000) { (app.readAloud.state.value as? ReadState.Active)?.paused == false }
        }
        // 跳到下一節
        val before = (app.readAloud.state.value as ReadState.Active).index
        compose.onNodeWithContentDescription("下一節").performClick()
        compose.waitUntil(30_000) { ((app.readAloud.state.value as? ReadState.Active)?.index ?: 0) > before }
        compose.onNodeWithContentDescription("停止朗讀").performClick()
        compose.waitUntil(10_000) { app.readAloud.state.value is ReadState.Idle }

        // 選聲音畫面
        compose.onNodeWithContentDescription("更多").performClick()
        waitText("我的標記")
        shot("04b_menu")
        compose.onNodeWithText("選擇朗讀聲音").performClick()
        waitText("不用上網")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("試聽").fetchSemanticsNodes().isNotEmpty() }
        println("SMOKE 手機聲音：" + compose.onAllNodesWithText("聲").fetchSemanticsNodes().size)
        shot("05_voices")
        compose.onNodeWithContentDescription("返回").performClick()

        // 點經節選取 → 標記 → 分享面板 → 剪貼簿
        waitText("語音尋經")
        scrollTo(0)
        compose.onAllNodesWithText("起初", substring = true).onFirst().performClick()
        waitText("已選取")
        shot("06_selection")
        compose.onNodeWithContentDescription("標記黃色").performClick()
        compose.waitUntil(10_000) { app.settings.let { kotlinx.coroutines.runBlocking { it.highlights.first() } }.isNotEmpty() }
        compose.onAllNodesWithText("起初", substring = true).onFirst().performClick()
        waitText("已選取")
        shot("07_selection_marked")
        compose.onNodeWithText("分享").performClick()
        waitText("IG")
        shot("08_share")
        compose.onNodeWithText("剪貼簿").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("語音尋經").fetchSemanticsNodes().isNotEmpty() }
        val clip = (compose.activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip
        val copied = clip?.getItemAt(0)?.text?.toString().orEmpty()
        println("SMOKE 複製：$copied")
        assertTrue("複製內容不對：$copied", copied.contains("起初") && copied.contains("創世記 1:1"))

        // 選兩段（第 3、2 節）按「朗讀」→ 從最前面的第 2 節開始
        compose.onAllNodesWithText("上帝說：「要有光", substring = true).onFirst().performClick()
        compose.onAllNodesWithText("地是空虛混沌", substring = true).onFirst().performClick()
        waitText("創世記 1:2-3")
        compose.onNodeWithText("朗讀").performClick()
        compose.waitUntil(60_000) { app.readAloud.state.value is ReadState.Active }
        val st2 = app.readAloud.state.value as ReadState.Active
        println("SMOKE 選取後朗讀：$st2")
        assertTrue("應從選取最前面的第 2 節開始：$st2", st2.ref.verse == 2)
        compose.waitUntil(60_000) { (app.readAloud.state.value as? ReadState.Active)?.preparing == false }
        compose.onNodeWithContentDescription("停止朗讀").performClick()
        compose.waitUntil(10_000) { app.readAloud.state.value is ReadState.Idle }

        // 我的標記：剛才標的創世記 1:1 在清單裡，點了回到閱讀
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("我的標記").performClick()
        waitText("創世記 1:1")
        shot("10_marks")
        compose.onNodeWithText("創世記 1:1").performClick()
        waitText("語音尋經")

        // 關於頁：開發故事下面是贊助區塊
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("關於、經文來源與授權").performClick()
        waitText("開發故事")
        shot("11_about")
        compose.onNodeWithText("一份鼓勵").performScrollTo()
        compose.waitForIdle()
        shot("12_donate")
        compose.onNodeWithText("願您平安喜樂。").performScrollTo()
        compose.waitForIdle()
        shot("12b_donate_bottom")
        compose.onNodeWithContentDescription("ACE Highlander").performScrollTo()
        compose.waitForIdle()
        shot("13_about_bottom")
        compose.onNodeWithContentDescription("返回").performClick()
        waitText("語音尋經")

        // 語音找到經文之後：提示列出現，但兩顆主按鈕還在，可以馬上再找
        val jhn = tw.speakbible.core.Books.indexOf("JHN")
        val t = tw.speakbible.core.VerseRef(jhn, 3, 16)
        app.voice.choose(VoiceState.Option(t, t))
        waitText("約翰福音 3:16")
        waitText("撤銷")
        shot("09_found")
        compose.onNodeWithText("語音尋經").performClick()
        compose.waitUntil(30_000) { app.voice.state.value.let { it is VoiceState.Listening || it is VoiceState.Failed } }
        println("SMOKE 找到後立刻再找：${app.voice.state.value}")
        assertTrue("找到後應能馬上再聆聽", app.voice.state.value is VoiceState.Listening)
        compose.onNodeWithText("停止").performClick()
        compose.waitUntil(10_000) { app.voice.state.value is VoiceState.Idle }

        // 分享多節：經文前面沒有節號，章節只在最後
        val multi = tw.speakbible.app.ui.ShareVerses.text(app.repo.loaded.value!!.bible.verses.subList(0, 3))
        println("SMOKE 分享文字：$multi")
        assertTrue("經文裡不該有節號：$multi", !multi.substringBefore("——").any { it.isDigit() } && multi.endsWith("——創世記 1:1-3（和合本）"))

        // 經文圖卡
        val vs = listOf(compose.activity.let { (it.application as SpeakBibleApp).repo.loaded.value!!.bible.verses[0] })
        val uri = tw.speakbible.app.ui.ShareVerses.cardUri(compose.activity, vs)
        val size = compose.activity.contentResolver.openInputStream(uri)!!.use { it.readBytes().size }
        println("SMOKE 圖卡 $uri $size bytes")
        assertTrue(size > 50_000)
    }
}
