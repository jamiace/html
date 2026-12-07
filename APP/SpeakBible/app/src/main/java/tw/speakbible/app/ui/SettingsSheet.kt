package tw.speakbible.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.speakbible.app.data.LineSpacing
import tw.speakbible.app.data.ThemeMode
import tw.speakbible.app.data.UserSettings

/** 閱讀設定：字級即時預覽（16–32）、行距、外觀。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(vm: MainViewModel, s: UserSettings) {
    val c = LocalPalette.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { vm.sheet = Sheet.None },
        sheetState = state,
        containerColor = c.bg,
        scrimColor = Color.Black.copy(alpha = 0.08f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("字體大小", style = Type.ui(20, FontWeight.Bold, c.text), modifier = Modifier.weight(1f))
                Text("也可以雙指縮放經文", style = Type.ui(13, color = c.sub))
            }
            val size = vm.fontSize(s)
            Column {
                Row {
                    Text("目前大小", style = Type.ui(15, FontWeight.Medium, c.text), modifier = Modifier.weight(1f))
                    Text("${size.toInt()}", style = Type.ui(15, FontWeight.Bold, c.accent))
                }
                // 先給四個現成的大小，一按就好；下面的滑桿可以再微調
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, v) in listOf("小" to 18f, "中" to 22f, "大" to 26f, "特大" to 30f)) {
                        val sel = size == v
                        ChoiceBox(sel, { vm.setFontSize(v) }, Modifier.weight(1f), showCheck = false, contentPadding = PaddingValues(4.dp)) { fg, _ ->
                            Text((if (sel) "✓ " else "") + label, style = Type.ui(16, if (sel) FontWeight.Bold else FontWeight.Normal, fg), textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconText("A", 16, "字縮小") { vm.setFontSize(size - 1f) }
                    Slider(
                        value = size, onValueChange = { vm.setFontSize(it) }, valueRange = 16f..32f,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = "字大小" },
                        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.line.copy(alpha = 0.5f)),
                    )
                    IconText("A", 26, "字放大") { vm.setFontSize(size + 1f) }
                }
            }
            Column {
                SectionLabel("行距")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (l in LineSpacing.entries) {
                        val sel = s.lineSpacing == l
                        ChoiceBox(sel, { vm.setSpacing(l) }, Modifier.weight(1f), showCheck = false, contentPadding = PaddingValues(4.dp)) { fg, _ ->
                            Text((if (sel) "✓ " else "") + l.label, style = Type.ui(15, if (sel) FontWeight.Bold else FontWeight.Normal, fg), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            Column {
                SectionLabel("外觀")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val opts = listOf(ThemeMode.LIGHT to "淺色", ThemeMode.DARK to "深色", ThemeMode.SYSTEM to "跟隨系統")
                    for ((t, label) in opts) {
                        val sel = s.theme == t
                        ChoiceBox(sel, { vm.setTheme(t) }, Modifier.weight(1f), minHeight = 76.dp, showCheck = false, contentPadding = PaddingValues(4.dp)) { fg, _ ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                val brush = when (t) {
                                    ThemeMode.LIGHT -> Brush.linearGradient(listOf(LightPalette.bg, LightPalette.bg))
                                    ThemeMode.DARK -> Brush.linearGradient(listOf(DarkPalette.bg, DarkPalette.bg))
                                    ThemeMode.SYSTEM -> Brush.horizontalGradient(0.5f to LightPalette.bg, 0.5f to DarkPalette.bg)
                                }
                                Box(Modifier.size(34.dp, 22.dp).clip(RoundedCornerShape(6.dp)).background(brush).border(1.dp, c.line, RoundedCornerShape(6.dp)))
                                Spacer(Modifier.height(4.dp))
                                Text((if (sel) "✓ " else "") + label, style = Type.ui(15, if (sel) FontWeight.Bold else FontWeight.Normal, fg))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconText(text: String, size: Int, label: String, onClick: () -> Unit) {
    val c = LocalPalette.current
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).border(1.dp, c.line, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.ui(size, FontWeight.SemiBold, c.text).copy(fontFamily = Type.serif, fontSize = size.sp)) }
}
