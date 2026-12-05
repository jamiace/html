package tw.speakbible.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tw.speakbible.core.Bible
import tw.speakbible.core.Books

/** 閱讀器底部：上一章／語音尋經／朗讀經文／下一章。 */
@Composable
fun Dock(vm: MainViewModel, bible: Bible) {
    val c = LocalPalette.current
    val ctx = LocalContext.current
    val ch = vm.chapter ?: return
    Column(Modifier.fillMaxWidth().background(c.bg)) {
        HDivider()
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val prev = bible.previousChapter(ch)
            val next = bible.nextChapter(ch)
            ChapterArrow(Ico.ChevronLeft, "上一章", prev?.let { "上一章：${Books.all[it.book].name} ${it.chapter}" }) { vm.previousChapter() }
            PrimaryPill("語音尋經", { Toast.makeText(ctx, "語音尋經會在下一版加入", Toast.LENGTH_SHORT).show() }, Modifier.weight(1f), ico = Ico.Mic)
            OutlinePill("朗讀經文", { Toast.makeText(ctx, "朗讀經文會在下一版加入", Toast.LENGTH_SHORT).show() }, Modifier.weight(1f), ico = Ico.Speaker)
            ChapterArrow(Ico.ChevronRight, "下一章", next?.let { "下一章：${Books.all[it.book].name} ${it.chapter}" }) { vm.nextChapter() }
        }
    }
}

@Composable
private fun ChapterArrow(ico: Ico, label: String, a11y: String?, onClick: () -> Unit) {
    val c = LocalPalette.current
    val enabled = a11y != null
    Column(
        Modifier
            .width(52.dp)
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = a11y ?: "沒有$label" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(ico, if (enabled) c.text else c.line, 24.dp)
        Text(label, style = Type.ui(12, color = if (enabled) c.sub else c.line))
    }
}
