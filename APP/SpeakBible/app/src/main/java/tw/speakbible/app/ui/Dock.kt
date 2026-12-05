package tw.speakbible.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import tw.speakbible.app.data.ReadRange
import tw.speakbible.app.data.UserSettings
import tw.speakbible.app.tts.ReadState
import tw.speakbible.app.voice.VoiceState
import tw.speakbible.core.Bible
import tw.speakbible.core.Books

/**
 * 閱讀器底部。依狀態顯示：
 * 聆聽中／找到經文（可撤銷）／麥克風問題 → 朗讀播放列 → 朗讀結束訊息 → 平常的四顆按鈕。
 * 每種狀態都有圖示＋文字，不只靠顏色。
 */
@Composable
fun Dock(vm: MainViewModel, bible: Bible, s: UserSettings) {
    val c = LocalPalette.current
    val ctx = LocalContext.current
    val ch = vm.chapter ?: return
    val voiceState by vm.voice.state.collectAsState()
    val readState by vm.readAloud.state.collectAsState()
    val scope = rememberCoroutineScope()

    // ── 麥克風權限：第一次先用白話說明，再跳系統詢問 ──
    var primer by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        if (ok) vm.startVoice()
    }
    val onMic: () -> Unit = {
        denied = false
        when {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> vm.startVoice()
            !s.micPrimerSeen -> primer = true
            else -> launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    if (primer) {
        AlertDialog(
            onDismissRequest = { primer = false },
            containerColor = c.bg,
            title = { Text("語音尋經要用麥克風", style = Type.ui(20, FontWeight.Bold, c.text)) },
            text = {
                Text(
                    "按下「語音尋經」後，請直接唸出一段經文，或說「約翰福音三章十六節」。\n\n" +
                        "只有在你按下時才聆聽，找到經文就停止。聲音只在手機裡辨識，不會上傳、也不會保存。",
                    style = Type.ui(17, color = c.text),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    primer = false
                    scope.launch { vm.store.setMicPrimerSeen() }
                    launcher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("好，開始", style = Type.ui(17, FontWeight.Bold, c.accent)) }
            },
            dismissButton = { TextButton(onClick = { primer = false }) { Text("先不要", style = Type.ui(17, color = c.sub)) } },
        )
    }

    Column(Modifier.fillMaxWidth().background(c.bg)) {
        HDivider()
        val v = voiceState
        val r = readState
        val f = vm.found
        when {
            vm.selected.isNotEmpty() -> SelectionBar(vm)
            v is VoiceState.Preparing || v is VoiceState.Listening -> {
                val level = (v as? VoiceState.Listening)?.level ?: 0f
                val hint = (v as? VoiceState.Listening)?.hint ?: VoiceState.Hint.None
                val (title, sub) = when {
                    v is VoiceState.Preparing -> "準備聆聽…" to "請稍等一下"
                    hint == VoiceState.Hint.TooQuiet -> "請靠近聲音來源" to "仍在聆聽，畫面不會跳動"
                    hint == VoiceState.Hint.Ambiguous -> "尚未確認位置" to "請再多唸幾個字"
                    hint == VoiceState.Hint.Slow -> "語音處理較慢" to "仍在尋找經文"
                    else -> "正在聆聽" to "唸一段經文，或說書卷章節"
                }
                val warn = hint != VoiceState.Hint.None || v is VoiceState.Preparing
                StatusCard(
                    lead = { if (warn) Badge("!", c.surface2, c.text) else LevelBars(level, c.accent) },
                    title = title, sub = sub,
                    action = { SmallPill("停止", vm::stopVoice) },
                    extra = {
                        val l = v as? VoiceState.Listening
                        // 即時聲波：讓長輩知道手機正在聽
                        Waveform(l?.levels.orEmpty(), c.accent, Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 14.dp))
                        // 正在辨識的字
                        val heard = l?.text.orEmpty()
                        Text(
                            if (heard.isBlank()) "（聽到的字會顯示在這裡）" else "聽到：" + (vm.repo.loaded.value?.toTraditional(heard) ?: heard),
                            style = Type.ui(18, if (heard.isBlank()) FontWeight.Normal else FontWeight.Medium, if (heard.isBlank()) c.sub else c.text),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 10.dp)
                                .semantics { contentDescription = "聽到的字：$heard" },
                        )
                    },
                )
                ChapterLinks(vm, bible)
            }
            v is VoiceState.Failed || denied -> {
                val reason = (v as? VoiceState.Failed)?.reason
                when {
                    denied -> StatusCard(
                        lead = { Badge(null, c.surface2, c.text, Ico.MicOff) },
                        title = "沒有麥克風權限", sub = "語音尋經需要麥克風才能聽",
                        action = {
                            SmallPill("開啟設定", {
                                denied = false
                                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                            })
                        },
                        onClose = { denied = false },
                    )
                    reason == VoiceState.Reason.TimedOut -> StatusCard(
                        lead = { Badge(null, c.surface2, c.text, Ico.MicOff) },
                        title = "沒有找到經文", sub = "已停止聆聽，可以再試一次",
                        action = { SmallPill("重新開始", onMic) },
                        onClose = vm::dismissVoiceError,
                    )
                    reason == VoiceState.Reason.InitFailed -> StatusCard(
                        lead = { Badge(null, c.surface2, c.text, Ico.MicOff) },
                        title = "語音辨識無法啟動", sub = "請關掉 App 再開一次",
                        action = { SmallPill("好", vm::dismissVoiceError) },
                    )
                    else -> StatusCard(
                        lead = { Badge(null, c.surface2, c.text, Ico.MicOff) },
                        title = "聆聽已停止", sub = "麥克風被其他程式使用",
                        action = { SmallPill("重新開始", onMic) },
                        onClose = vm::dismissVoiceError,
                    )
                }
                ChapterLinks(vm, bible)
            }
            f != null -> {
                StatusCard(
                    lead = { Badge(null, c.accent, c.onAccent, Ico.Check) },
                    title = "已定位：${f.label}",
                    sub = if (f.readingPaused) "朗讀已暫停" else "已停止聆聽",
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (vm.undoTarget != null) SmallPill("撤銷", vm::undoLocate, ico = Ico.Undo, strong = !f.readingPaused)
                            if (f.readingPaused) SmallPill("從這節朗讀", vm::readFromFound, ico = Ico.Play, filled = true)
                        }
                    },
                    progressKey = f.token,
                )
                if (f.readingPaused) Spacer(Modifier.height(6.dp)) else ChapterLinks(vm, bible)
            }
            r is ReadState.Active -> PlayerBar(vm, r, onMic)
            r is ReadState.Finished || r is ReadState.Failed -> {
                val msg = (r as? ReadState.Finished)?.message ?: (r as ReadState.Failed).message
                StatusCard(
                    lead = { Badge(null, c.surface2, c.text, if (r is ReadState.Finished) Ico.Check else Ico.Info) },
                    title = msg, sub = if (r is ReadState.Finished) "朗讀已結束" else "朗讀停止了",
                    action = { SmallPill("好", vm.readAloud::dismissMessage) },
                )
                MainButtons(vm, bible, onMic)
            }
            else -> MainButtons(vm, bible, onMic)
        }
    }
}

