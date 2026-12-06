package tw.speakbible.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter

/** 介面圖示（線條風格，24×24 座標）。不依賴額外圖示套件。 */
enum class Ico(val paths: List<String>, val filled: Boolean = false) {
    ChevronDown(listOf("m6 9 6 6 6-6")),
    ChevronLeft(listOf("m15 18-6-6 6-6")),
    ChevronRight(listOf("m9 18 6-6-6-6")),
    ChevronUp(listOf("m18 15-6-6-6 6")),
    Search(listOf("M18 11a7 7 0 1 1-14 0a7 7 0 1 1 14 0", "m20 20-3.5-3.5")),
    More(listOf("M12 3.3a1.7 1.7 0 1 0 0 3.4a1.7 1.7 0 1 0 0-3.4", "M12 10.3a1.7 1.7 0 1 0 0 3.4a1.7 1.7 0 1 0 0-3.4", "M12 17.3a1.7 1.7 0 1 0 0 3.4a1.7 1.7 0 1 0 0-3.4"), filled = true),
    Close(listOf("M6 6l12 12M18 6 6 18")),
    Back(listOf("m15 18-6-6 6-6")),
    Check(listOf("m5 12.5 4.5 4.5L19 7.5")),
    Mic(listOf("M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0Z", "M19 10v1a7 7 0 0 1-14 0v-1", "M12 18v3")),
    MicOff(listOf("M15 9.3V6a3 3 0 0 0-5.7-1.3", "M9 9v3a3 3 0 0 0 5.1 2.1", "M19 10v1a7 7 0 0 1-1.1 3.8", "M5 10v1a7 7 0 0 0 11.5 5.4", "M12 18v3", "m3 3 18 18")),
    Speaker(listOf("M11 5 6 9H3v6h3l5 4Z", "M15.5 8.5a5 5 0 0 1 0 7", "M18.5 5.5a9 9 0 0 1 0 13")),
    Stop(listOf("M7.5 5h9a2.5 2.5 0 0 1 2.5 2.5v9a2.5 2.5 0 0 1-2.5 2.5h-9A2.5 2.5 0 0 1 5 16.5v-9A2.5 2.5 0 0 1 7.5 5Z"), filled = true),
    Play(listOf("M7 4.5v15l12.5-7.5Z"), filled = true),
    Pause(listOf("M6 4.5h4.5v15H6Z", "M13.5 4.5H18v15h-4.5Z"), filled = true),
    SkipPrev(listOf("M18 6v12l-9-6Z", "M5 6h2.5v12H5Z"), filled = true),
    SkipNext(listOf("M6 6v12l9-6Z", "M16.5 6H19v12h-2.5Z"), filled = true),
    Undo(listOf("M9 14 4 9l5-5", "M4 9h10.5a5.5 5.5 0 0 1 0 11H11")),
    Info(listOf("M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0", "M12 16v-4", "M12 8h.01")),
    Bookmark(listOf("M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2Z")),
    Copy(listOf("M10 8h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-9a2 2 0 0 1-2-2v-9a2 2 0 0 1 2-2Z", "M16 8V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h3")),
    Share(listOf("M21 5a3 3 0 1 1-6 0a3 3 0 1 1 6 0", "M9 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0", "M21 19a3 3 0 1 1-6 0a3 3 0 1 1 6 0", "m8.6 13.5 6.8 4", "m15.4 6.5-6.8 4")),
    Highlighter(listOf("m9 11-6 6v3h9l3-3", "m22 12-4.6 4.6a2 2 0 0 1-2.8 0l-5.2-5.2a2 2 0 0 1 0-2.8L14 4")),
    Note(listOf("M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8Z", "M14 3v5h5", "M9 13h6", "M9 17h6")),
    Eraser(listOf("m7 21-4.3-4.3a1 1 0 0 1 0-1.4l10-10a1 1 0 0 1 1.4 0l5.6 5.6a1 1 0 0 1 0 1.4L13 21", "M22 21H7", "m5 11 9 9")),
    MoreH(listOf("M3.3 12a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0-3.4 0", "M10.3 12a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0-3.4 0", "M17.3 12a1.7 1.7 0 1 0 3.4 0a1.7 1.7 0 1 0-3.4 0"), filled = true),
    BookCross(listOf("M12 6.5C10.2 5.2 7.6 4.6 3.5 4.8v13.4c4.1-.2 6.7.4 8.5 1.7 1.8-1.3 4.4-1.9 8.5-1.7V4.8c-4.1-.2-6.7.4-8.5 1.7Z", "M12 6.5v13.4", "M7.6 8.6v5.2", "M5.9 10.3h3.4", "M14.6 9.6h3.4", "M14.6 12h3.4", "M14.6 14.4h2.4")),
    Coffee(listOf("M5 9h11v5a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4Z", "M16 10.5h1.5a2 2 0 0 1 0 4H16", "M4 21h13", "M8.5 4v2", "M12.5 4v2")),
    Heart(listOf("M12 20.5s-7.5-4.6-7.5-10A4.3 4.3 0 0 1 12 7.6a4.3 4.3 0 0 1 7.5 2.9c0 5.4-7.5 10-7.5 10Z")),
    ArrowLeft(listOf("M20 12H4", "m10 18-6-6 6-6")),
    Settings(listOf("M12 15a3 3 0 1 0 0-6a3 3 0 1 0 0 6", "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1Z")),
}

private val cache = HashMap<Ico, ImageVector>()

private fun vector(ico: Ico): ImageVector = cache.getOrPut(ico) {
    val b = ImageVector.Builder(ico.name, 24.dp, 24.dp, 24f, 24f)
    for (p in ico.paths) {
        val nodes = PathParser().parsePathString(p).toNodes()
        if (ico.filled) {
            b.addPath(nodes, fill = SolidColor(Color.Black))
        } else {
            b.addPath(
                nodes, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }
    b.build()
}

@Composable
fun Icon(ico: Ico, tint: Color, size: Dp = 22.dp, modifier: Modifier = Modifier) {
    Image(
        painter = rememberVectorPainter(vector(ico)),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier.size(size),
    )
}

/** 聆聽中的小型音量條（低動態）。 */
@Composable
fun LevelBars(level: Float, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(28.dp)) {
        val w = size.width / 7f
        val hs = floatArrayOf(0.35f, 0.65f, 0.45f)
        for (i in 0..2) {
            val h = size.height * (0.25f + 0.75f * (hs[i] * 0.4f + level.coerceIn(0f, 1f) * 0.6f * hs[(i + 1) % 3] / 0.65f).coerceAtMost(1f))
            val x = w * (1 + i * 2)
            drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(x, (size.height - h) / 2f),
                size = androidx.compose.ui.geometry.Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2f),
            )
        }
    }
}
