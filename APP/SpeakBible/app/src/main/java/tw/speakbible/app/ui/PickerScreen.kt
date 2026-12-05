package tw.speakbible.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tw.speakbible.core.Bible
import tw.speakbible.core.BookInfo
import tw.speakbible.core.Books
import tw.speakbible.core.ChapterRef
import tw.speakbible.core.ReferenceParser
import tw.speakbible.core.ReferenceResult
import tw.speakbible.core.VerseRef

/** 選擇經文：快速輸入、最近閱讀、舊約／新約兩欄大格子、章數格。 */
@Composable
fun PickerScreen(vm: MainViewModel, bible: Bible, parser: ReferenceParser, recent: List<VerseRef>) {
    val c = LocalPalette.current
    val cur = vm.chapter ?: ChapterRef(0, 1)
    var nt by remember { mutableStateOf(cur.book >= 39) }
    var pickedBook by remember { mutableStateOf<BookInfo?>(null) }
    var input by remember { mutableStateOf("") }
    var inputMsg by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = pickedBook != null) { pickedBook = null }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar(
            title = pickedBook?.let { "${it.name}・選擇章" } ?: "選擇經文",
            onBack = { if (pickedBook != null) pickedBook = null else vm.back() },
            backIco = if (pickedBook != null) Ico.Back else Ico.Close,
        )
        val book = pickedBook
        if (book == null) {
            // 快速輸入
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(56.dp)
                    .clip(RoundedCornerShape(28.dp)).background(c.surface).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ico.Search, c.sub, 20.dp)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (input.isEmpty()) Text("約3:16、詩23、林前十三章", style = Type.ui(17, color = c.sub))
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it; inputMsg = null },
                        singleLine = true,
                        textStyle = Type.ui(18, color = c.text),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            when (val r = parser.parseTyped(input)) {
                                is ReferenceResult.Ok -> vm.goTo(r.ref.target)
                                is ReferenceResult.OutOfRange -> inputMsg = outOfRangeText(r)
                                null -> inputMsg = "看不懂這個出處，可以輸入「約3:16」或「詩篇23」"
                            }
                        }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (input.isNotEmpty()) {
                    val r = parser.parseTyped(input)
                    if (r is ReferenceResult.Ok) {
                        PrimaryPill("前往", { vm.goTo(r.ref.target) }, height = 40.dp)
                    }
                }
            }
            inputMsg?.let { Text(it, style = Type.ui(15, color = c.text), modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) }

            if (recent.isNotEmpty()) {
                Text("最近閱讀", style = Type.ui(14, FontWeight.Medium, c.sub), modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recent) { r ->
                        Box(
                            Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).border(1.dp, c.line, RoundedCornerShape(22.dp))
                                .clickable(role = Role.Button) { vm.goTo(r) }.padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val label = if (r.verse > 1) "${Books.all[r.book].name} ${r.chapter}:${r.verse}" else "${Books.all[r.book].name} ${r.chapter}"
                            Text(label, style = Type.ui(15, color = c.text))
                        }
                    }
                }
            }

            // 舊約／新約
            Row(
                Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(c.surface).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for ((isNt, label) in listOf(false to "舊約 39 卷", true to "新約 27 卷")) {
                    val sel = nt == isNt
                    ChoiceBox(
                        selected = sel, onClick = { nt = isNt }, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(22.dp), showCheck = false,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    ) { fg, _ ->
                        Text(label, style = Type.ui(17, if (sel) FontWeight.Bold else FontWeight.Medium, fg), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                }
            }

            val books = if (nt) Books.newTestament else Books.oldTestament
            val gridState = rememberLazyGridState()
            LaunchedEffect(nt) {
                val i = books.indexOfFirst { it.index == cur.book }
                if (i > 3) gridState.scrollToItem(i - 2)
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(books, key = { it.id }) { b ->
                    val sel = b.index == cur.book
                    ChoiceBox(
                        selected = sel, onClick = { pickedBook = b },
                        minHeight = 64.dp, shape = RoundedCornerShape(16.dp),
                    ) { fg, sub ->
                        Column(Modifier.weight(1f)) {
                            Text(b.name, style = Type.ui(18, FontWeight.Bold, fg), maxLines = 1)
                            Text(
                                "${b.short} · ${bible.chapterCounts[b.index]} ${if (b.id == "PSA") "篇" else "章"}" + if (sel) " · 目前" else "",
                                style = Type.ui(13, color = sub), maxLines = 1,
                            )
                        }
                    }
                }
            }
        } else {
            ChapterGrid(vm, bible, book, cur)
        }
    }
}

@Composable
private fun ChapterGrid(vm: MainViewModel, bible: Bible, book: BookInfo, cur: ChapterRef) {
    val c = LocalPalette.current
    val count = bible.chapterCounts[book.index]
    val state = rememberLazyGridState()
    LaunchedEffect(book) { if (book.index == cur.book && cur.chapter > 20) state.scrollToItem(cur.chapter - 10) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(68.dp),
        state = state,
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("點章數直接開始閱讀", style = Type.ui(15, color = c.sub))
        }
        items((1..count).toList()) { ch ->
            val sel = book.index == cur.book && ch == cur.chapter
            ChoiceBox(
                selected = sel,
                onClick = { vm.goTo(VerseRef(book.index, ch, 1)) },
                minHeight = 60.dp, shape = RoundedCornerShape(14.dp), showCheck = false,
                contentPadding = PaddingValues(4.dp),
                modifier = Modifier.heightIn(min = 60.dp),
            ) { fg, _ ->
                Text("$ch", style = Type.ui(20, if (sel) FontWeight.Bold else FontWeight.Normal, fg), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
    }
}

fun outOfRangeText(r: ReferenceResult.OutOfRange): String =
    if (r.maxVerse != null) "${r.bookName} ${r.chapter} 章只有 ${r.maxVerse} 節"
    else "${r.bookName}只有 ${r.maxChapter} ${if (r.bookName == "詩篇") "篇" else "章"}"
