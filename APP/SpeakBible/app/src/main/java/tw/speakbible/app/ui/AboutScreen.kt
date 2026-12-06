package tw.speakbible.app.ui

import android.app.Activity
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import tw.speakbible.app.billing.Donations
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.speakbible.app.BuildConfig

@Composable
fun AboutScreen(vm: MainViewModel) {
    val c = LocalPalette.current
    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("關於、經文來源與授權", onBack = { vm.back() })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppMark(112)
                Text("大聲說聖經", style = Type.ui(26, FontWeight.Bold, c.text).copy(fontFamily = Type.serif), modifier = Modifier.padding(top = 16.dp))
                Text("SpeechBible", style = Type.ui(17, FontWeight.Medium, c.sub), modifier = Modifier.padding(top = 2.dp))
                Text("版本 ${BuildConfig.VERSION_NAME}", style = Type.ui(16, color = c.sub), modifier = Modifier.padding(top = 2.dp))
            }
            // 開發故事：作者原文，只排版不改字
            Column(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(18.dp)).background(c.surface).padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Text("開發故事", style = Type.ui(20, FontWeight.Bold, c.accent), modifier = Modifier.padding(bottom = 8.dp))
                // 空字串＝段落間空一行；其餘逐字照作者定稿
                for (line in listOf(
                    "2011 年 12 月 5 日，我寫下了這個 App 的企劃。",
                    "",
                    "2026 年 12 月 5 日，在沒有任何告知與提醒的情況下，我突發奇想，開始開發這個 App。",
                    "",
                    "直到隔天翻閱當年的企劃書，才發現，竟然是整整十五年後的同一天。",
                    "",
                    "也許是巧合，",
                    "也許是突然想到，",
                    "也許，是神在說話。",
                    "",
                    "《大聲說聖經》是一個能夠讓每個人都輕鬆查閱神說過的話語的電子聖經。",
                    "",
                    "我想，這份巧合如果能發生在更多人身上，那就太好了。",
                )) {
                    if (line.isEmpty()) Spacer(Modifier.height(14.dp))
                    else Text(line, style = Type.ui(19, color = c.text).copy(fontFamily = Type.serif, lineHeight = 32.sp))
                }
                Text(
                    "—— Jami ACE", style = Type.ui(18, FontWeight.Medium, c.sub).copy(fontFamily = Type.serif),
                    textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
            }
            DonateCard()
            P("離線的繁體中文聖經。閱讀、搜尋、語音尋經與朗讀都在手機上處理，不需要網路，也不錄音或上傳。")
            H("經文")
            P("新標點和合本（繁體，上帝版），來源 eBible.org cmn-cu89t，來源頁標示為 Public Domain（公共領域）。經文逐字取自來源檔，不經 AI 生成或改寫。")
            H("語音辨識")
            P("sherpa-onnx（Apache-2.0）與 streaming Zipformer 中文模型（Apache-2.0），全部在手機上執行。")
            H("朗讀聲音")
            P("使用手機已下載的離線中文聲音（Android 文字轉語音）。聲音名稱為 App 內的稱呼。")
            H("其他")
            P("繁簡對照：OpenCC（Apache-2.0）。拼音字表：pypinyin（MIT）。介面：Jetpack Compose（Apache-2.0）。")
        }
    }
}

@Composable
private fun H(t: String) {
    val c = LocalPalette.current
    Text(t, style = Type.ui(18, FontWeight.Bold, c.text), modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}

@Composable
private fun P(t: String) {
    val c = LocalPalette.current
    Text(t, style = Type.ui(16, color = c.text))
}

/** 贊助：App 免費、沒有廣告，想支持的人可以贊助 50 或 100 元（Google Play 付款）。 */
@Composable
private fun DonateCard() {
    val c = LocalPalette.current
    val ctx = LocalContext.current
    val donations = (ctx.applicationContext as tw.speakbible.app.SpeakBibleApp).donations
    val state by donations.state.collectAsState()
    val message by donations.message.collectAsState()
    LaunchedEffect(Unit) { donations.load() }
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, c.line, RoundedCornerShape(18.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text("贊助", style = Type.ui(20, FontWeight.Bold, c.accent))
        Text(
            "這個 App 免費、沒有廣告。如果它對你有幫助，歡迎贊助。",
            style = Type.ui(17, color = c.text), modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        )
        when (val st = state) {
            is Donations.State.Ready -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (item in st.items) PrimaryPill(
                    "贊助 ${item.price}", { (ctx as? Activity)?.let { donations.buy(it, item.id) } },
                    Modifier.weight(1f), height = 56.dp,
                )
            }
            Donations.State.Loading -> Text("讀取中…", style = Type.ui(16, color = c.sub))
            Donations.State.Unavailable -> Text("從 Google Play 安裝的版本才能贊助。", style = Type.ui(16, color = c.sub))
        }
    }
    message?.let { m ->
        AlertDialog(
            onDismissRequest = donations::clearMessage,
            containerColor = c.bg,
            title = {
                Text(
                    when (m) { Donations.Message.Thanks -> "謝謝你的贊助！"; Donations.Message.Pending -> "付款處理中"; Donations.Message.Failed -> "贊助沒有完成" },
                    style = Type.ui(21, FontWeight.Bold, c.text),
                )
            },
            text = {
                Text(
                    when (m) {
                        Donations.Message.Thanks -> "願神祝福你。"
                        Donations.Message.Pending -> "付款完成後就會生效，不用再按一次。"
                        Donations.Message.Failed -> "可以稍後再試一次。"
                    },
                    style = Type.ui(18, color = c.text),
                )
            },
            confirmButton = { TextButton(onClick = donations::clearMessage) { Text("好", style = Type.ui(18, FontWeight.Bold, c.accent)) } },
        )
    }
}
