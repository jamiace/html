package tw.speakbible.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import tw.speakbible.app.data.ReadRange
import tw.speakbible.app.data.UserSettings
import tw.speakbible.app.tts.ReadState
import tw.speakbible.core.Bible
import tw.speakbible.core.Books

/** 朗讀經文：從哪裡開始、讀到哪裡、語速、聲音。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadAloudSheet(vm: MainViewModel, bible: Bible, s: UserSettings) {
    val c = LocalPalette.current
    val ctx = LocalContext.current
    val readState by vm.readAloud.state.collectAsState()
    val active = readState as? ReadState.Active
    val from = active?.ref ?: vm.readStart() ?: return
    var range by remember { mutableStateOf(active?.range ?: s.readRange) }
    var speed by remember { mutableFloatStateOf(s.ttsSpeed) }
    val book = Books.all[from.book]
    val unit = if (book.id == "PSA") "篇" else "章"
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { vm.sheet = Sheet.None },
        sheetState = state,
        containerColor = c.bg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text("朗讀經文", style = Type.ui(21, FontWeight.Bold, c.text))
                Text(
                    "從${book.name} ${from.chapter}:${from.verse} 開始，朗讀到哪裡？",
                    style = Type.ui(15, color = c.sub),
                )
            }
            val lastVerse = bible.maxVerse(from.book, from.chapter)
            val opts = listOf(
                ReadRange.CHAPTER to "${book.name} ${from.chapter}:${from.verse} – ${from.chapter}:$lastVerse",
                ReadRange.BOOK to "${book.name}讀完才停，換$unit 自動接續",
                ReadRange.CONTINUOUS to "讀完本卷接著下一卷，直到你按停止",
            )
            for ((r, sub) in opts) {
                val sel = range == r
                ChoiceBox(sel, { range = r }, Modifier.fillMaxWidth(), minHeight = 64.dp, shape = RoundedCornerShape(16.dp)) { fg, sc ->
                    Radio(sel, fg)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = Type.ui(17, FontWeight.Bold, fg))
                        Text(sub, style = Type.ui(14, color = sc))
                    }
                }
            }
            Column {
                SectionLabel("語速")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (sp in listOf(0.8f, 1.0f, 1.2f, 1.5f)) {
                        val sel = speed == sp
                        ChoiceBox(sel, { speed = sp }, Modifier.weight(1f), showCheck = false, contentPadding = PaddingValues(4.dp)) { fg, _ ->
                            Text((if (sel) "✓" else "") + fmtSpeed(sp), style = Type.ui(16, if (sel) FontWeight.Bold else FontWeight.Normal, fg), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            val voice = vm.voiceFor(s)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClickLabel = "選擇朗讀聲音") { vm.sheet = Sheet.None; vm.push(Screen.Voices) }
                    .padding(vertical = 10.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("聲音：${voice.name}", style = Type.ui(16, FontWeight.Medium, c.text))
                    Text(voice.desc.ifEmpty { "手機內建聲音" } + "　按這裡換聲音", style = Type.ui(14, color = c.sub))
                }
                Icon(Ico.ChevronRight, c.sub, 22.dp)
            }
            PrimaryPill(
                if (active != null) "套用並從 ${from.chapter}:${from.verse} 朗讀" else "開始朗讀",
                {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    vm.startReading(s, range, speed)
                },
                Modifier.fillMaxWidth(), ico = Ico.Play, height = 56.dp,
            )
        }
    }
}

@Composable
private fun Radio(selected: Boolean, fg: Color) {
    Box(Modifier.size(26.dp).clip(CircleShape).border(2.5.dp, fg, CircleShape), contentAlignment = Alignment.Center) {
        if (selected) Box(Modifier.size(12.dp).clip(CircleShape).background(fg))
    }
}
