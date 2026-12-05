package tw.speakbible.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tw.speakbible.app.R

/** 水彩底的啟動畫面（載入經文時）與首次說明頁。經文頁不放紋理。 */
@Composable
fun WatercolorBackground(content: @Composable () -> Unit) {
    val c = LocalPalette.current
    Box(Modifier.fillMaxSize().background(c.bg)) {
        Image(
            painterResource(R.drawable.watercolor_bg), contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            alpha = if (c.dark) 0.18f else 1f,
        )
        content()
    }
}

@Composable
private fun AppMark(size: Int) {
    Image(
        painterResource(R.drawable.app_icon_full), contentDescription = null,
        modifier = Modifier.size(size.dp).shadow(10.dp, RoundedCornerShape((size * 0.22f).dp)).clip(RoundedCornerShape((size * 0.22f).dp)),
    )
}

@Composable
fun LaunchScreen() {
    val c = LocalPalette.current
    WatercolorBackground {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            AppMark(132)
            Spacer(Modifier.height(24.dp))
            Text("大聲說聖經", style = Type.ui(32, FontWeight.Bold, c.text).copy(fontFamily = Type.serif))
            Spacer(Modifier.height(8.dp))
            Text("新標點和合本・繁體", style = Type.ui(16, color = c.sub))
        }
    }
}

@Composable
fun IntroScreen(onStart: () -> Unit) {
    val c = LocalPalette.current
    WatercolorBackground {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.6f))
            AppMark(112)
            Spacer(Modifier.height(20.dp))
            Text("大聲說聖經", style = Type.ui(30, FontWeight.Bold, c.text).copy(fontFamily = Type.serif))
            Spacer(Modifier.height(28.dp))
            Column(Modifier.widthIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Point(Ico.Mic, "大聲說", "唸出一段經文，或跟著牧師複誦，就會自動翻到那一章那一節。")
                Point(Ico.Speaker, "大聲讀", "App 可以把經文唸給你聽，一章一章接下去。")
                Point(Ico.Check, "不用上網", "經文、搜尋和語音都在手機裡處理，不會錄音或上傳。")
            }
            Spacer(Modifier.weight(1f))
            PrimaryPill("開始閱讀", onStart, modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp), height = 56.dp)
        }
    }
}

@Composable
private fun Point(ico: Ico, title: String, body: String) {
    val c = LocalPalette.current
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(c.accent), contentAlignment = Alignment.Center) {
            Icon(ico, c.onAccent, 22.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.ui(19, FontWeight.Bold, c.text))
            Text(body, style = Type.ui(16, color = c.text.copy(alpha = 0.92f)))
        }
    }
}
