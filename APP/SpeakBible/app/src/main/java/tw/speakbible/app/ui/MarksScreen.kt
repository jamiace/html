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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tw.speakbible.core.Bible

/** 我的標記：所有標記過的經文，依聖經順序排列，可以只看某一個顏色。點一下就翻到那一節。 */
@Composable
fun MarksScreen(vm: MainViewModel, bible: Bible) {
    val c = LocalPalette.current
    val highlights by vm.highlights.collectAsState()
    var filter by rememberSaveable { mutableStateOf(-1) } // -1：全部
    val all = remember(highlights) {
        highlights.entries.mapNotNull { (ref, color) -> bible.indexOf(ref)?.let { bible.verses[it] to color } }.sortedBy { it.first.index }
    }
    val shown = if (filter < 0) all else all.filter { it.second == filter }
    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("我的標記", onBack = { vm.back() })
        if (all.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(88.dp).clip(CircleShape).background(c.surface), contentAlignment = Alignment.Center) { Icon(Ico.Highlighter, c.sub, 40.dp) }
                Spacer(Modifier.height(20.dp))
                Text("還沒有標記", style = Type.ui(22, FontWeight.Bold, c.text))
                Spacer(Modifier.height(8.dp))
                Text("讀經時點一下經節，再選一個顏色，\n標記過的經文就會收在這裡。", style = Type.ui(17, color = c.sub), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            return@Column
        }
        // 顏色篩選：全部＋四色（只顯示圓點和數量，少字）
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(selected = filter < 0, a11y = "全部標記，${all.size} 節", onClick = { filter = -1 }, modifier = Modifier.weight(1.25f)) { fg ->
                Text("全部 ${all.size}", style = Type.ui(16, FontWeight.Bold, fg), maxLines = 1, softWrap = false)
            }
            for (i in 0..3) {
                val n = all.count { it.second == i }
                FilterChip(selected = filter == i, a11y = "${HighlightNames[i]}色，$n 節", onClick = { filter = i }, modifier = Modifier.weight(1f)) { fg ->
                    Box(Modifier.size(20.dp).clip(CircleShape).background(highlightColor(c, i)).border(1.dp, c.line, CircleShape))
                    Spacer(Modifier.width(5.dp))
                    Text("$n", style = Type.ui(16, FontWeight.Bold, fg), maxLines = 1)
                }
            }
        }
        HDivider()
        if (shown.isEmpty()) {
            Text("這個顏色還沒有標記。", style = Type.ui(17, color = c.sub), modifier = Modifier.padding(24.dp))
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shown, key = { it.first.index }) { (v, color) ->
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(highlightColor(c, color))
                        .clickable(role = Role.Button, onClickLabel = "翻到這一節") { vm.goTo(v.ref) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(bible.refLabel(v.ref), style = Type.ui(17, FontWeight.Bold, c.text), modifier = Modifier.weight(1f))
                        Icon(Ico.ChevronRight, c.sub, 20.dp)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(v.text, style = Type.scripture(20f, 1.5f, c.text), maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun FilterChip(selected: Boolean, a11y: String, onClick: () -> Unit, modifier: Modifier, content: @Composable (fg: androidx.compose.ui.graphics.Color) -> Unit) {
    val c = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier.height(48.dp).clip(shape)
            .background(if (selected) c.accent else c.bg)
            .border(if (selected) 0.dp else 1.dp, if (selected) androidx.compose.ui.graphics.Color.Transparent else c.line, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected; contentDescription = a11y },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) { content(if (selected) c.onAccent else c.text) }
}
