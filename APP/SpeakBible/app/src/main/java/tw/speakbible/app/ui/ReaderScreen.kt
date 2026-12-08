package tw.speakbible.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import tw.speakbible.app.data.UserSettings
import tw.speakbible.core.Bible
import tw.speakbible.core.Books
import tw.speakbible.core.ChapterRef
import tw.speakbible.core.Verse

/** 頂列的入口：圖示在上、兩個字的說明在下。 */
@Composable
private fun TopAction(ico: Ico, text: String, label: String, active: Boolean = false, onClick: () -> Unit) {
    val c = LocalPalette.current
    Column(
        Modifier
            .width(52.dp).height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) c.surface2 else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(ico, c.text, 24.dp)
        Spacer(Modifier.height(2.dp))
        Text(text, style = Type.ui(13, FontWeight.Medium, c.text).copy(lineHeight = 16.sp), maxLines = 1, softWrap = false)
    }
}

/** 經節的高亮狀態。 */
enum class VerseMark { None, Located, Reading, Selected }

@Composable
fun ReaderScreen(
    vm: MainViewModel,
    bible: Bible,
    settings: UserSettings,
    readingVerse: Int?,           // 朗讀中的節（同一章時）
    dock: @Composable () -> Unit,
) {
    val c = LocalPalette.current
    val chapter = vm.chapter ?: return
    val verses = remember(chapter) { bible.chapterVerses(chapter.book, chapter.chapter) }
    val book = Books.all[chapter.book]
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val fontSize = vm.fontSize(settings)
    val highlights by vm.highlights.collectAsState()
    var menu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        // 頂列
        Row(
            Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 標題佔滿左邊剩下的寬度（只有這一個 weight，才不會被平分掉）
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            Row(
                Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button) { vm.push(Screen.Picker) }
                    .semantics { contentDescription = "目前${book.name}第 ${chapter.chapter} 章，開啟書卷章節導覽" }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 書卷名很長、螢幕又窄時，縮小字而不是截斷
                val title = "${book.name} ${chapter.chapter}"
                var titleSize by remember(title) { mutableStateOf(19) }
                androidx.compose.material3.Text(
                    title,
                    style = Type.ui(titleSize, FontWeight.Bold, c.text),
                    maxLines = 1, softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                    onTextLayout = { if (it.hasVisualOverflow && titleSize > 13) titleSize -= 1 },
                )
                Icon(Ico.ChevronDown, c.sub, 20.dp)
            }
            }
            // 右上角三個入口都是「圖示＋文字」：長輩看不懂單獨的 Aa
            TopAction(Ico.TextSize, "字體", "字體大小：調整字的大小、行距、深淺色", vm.sheet == Sheet.Settings) { vm.sheet = Sheet.Settings }
            TopAction(Ico.Search, "搜尋", "搜尋經文") { vm.push(Screen.Search) }
            Box {
                TopAction(Ico.More, "更多", "更多") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(leadingIcon = { Icon(Ico.TextSize, c.accent, 24.dp) }, text = { Text("字體大小", style = Type.ui(18), maxLines = 1, softWrap = false) }, onClick = { menu = false; vm.sheet = Sheet.Settings })
                    DropdownMenuItem(leadingIcon = { Icon(Ico.Highlighter, c.accent, 24.dp) }, text = { Text("我的標記", style = Type.ui(18), maxLines = 1, softWrap = false) }, onClick = { menu = false; vm.push(Screen.Marks) })
                    DropdownMenuItem(leadingIcon = { Icon(Ico.Speaker, c.accent, 24.dp) }, text = { Text("選擇朗讀聲音", style = Type.ui(18), maxLines = 1, softWrap = false) }, onClick = { menu = false; vm.push(Screen.Voices) })
                    DropdownMenuItem(leadingIcon = { Icon(Ico.Help, c.accent, 24.dp) }, text = { Text("使用教學", style = Type.ui(18), maxLines = 1, softWrap = false) }, onClick = { menu = false; vm.showTutorial = true })
                    DropdownMenuItem(leadingIcon = { Icon(Ico.Info, c.accent, 24.dp) }, text = { Text("關於、經文來源與授權", style = Type.ui(18), maxLines = 1, softWrap = false) }, onClick = { menu = false; vm.push(Screen.About) })
                }
            }
        }
        HDivider()
        OldAppNotice()

        // 經文（雙指縮放可調字級）
        val onZoom by rememberUpdatedState<(Float) -> Unit> { z -> vm.setFontSize(fontSize * z) }
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var acc = 1f
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                val z = event.calculateZoom()
                                acc *= z
                                if (acc > 1.06f || acc < 0.94f) { onZoom(acc); acc = 1f }
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            val viewportPx = with(density) { maxHeight.toPx() }
            // 跳轉：先換章，再捲到目標節，目標節放在畫面上方約 25%
            LaunchedEffect(vm.scroll?.token, verses) {
                val req = vm.scroll ?: return@LaunchedEffect
                val idx = verses.indexOfFirst { it.verseEnd >= req.verse }.coerceAtLeast(0)
                if (req.verse <= 1) {
                    listState.scrollToItem(0)
                } else {
                    listState.scrollToItem(idx + 1)
                    // 語音找到的節放在畫面上方約 1/4 處，看得到前文；
                    // 回到上次位置、搜尋、標記清單則把那一節放在最上面（每次打開位置才不會往前飄）
                    if (req.animate) listState.animateScrollBy(-(viewportPx * 0.25f))
                }
            }
            // 朗讀中：目前那一節快要離開畫面時，平順地捲到上方約 20% 處
            LaunchedEffect(readingVerse, verses) {
                val rv = readingVerse ?: return@LaunchedEffect
                val idx = verses.indexOfFirst { it.contains(rv) }.takeIf { it >= 0 } ?: return@LaunchedEffect
                val item = idx + 1
                val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == item }
                val target = (viewportPx * 0.2f)
                if (info == null) {
                    listState.scrollToItem(item)
                    listState.scrollBy(-target)
                } else if (info.offset < 0 || info.offset + info.size > viewportPx * 0.8f) {
                    listState.animateScrollBy(info.offset - target)
                }
            }
            // 回報畫面上看得到的節：開頭已捲出畫面三分之一以上的節不算（朗讀從下一節開始）
            LaunchedEffect(verses) {
                snapshotFlow {
                    val li = listState.layoutInfo
                    val items = li.visibleItemsInfo.filter { it.index in 1..verses.size }
                    val first = items.firstOrNull { it.offset >= -it.size / 3 } ?: items.firstOrNull()
                    val last = items.lastOrNull { it.offset < li.viewportEndOffset - 24 } ?: items.lastOrNull()
                    if (first == null || last == null) null
                    else verses[first.index - 1].verseStart to verses[last.index - 1].verseEnd
                }
                    .distinctUntilChanged()
                    .collect { r -> if (r != null) vm.onVisibleRange(r.first, r.second) }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(key = "head") {
                    Text(
                        "${book.name}　第 ${chapter.chapter} ${if (book.id == "PSA") "篇" else "章"}",
                        style = Type.ui(16, FontWeight.Medium, c.sub),
                        modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 6.dp),
                    )
                }
                itemsIndexed(verses, key = { _, v -> v.index }) { _, v ->
                    val loc = vm.located
                    val mark = when {
                        v.index in vm.selected -> VerseMark.Selected
                        readingVerse != null && v.contains(readingVerse) -> VerseMark.Reading
                        loc != null && loc.ref.book == v.book && loc.ref.chapter == v.chapter && v.verseEnd >= loc.ref.verse && v.verseStart <= loc.endVerse -> VerseMark.Located
                        else -> VerseMark.None
                    }
                    VerseBlock(v, mark, highlights[v.ref], fontSize, settings.lineSpacing.mul, onClick = { vm.toggleSelect(v) })
                }
                item(key = "end") { ChapterEnd(bible, chapter, vm) }
            }
        }
        dock()
    }

    vm.noteVerses?.let { list ->
        AlertDialog(
            onDismissRequest = { vm.noteVerses = null },
            confirmButton = { TextButton(onClick = { vm.noteVerses = null }) { Text("知道了", style = Type.ui(17, FontWeight.Bold, c.accent)) } },
            title = { Text("${book.name} 註腳", style = Type.ui(19, FontWeight.Bold, c.text)) },
            text = { Text(list.joinToString("\n\n") { v -> "${v.chapter}:${v.label}　" + v.notes.joinToString("\n") }, style = Type.ui(18, color = c.text)) },
            containerColor = c.bg,
        )
    }
}

