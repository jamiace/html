package tw.speakbible.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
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

/** 第一次使用的三步教學：一頁一件事，字大、按鈕大。之後可從選單「使用教學」再看。 */
@Composable
fun IntroScreen(onStart: () -> Unit) {
    val c = LocalPalette.current
    val steps = listOf(
        Triple(Ico.Mic, "說話找經文", "按「語音尋經」，唸一段經文，\n或說「約翰福音三章十六節」，\n就會翻到那裡。"),
        Triple(Ico.Speaker, "朗讀給你聽", "按「朗讀經文」，\n從畫面上第一節開始唸。\n可以暫停，也可以換聲音。"),
        Triple(Ico.Share, "標記與分享", "點一下經節，\n可以標記顏色、複製，\n或分享到 LINE。"),
    )
    var i by rememberSaveable { mutableIntStateOf(0) }
    val (ico, title, body) = steps[i]
    androidx.activity.compose.BackHandler(enabled = i > 0) { i-- }
    WatercolorBackground {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("大聲說聖經", style = Type.ui(18, FontWeight.Bold, c.text).copy(fontFamily = Type.serif))
                Spacer(Modifier.weight(1f))
                if (i < steps.lastIndex) Text(
                    "略過", style = Type.ui(17, FontWeight.Medium, c.sub),
                    modifier = Modifier.clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onStart).padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
            Spacer(Modifier.weight(0.7f))
            Box(Modifier.size(120.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
                Icon(ico, c.onAccent, 56.dp)
            }
            Spacer(Modifier.height(28.dp))
            Text("第 ${i + 1} 步，共 3 步", style = Type.ui(16, FontWeight.Medium, c.sub))
            Spacer(Modifier.height(6.dp))
            Text(title, style = Type.ui(30, FontWeight.Bold, c.text), textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Text(body, style = Type.ui(20, color = c.text).copy(lineHeight = 32.sp), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 460.dp))
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 20.dp)) {
                for (k in steps.indices) Box(
                    Modifier.height(10.dp).width(if (k == i) 28.dp else 10.dp).clip(CircleShape).background(if (k == i) c.accent else c.line.copy(alpha = 0.5f)),
                )
            }
            PrimaryPill(
                if (i < steps.lastIndex) "下一步" else "開始閱讀",
                { if (i < steps.lastIndex) i++ else onStart() },
                modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp), height = 60.dp,
            )
        }
    }
}
