package tw.speakbible.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import tw.speakbible.core.Books
import tw.speakbible.core.ReferenceResult
import tw.speakbible.core.SearchEngine
import tw.speakbible.core.SearchResult
import tw.speakbible.core.SearchScope

/** 全文搜尋：可直接輸入出處；文字搜尋繁簡都能找到，結果點一下直接跳到那一節。 */
@Composable
fun SearchScreen(vm: MainViewModel, search: SearchEngine) {
    val c = LocalPalette.current
    var query by remember { mutableStateOf(vm.lastSearch) }
    var scope by remember { mutableStateOf(SearchScope.ALL) }
    var result by remember { mutableStateOf<SearchResult?>(null) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    LaunchedEffect(query, scope) {
        vm.lastSearch = query
        if (query.isBlank()) { result = null; return@LaunchedEffect }
        delay(160)
        result = withContext(Dispatchers.Default) { search.search(query, scope) }
    }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar("搜尋經文", onBack = { vm.back() })
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(56.dp)
                .clip(RoundedCornerShape(28.dp)).background(c.surface).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Ico.Search, c.sub, 20.dp)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("輸入經文字詞，或「約3:16」", style = Type.ui(17, color = c.sub))
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = Type.ui(18, color = c.text), cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (query.isNotEmpty()) IconButton48(Ico.Close, "清除", c.sub, { query = "" }, iconSize = 18.dp)
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((s, label) in listOf(SearchScope.ALL to "全本", SearchScope.OLD to "舊約", SearchScope.NEW to "新約")) {
                ChoiceBox(selected = scope == s, onClick = { scope = s }, shape = RoundedCornerShape(22.dp), minHeight = 44.dp, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) { fg, _ ->
                    Text(label, style = Type.ui(15, if (scope == s) FontWeight.Bold else FontWeight.Medium, fg))
                }
            }
        }
        val r = result
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (r != null) {
                when (val ref = r.reference) {
                    is ReferenceResult.Ok -> item {
                        val t = ref.ref.target
                        val label = "${Books.all[t.book].name} ${t.chapter}" + (ref.ref.verseStart?.let { ":$it" } ?: "") + (ref.ref.verseEnd?.let { "-$it" } ?: "")
                        PrimaryPill("前往 $label", { vm.goTo(t) }, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), ico = Ico.ChevronRight)
                    }
                    is ReferenceResult.OutOfRange -> item {
                        Text(outOfRangeText(ref), style = Type.ui(16, color = c.text), modifier = Modifier.padding(bottom = 8.dp))
                    }
                    null -> {}
                }
                if (r.reference == null || r.total > 0) item {
                    Text(
                        if (r.total == 0) "沒有找到。可以少打幾個字，或換一個說法再試。" else "找到 ${r.total} 節" + if (r.total > r.hits.size) "，先列出前 ${r.hits.size} 節" else "",
                        style = Type.ui(14, color = c.sub), modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                items(r.hits, key = { it.verse.index }) { h ->
                    val v = h.verse
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { vm.goTo(v.ref) }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Text("${Books.all[v.book].name} ${v.chapter}:${v.label}", style = Type.ui(15, FontWeight.Bold, c.accent))
                        Text(
                            buildAnnotatedString {
                                var p = 0
                                for (range in h.hits) {
                                    if (range.first < p) continue
                                    append(v.text.substring(p, range.first))
                                    withStyle(SpanStyle(background = c.locate, color = c.locLabel, fontWeight = FontWeight.Bold)) {
                                        append(v.text.substring(range.first, range.last + 1))
                                    }
                                    p = range.last + 1
                                }
                                append(v.text.substring(p))
                            },
                            style = Type.scripture(18f, 1.6f, c.text),
                        )
                    }
                    HDivider()
                }
            }
        }
    }
}