@Composable
private fun VerseBlock(v: Verse, mark: VerseMark, highlight: Int?, fontSize: Float, lineMul: Float, onClick: () -> Unit) {
    val c = LocalPalette.current
    Column {
        for (h in v.headings) {
            Text(
                h, style = Type.ui((fontSize * 0.78f).toInt().coerceAtLeast(15), FontWeight.Bold, c.accent),
                modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp),
            )
        }
        val shape = RoundedCornerShape(14.dp)
        val (bg, border) = when (mark) {
            VerseMark.Located -> c.locate to c.locBorder
            VerseMark.Reading -> c.ttsBg to c.accent
            VerseMark.Selected -> (highlight?.let { highlightColor(c, it) } ?: c.accentSoft) to c.accent
            VerseMark.None -> (highlight?.let { highlightColor(c, it) } ?: Color.Transparent) to Color.Transparent
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = if (v.paragraphStart && v.headings.isEmpty() && v.verseStart > 1) 8.dp else 0.dp)
                .clip(shape)
                .background(bg)
                .border(if (mark == VerseMark.None) 0.dp else 3.dp, border, shape)
                .clickable(onClickLabel = if (mark == VerseMark.Selected) "取消選取" else "選取這一節", onClick = onClick)
                .padding(horizontal = 10.dp, vertical = if (mark == VerseMark.None && highlight == null) 2.dp else 6.dp),
        ) {
            when (mark) {
                VerseMark.Located -> MarkLabel(Ico.Mic, "語音找到這裡", c.locLabel)
                VerseMark.Reading -> MarkLabel(Ico.Speaker, "正在朗讀", c.accent)
                VerseMark.Selected -> MarkLabel(Ico.Check, "已選取", c.accent)
                VerseMark.None -> {}
            }
            Text(
                buildAnnotatedString {
                    // 節號：長輩要看得清楚，約經文的 8 成大、粗體
                    withStyle(SpanStyle(fontFamily = Type.sans, fontSize = (fontSize * 0.8f).coerceAtLeast(15f).sp, color = c.accent, fontWeight = FontWeight.Bold, baselineShift = BaselineShift(0.08f))) {
                        append(v.label)
                    }
                    append(" ")
                    append(v.text)
                    if (v.notes.isNotEmpty()) {
                        withStyle(SpanStyle(fontFamily = Type.sans, fontSize = (fontSize * 0.55f).coerceAtLeast(12f).sp, color = c.accent, baselineShift = BaselineShift.Superscript)) { append("\u00A0註") }
                    }
                },
                style = Type.scripture(fontSize, lineMul, c.text),
            )
        }
    }
}

