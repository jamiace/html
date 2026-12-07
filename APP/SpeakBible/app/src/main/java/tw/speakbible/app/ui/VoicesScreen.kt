package tw.speakbible.app.ui

import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tw.speakbible.app.data.UserSettings
import tw.speakbible.app.tts.VoiceInfo

/** 選擇朗讀聲音：手機裡已下載、可離線的中文聲音。 */
@Composable
fun VoicesScreen(vm: MainViewModel, s: UserSettings) {
    val c = LocalPalette.current
    LaunchedEffect(Unit) { vm.loadSystemVoices() }
    DisposableEffect(Unit) { onDispose { vm.stopPreview() } }
    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("選擇朗讀聲音", onBack = { vm.back() })
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Text("使用這支手機已下載的中文聲音，不用上網。按「試聽」先聽聽看，再選一個喜歡的。", style = Type.ui(15, color = c.sub)) }
            if (vm.systemVoices.isEmpty()) {
                item {
                    Text(
                        "這支手機還沒有下載中文離線聲音。請到手機的「設定 › 系統 › 語言 › 文字轉語音」下載「中文（台灣）」語音資料。",
                        style = Type.ui(16, color = c.text),
                    )
                }
            } else {
                items(vm.systemVoices, key = { it.id }) { v -> VoiceRow(vm, v, vm.voiceFor(s).id == v.id) }
            }
        }
    }
}

@Composable
private fun VoiceRow(vm: MainViewModel, v: VoiceInfo, selected: Boolean) {
    val c = LocalPalette.current
    val shape = RoundedCornerShape(18.dp)
    val fg = if (selected) c.onAccent else c.text
    val sub = if (selected) c.onAccent.copy(alpha = 0.9f) else c.sub
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) c.accent else Color.Transparent)
            .border(if (selected) BorderStroke(3.dp, c.selBorder) else BorderStroke(1.dp, c.line), shape)
            .clickable(role = Role.RadioButton, onClickLabel = "選用${v.name}") { vm.setVoice(v) }
            .semantics { this.selected = selected }
            .padding(start = 12.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 頭像：只有確認過男女的聲音才有，沒有就不佔位置
        v.avatar?.let { res ->
            Image(
                painterResource(res), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp).clip(CircleShape).border(1.5.dp, if (selected) c.bg else c.line, CircleShape),
            )
        }
        Column(Modifier.weight(1f).padding(start = if (v.avatar != null) 12.dp else 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(v.name, style = Type.ui(18, FontWeight.Bold, fg))
            }
            Text(v.desc, style = Type.ui(14, color = sub))
        }
        if (selected) { Icon(Ico.Check, fg, 22.dp); Spacer(Modifier.width(8.dp)) }
        val playing = vm.previewing == v.id
        Row(
            Modifier
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(if (selected) c.bg else if (playing) c.accent else Color.Transparent)
                .border(if (selected || playing) 0.dp else 1.dp, c.line, RoundedCornerShape(24.dp))
                .clickable(role = Role.Button) { vm.preview(v) }
                .semantics { contentDescription = if (playing) "停止試聽${v.name}" else "試聽${v.name}" }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val col = if (selected) c.text else if (playing) c.onAccent else c.text
            Icon(if (playing) Ico.Stop else Ico.Play, col, 16.dp)
            Spacer(Modifier.width(4.dp))
            Text(if (playing) "試聽中" else "試聽", style = Type.ui(15, FontWeight.Bold, col))
        }
    }
}