@Composable
private fun MainButtons(vm: MainViewModel, bible: Bible, onMic: () -> Unit) {
    val ch = vm.chapter ?: return
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val prev = bible.previousChapter(ch)
        val next = bible.nextChapter(ch)
        ChapterArrow(Ico.ChevronLeft, "上一章", prev?.let { "上一章：${Books.all[it.book].name} ${it.chapter}" }) { vm.previousChapter() }
        PrimaryPill("語音尋經", onMic, Modifier.weight(1f), ico = Ico.Mic)
        OutlinePill("朗讀經文", { vm.sheet = Sheet.ReadAloud }, Modifier.weight(1f), ico = Ico.Speaker)
        ChapterArrow(Ico.ChevronRight, "下一章", next?.let { "下一章：${Books.all[it.book].name} ${it.chapter}" }) { vm.nextChapter() }
    }
}

/** 狀態卡：左邊圖示、中間兩行字、右邊動作；可選 8 秒倒數條。 */
@Composable
private fun StatusCard(
    lead: @Composable () -> Unit,
    title: String,
    sub: String,
    action: @Composable () -> Unit,
    onClose: (() -> Unit)? = null,
    progressKey: Long? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    val c = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 10.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface)
            .semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { lead() }
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)) {
                Text(title, style = Type.ui(17, FontWeight.Bold, c.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(sub, style = Type.ui(14, color = c.sub), maxLines = 2)
            }
            action()
            if (onClose != null) IconButton48(Ico.Close, "關閉", c.sub, onClose, size = 44.dp, iconSize = 20.dp)
        }
        extra?.invoke()
        if (progressKey != null) {
            var started by remember(progressKey) { mutableStateOf(false) }
            LaunchedEffect(progressKey) { started = true }
            val frac by animateFloatAsState(if (started) 0f else 1f, tween(8000, easing = LinearEasing), label = "undo")
            Box(Modifier.fillMaxWidth().height(4.dp).background(c.surface2)) {
                Box(Modifier.fillMaxWidth(frac).height(4.dp).background(c.accent))
            }
        }
    }
}