@Composable
private fun MarkLabel(ico: Ico, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp)) {
        Icon(ico, color, 15.dp)
        Spacer(Modifier.width(6.dp))
        Text(text, style = Type.ui(13, FontWeight.Medium, color))
    }
}

@Composable
private fun ChapterEnd(bible: Bible, chapter: ChapterRef, vm: MainViewModel) {
    val c = LocalPalette.current
    val next = bible.nextChapter(chapter)
    Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (next != null) {
            val label = "${Books.all[next.book].name} ${next.chapter}"
            OutlinePill("下一章：$label", { vm.openChapter(next) }, ico = Ico.ChevronRight, strong = false)
        } else {
            Text("聖經到此結束", style = Type.ui(15, color = c.sub))
        }
    }
}


/** 標記顏色（淺色／深色各一組，經文對比仍 ≥ 7:1）。 */
val HighlightNames = listOf("黃", "綠", "藍", "粉紅")
fun highlightColor(p: Palette, i: Int): Color = if (p.dark) {
    listOf(Color(0xFF5C5120), Color(0xFF2F4D2C), Color(0xFF2A445E), Color(0xFF5A3242))[i.coerceIn(0, 3)]
} else {
    listOf(Color(0xFFF2DE7E), Color(0xFFCDE2B0), Color(0xFFC3DCF1), Color(0xFFF1CBD6))[i.coerceIn(0, 3)]
}
