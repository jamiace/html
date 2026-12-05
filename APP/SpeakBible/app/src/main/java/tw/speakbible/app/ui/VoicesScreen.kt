package tw.speakbible.app.ui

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
import androidx.compose.material3.Text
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
import tw.speakbible.app.tts.BuiltInVoices
import tw.speakbible.app.tts.VoiceInfo

/** 選擇朗讀聲音：App 內建 4 個，加上手機裡已下載、可離線的中文聲音。 */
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
            item { Text("都不用上網。按「試聽」先聽聽看，再選一個喜歡的。", style = Type.ui(15, color = c.sub)) }
            item { Text("App 內建聲音", style = Type.ui(15, FontWeight.Bold, c.text), modifier = Modifier.padding(top = 4.dp)) }
            items(BuiltInVoices.all, key = { it.id }) { v -> VoiceRow(vm, v, s.voiceId == v.id) }
            item { Text("這支手機的聲音（只列出可離線的）", style = Type.ui(15, FontWeight.Bold, c.text), modifier = Modifier.padding(top = 10.dp)) }
            if (vm.systemVoices.isEmpty()) {
                item {
                    Text(
                        "這支手機沒有已下載的中文離線聲音。可以到手機的「設定 › 文字轉語音」下載中文語音資料，或直接使用上面的內建聲音。",
                        style = Type.ui(15, color = c.sub),
                    )
                }
            } else {
                items(vm.systemVoices, key = { it.id }) { v -> VoiceRow(vm, v, s.voiceId == v.id) }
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
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (selected) c.bg else c.surface),
            contentAlignment = Alignment.Center,
        ) { Text(v.name.take(1), style = Type.ui(20, FontWeight.Bold, c.text)) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(v.name, style = Type.ui(18, FontWeight.Bold, fg))
                if (v.recommended) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "推薦", style = Type.ui(12, FontWeight.Bold, fg),
                        modifier = Modifier.border(1.dp, fg, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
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