@Composable
private fun Badge(text: String?, bg: Color, fg: Color, ico: Ico? = null) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        if (ico != null) Icon(ico, fg, 20.dp) else Text(text ?: "", style = Type.ui(18, FontWeight.Bold, fg))
    }
}

@Composable
private fun SmallPill(text: String, onClick: () -> Unit, ico: Ico? = null, strong: Boolean = true, filled: Boolean = false) {
    val c = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .height(48.dp)
            .clip(shape)
            .background(if (filled) c.accent else c.bg)
            .border(if (filled) 0.dp else if (strong) 2.dp else 1.dp, if (filled) Color.Transparent else if (strong) c.accent else c.line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ico != null) { Icon(ico, if (filled) c.onAccent else c.text, 18.dp); Spacer(Modifier.width(4.dp)) }
        Text(text, style = Type.ui(16, FontWeight.Bold, if (filled) c.onAccent else c.text), maxLines = 1)
    }
}

/** 狀態卡下方的小型上一章／下一章。 */
@Composable
private fun ChapterLinks(vm: MainViewModel, bible: Bible) {
    val c = LocalPalette.current
    val ch = vm.chapter ?: return
    val prev = bible.previousChapter(ch)
    val next = bible.nextChapter(ch)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
                .clickable(enabled = prev != null, role = Role.Button) { vm.previousChapter() }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ico.ChevronLeft, if (prev != null) c.text else c.line, 20.dp)
            Text("上一章", style = Type.ui(15, color = if (prev != null) c.sub else c.line))
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
                .clickable(enabled = next != null, role = Role.Button) { vm.nextChapter() }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("下一章", style = Type.ui(15, color = if (next != null) c.sub else c.line))
            Icon(Ico.ChevronRight, if (next != null) c.text else c.line, 20.dp)
        }
    }
}

fun ReadRange.shortLabel() = when (this) {
    ReadRange.CHAPTER -> "本章"
    ReadRange.BOOK -> "整卷"
    ReadRange.CONTINUOUS -> "一直讀"
}

/** 朗讀播放列：停止、上一節、播放／暫停、下一節、麥克風。 */
@Composable
private fun PlayerBar(vm: MainViewModel, r: ReadState.Active, onMic: () -> Unit) {
    val c = LocalPalette.current
    val book = Books.all[r.ref.book].name
    val where = "$book ${r.ref.chapter}:${r.ref.verse}"
    val title = when {
        r.preparing -> "準備聲音中…"
        r.paused -> "已暫停 · $where"
        else -> "朗讀中 · $where"
    }
    val sub = when (r.range) {
        ReadRange.CHAPTER -> "讀到本章結束"
        ReadRange.BOOK -> "讀完整卷，自動接續下一章"
        ReadRange.CONTINUOUS -> "一直讀下去，直到你按停止"
    }
    val speed by vm.settings.collectAsState()
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(title, style = Type.ui(17, FontWeight.Bold, c.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, style = Type.ui(14, color = c.sub), maxLines = 1)
            }
            val spd = speed?.ttsSpeed ?: 1f
            Row(
                Modifier.height(44.dp).clip(RoundedCornerShape(22.dp))
                    .border(1.dp, c.line, RoundedCornerShape(22.dp))
                    .clickable(role = Role.Button, onClickLabel = "朗讀範圍與語速") { vm.sheet = Sheet.ReadAloud }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${r.range.shortLabel()} · ${fmtSpeed(spd)}", style = Type.ui(15, FontWeight.Bold, c.text))
                Icon(Ico.ChevronUp, c.sub, 18.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.surface2)) {
            Box(Modifier.fillMaxWidth(r.progress.coerceIn(0f, 1f)).height(4.dp).background(c.accent))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton48(Ico.Stop, "停止朗讀", c.text, vm.readAloud::stop, size = 52.dp, iconSize = 20.dp)
            IconButton48(Ico.SkipPrev, "上一節", c.text, { vm.readAloud.skip(-1) }, size = 52.dp, iconSize = 22.dp)
            IconButton48(
                if (r.paused) Ico.Play else Ico.Pause, if (r.paused) "繼續朗讀" else "暫停朗讀", c.onAccent,
                { if (r.paused) vm.readAloud.resume() else vm.readAloud.pause() },
                bg = c.accent, size = 68.dp, iconSize = 28.dp,
            )
            IconButton48(Ico.SkipNext, "下一節", c.text, { vm.readAloud.skip(1) }, size = 52.dp, iconSize = 22.dp)
            Box(Modifier.size(52.dp).clip(CircleShape).border(2.dp, c.accent, CircleShape)) {
                IconButton48(Ico.Mic, "暫停朗讀並語音尋經", c.accent, onMic, size = 52.dp, iconSize = 22.dp)
            }
        }
    }
}

