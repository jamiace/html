package tw.speakbible.app

import android.Manifest
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        compose.waitUntil(ms) { compose.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun readAloudAndVoiceFind() {
        val app = compose.activity.application as SpeakBibleApp
        // 首次開啟：說明頁
        waitText("開始閱讀", 60_000)
        compose.onNodeWithText("開始閱讀").performClick()
        waitText("語音尋經")

        // 朗讀：打開設定、開始
        compose.onNodeWithText("朗讀經文").performClick()
        waitText("開始朗讀")
        compose.onNodeWithText("開始朗讀").performClick()
        compose.waitUntil(180_000) {
            val s = app.readAloud.state.value
            (s is ReadState.Active && !s.preparing) || s is ReadState.Failed
        }
        val st = app.readAloud.state.value
        assertTrue("朗讀沒有開始：$st", st is ReadState.Active)
        waitText("正在朗讀", 60_000)
        println("SMOKE 朗讀中：$st")

        // 朗讀中按麥克風：朗讀暫停、開始聆聽
        compose.onNodeWithContentDescription("暫停朗讀並語音尋經").performClick()
        compose.waitUntil(60_000) {
            val v = app.voice.state.value
            v is VoiceState.Listening || v is VoiceState.Failed
        }
        val rs = app.readAloud.state.value
        assertTrue("朗讀應該暫停：$rs", rs is ReadState.Active && rs.paused)
        println("SMOKE 語音狀態：${app.voice.state.value}")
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
        compose.onNodeWithText("選擇朗讀聲音").performClick()
        waitText("App 內建聲音")
        compose.onNode(hasText("雅婷")).performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("推薦").fetchSemanticsNodes().isNotEmpty() }
    }
}
