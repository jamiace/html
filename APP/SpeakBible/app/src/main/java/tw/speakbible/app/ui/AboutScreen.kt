package tw.speakbible.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.LineBreak
import tw.speakbible.app.R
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
            DonateSection()
            // 來源與授權：一列一項，左邊項目、右邊內容，每行都短，不會斷出孤字
            Text("經文來源與授權", style = Type.ui(18, FontWeight.Bold, c.text), modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            Credit("經文", "新標點和合本（上帝版）", "eBible.org・公共領域")
            Credit("語音辨識", "sherpa-onnx・Zipformer", "Apache-2.0")
            Credit("朗讀", "手機內建的中文語音", null)
            Credit("其他", "OpenCC・pypinyin・Compose", "Apache-2.0・MIT")
            Text(
                "語音在手機上辨識，不錄音、不上傳。",
                style = Type.ui(15, color = c.sub).copy(lineBreak = LineBreak.Heading), modifier = Modifier.padding(top = 10.dp),
            )

            // 開發公司
            Column(
                Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // logo 是銀色與紅色，放在深色底上才清楚（淺色、深色主題都一樣）
                Box(
                    Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF121316)).padding(horizontal = 28.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painterResource(R.drawable.ace_highlander), contentDescription = "ACE Highlander",
                        modifier = Modifier.width(200.dp), contentScale = ContentScale.FillWidth,
                    )
                }
                Text("© 2026 ACE Highlander", style = Type.ui(15, color = c.sub), modifier = Modifier.padding(top = 12.dp))
            }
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

@Composable
private fun Credit(label: String, main: String, sub: String?) {
    val c = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = Type.ui(15, FontWeight.Medium, c.sub), modifier = Modifier.width(76.dp).padding(top = 1.dp))
        Column(Modifier.weight(1f)) {
            Text(main, style = Type.ui(16, color = c.text))
            if (sub != null) Text(sub, style = Type.ui(14, color = c.sub))
        }
    }
}
