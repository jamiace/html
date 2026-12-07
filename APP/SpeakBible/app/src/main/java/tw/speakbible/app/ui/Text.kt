package tw.speakbible.app.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

/**
 * 全 App 的文字都經過這裡，統一處理換行（窄螢幕、系統字放大時最容易出問題）：
 * 1. 每一段最後幾個字黏在一起，不會只剩一兩個字落單在最後一行（例如「…的使／用。」）。
 * 2. 置中的文字改用「平均」換行，各行長度接近，不會上長下短。
 * 3. 置中的短文案請在標點處自己用 \\n 分行（中文沒有空白，系統不知道詞的邊界，會把詞切開）；
 *    這裡的處理是螢幕更窄、字更大時的保險。
 * 單行文字和很短的字串不處理。
 */
private const val WJ = '⁠' // WORD JOINER：看不見，兩邊不可斷行

/**
 * 每一段（以換行分隔）的結尾不可斷行，長度約 4 個中文字寬。
 * 英文字母、數字、空白只算半個字寬，所以「…這個 App。」會整組留在一起，不會只剩「App。」。
 */
fun String.noOrphan(minWidth: Float = 4f): String {
    if (length < 12) return this
    return split('\n').joinToString("\n") { line ->
        if (line.length < 12) line else {
            var head = line.length
            var w = 0f
            while (head > 0 && w < minWidth) {
                head--
                w += if (line[head].code < 0x2E80) 0.5f else 1f
            }
            buildString(line.length + 8) {
                append(line, 0, head)
                for (i in head until line.length) {
                    append(line[i])
                    if (i < line.length - 1) append(WJ)
                }
            }
        }
    }
}

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
) {
    val wraps = softWrap && maxLines > 1
    val centered = textAlign == TextAlign.Center || style.textAlign == TextAlign.Center
    androidx.compose.material3.Text(
        text = if (wraps) text.noOrphan() else text,
        modifier = modifier, color = color,
        style = if (wraps && centered) style.copy(lineBreak = LineBreak.Heading) else style,
        textAlign = textAlign, overflow = overflow, softWrap = softWrap, maxLines = maxLines,
    )
}

/** 帶樣式的文字（經文、節號）照原樣顯示。 */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    textAlign: TextAlign? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
) {
    androidx.compose.material3.Text(text = text, modifier = modifier, style = style, textAlign = textAlign, overflow = overflow, maxLines = maxLines)
}