fun fmtSpeed(s: Float): String = if (s == s.toInt().toFloat()) "${s.toInt()}.0×" else "${"%.1f".format(s)}×"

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

/** 選取經節後的動作：標記顏色、複製、分享、註腳。 */
@Composable
private fun SelectionBar(vm: MainViewModel) {
    val c = LocalPalette.current
    val ctx = LocalContext.current
    val vs = vm.selectedVerses()
    var share by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("已選 ${ShareVerses.label(vs)}", style = Type.ui(17, FontWeight.Bold, c.text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton48(Ico.Close, "取消選取", c.text, vm::clearSelection)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("標記", style = Type.ui(15, FontWeight.Medium, c.sub))
            for (i in 0..3) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(highlightColor(c, i)).border(2.dp, c.line, CircleShape)
                        .clickable(role = Role.Button, onClickLabel = "標記成${HighlightNames[i]}色") { vm.highlightSelected(i) }
                        .semantics { contentDescription = "標記${HighlightNames[i]}色" },
                )
            }
            Spacer(Modifier.weight(1f))
            SmallPill("清除", { vm.highlightSelected(null) }, strong = false)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallPillWide("複製", Modifier.weight(1f)) { ShareVerses.copy(ctx, vs); vm.clearSelection() }
            SmallPillWide("分享", Modifier.weight(1f), filled = true) { share = true }
            if (vs.any { it.notes.isNotEmpty() }) SmallPillWide("註腳", Modifier.weight(1f)) { vm.noteVerses = vs.filter { it.notes.isNotEmpty() } }
        }
    }
    if (share) ShareSheet(onDismiss = { share = false }) { target ->
        share = false
        when (target) {
            0 -> ShareVerses.line(ctx, vs)
            1 -> ShareVerses.facebook(ctx, vs)
            2 -> ShareVerses.instagram(ctx, vs)
            3 -> ShareVerses.copy(ctx, vs)
            else -> ShareVerses.other(ctx, vs)
        }
        vm.clearSelection()
    }
}

@Composable
private fun SmallPillWide(text: String, modifier: Modifier, filled: Boolean = false, onClick: () -> Unit) {
    val c = LocalPalette.current
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier.height(52.dp).clip(shape).background(if (filled) c.accent else c.bg)
            .border(if (filled) 0.dp else 2.dp, if (filled) Color.Transparent else c.accent, shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.ui(17, FontWeight.Bold, if (filled) c.onAccent else c.text)) }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ShareSheet(onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val c = LocalPalette.current
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bg,
    ) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("分享經文", style = Type.ui(21, FontWeight.Bold, c.text))
            val opts = listOf(
                "LINE" to "傳經文文字",
                "Facebook" to "分享經文圖卡（文字也已複製，可貼上）",
                "Instagram" to "分享經文圖卡",
                "複製到剪貼簿" to "到別的地方貼上",
                "其他 App" to "簡訊、Email 等",
            )
            opts.forEachIndexed { i, (t, sub) ->
                Row(
                    Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, c.line, RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { onPick(i) }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t, style = Type.ui(18, FontWeight.Bold, c.text))
                        Text(sub, style = Type.ui(14, color = c.sub))
                    }
                    Icon(Ico.ChevronRight, c.sub, 22.dp)
                }
            }
        }
    }
}

/** 聆聽時的聲波：最近 4 秒的音量，由右往左捲動。 */
@Composable
private fun Waveform(levels: List<Float>, color: Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val n = 40
        val gap = size.width / n
        val w = gap * 0.55f
        val mid = size.height / 2f
        for (i in 0 until n) {
            val idx = levels.size - n + i
            val lv = if (idx >= 0) levels[idx] else 0f
            val h = (size.height * (0.08f + 0.92f * lv)).coerceAtMost(size.height)
            drawRoundRect(
                color = if (idx >= 0) color else color.copy(alpha = 0.25f),
                topLeft = androidx.compose.ui.geometry.Offset(i * gap + (gap - w) / 2f, mid - h / 2f),
                size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2f),
            )
        }
    }
}
