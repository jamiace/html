package tw.speakbible.app.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.speakbible.app.SpeakBibleApp
import tw.speakbible.app.billing.Donations

/**
 * 贊助區塊（依作者的設計圖），放在「關於」頁的開發故事下面：溫暖的米色與棕金色，文字置中。
 * App 免費、沒有廣告；贊助完全自願，不解鎖任何功能。
 */
@Composable
fun DonateSection() {
    val c = LocalPalette.current
    val ctx = LocalContext.current
    val donations = (ctx.applicationContext as SpeakBibleApp).donations
    val state by donations.state.collectAsState()
    val message by donations.message.collectAsState()
    var notFromPlay by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { donations.load() }

    // 這一區專用的棕金色（淺色／深色各一組，文字對比足夠）
    val gold = if (c.dark) Color(0xFFE4C891) else Color(0xFF7A5A32)
    val goldSoft = if (c.dark) Color(0xFF4A4233) else Color(0xFFE8DEC8)
    val cardBg = if (c.dark) Color(0xFF383630) else Color(0xFFFFFBF3)
    val cardLine = if (c.dark) Color(0xFF9C8A66) else Color(0xFFC9B595)
    val bg = if (c.dark) Brush.verticalGradient(listOf(Color(0xFF33332D), Color(0xFF2E2D28)))
    else Brush.verticalGradient(listOf(Color(0xFFFAF6EE), Color(0xFFF1E9DC)))

    val prices = (state as? Donations.State.Ready)?.items?.associate { it.id to it.price }.orEmpty()
    val onPick: (String) -> Unit = { id ->
        if (state is Donations.State.Ready && prices.containsKey(id)) (ctx as? Activity)?.let { donations.buy(it, id) }
        else notFromPlay = true
    }

    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp).clip(RoundedCornerShape(22.dp)).background(bg)
            .border(1.dp, cardLine.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(goldSoft), contentAlignment = Alignment.Center) {
            Icon(Ico.BookCross, gold, 54.dp)
        }
        Spacer(Modifier.height(14.dp))
        Text("支持大聲說聖經", style = Type.ui(28, FontWeight.Bold, c.text).copy(fontFamily = Type.serif), textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text("讓神的話語，離每個人更近一些。", style = Type.ui(17, color = gold), textAlign = TextAlign.Center)
        Rule(cardLine)
        Text("所有經文與功能皆免費開放", style = Type.ui(19, FontWeight.Bold, c.text), textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            "如果您喜歡這個作品，也願意支持未來的開發與維護，歡迎給予一份小小的鼓勵。",
            style = Type.ui(17, color = c.sub).copy(lineHeight = 28.sp), textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp),
        )
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth().widthIn(max = 460.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DonateTile(Ico.Coffee, "一份鼓勵", prices["donate_50"] ?: "NT$50", gold, cardBg, cardLine, Modifier.weight(1f)) { onPick("donate_50") }
            DonateTile(Ico.Heart, "一份支持", prices["donate_100"] ?: "NT$100", gold, cardBg, cardLine, Modifier.weight(1f)) { onPick("donate_100") }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "贊助完全自願，不影響任何功能的使用。\n不贊助，也能完整使用本 App。",
            style = Type.ui(15, color = c.sub).copy(lineHeight = 25.sp), textAlign = TextAlign.Center,
        )
        Rule(cardLine)
        Text("無論是否贊助，都謝謝您的使用。", style = Type.ui(16, color = c.text), textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("願您平安喜樂。", style = Type.ui(21, FontWeight.Bold, gold).copy(fontFamily = Type.serif), textAlign = TextAlign.Center)
    }

    if (notFromPlay) Notice("目前還不能贊助", if (state is Donations.State.Loading) "正在連線到 Google Play，請稍等一下再試。" else "從 Google Play 安裝的版本才能贊助。謝謝您的心意。") { notFromPlay = false }
    message?.let { m ->
        when (m) {
            Donations.Message.Thanks -> Notice("謝謝您的贊助！", "願您平安喜樂。", donations::clearMessage)
            Donations.Message.Pending -> Notice("付款處理中", "付款完成後就會生效，不用再按一次。", donations::clearMessage)
            Donations.Message.Failed -> Notice("贊助沒有完成", "可以稍後再試一次。", donations::clearMessage)
        }
    }
}

@Composable
private fun Rule(color: Color) {
    Box(Modifier.padding(vertical = 20.dp).fillMaxWidth(0.68f).height(1.dp).background(color.copy(alpha = 0.6f)))
}

@Composable
private fun DonateTile(ico: Ico, title: String, price: String, gold: Color, bg: Color, line: Color, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalPalette.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.clip(shape).background(bg).border(1.5.dp, line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$title，$price，一次性贊助" }
            .padding(vertical = 16.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(ico, gold, 38.dp)
        Spacer(Modifier.height(8.dp))
        Text(title, style = Type.ui(18, FontWeight.Bold, c.text), maxLines = 1)
        Spacer(Modifier.height(10.dp))
        Text(price, style = Type.ui(26, FontWeight.Black, gold), maxLines = 1, softWrap = false)
        Text("一次性贊助", style = Type.ui(13, color = c.sub), maxLines = 1)
    }
}

@Composable
private fun Notice(title: String, body: String, onClose: () -> Unit) {
    val c = LocalPalette.current
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = c.bg,
        title = { Text(title, style = Type.ui(21, FontWeight.Bold, c.text)) },
        text = { Text(body, style = Type.ui(18, color = c.text)) },
        confirmButton = { TextButton(onClick = onClose) { Text("好", style = Type.ui(18, FontWeight.Bold, c.accent)) } },
    )
}
