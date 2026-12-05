package tw.speakbible.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme

/**
 * 配色以長輩的眼睛為準（已核准的草圖 v4）：
 * 淺色米黃紙色 #EDE4CF、深色暖灰 #2C2E2A；經文對比皆 ≥ 7:1。
 * 「目前選中」一律用實色底＋粗框＋打勾。
 */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color, val surface: Color, val surface2: Color, val line: Color,
    val text: Color, val sub: Color, val accent: Color, val onAccent: Color,
    val accentSoft: Color, val locate: Color, val locBorder: Color, val locLabel: Color,
    val ttsBg: Color, val selBorder: Color, val scrim: Color,
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFEDE4CF), surface = Color(0xFFE3D8BF), surface2 = Color(0xFFD6C9AC), line = Color(0xFF8F7F5E),
    text = Color(0xFF211E19), sub = Color(0xFF4A4338), accent = Color(0xFF355A51), onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFCADDD4), locate = Color(0xFFEBD187), locBorder = Color(0xFF7A5C0C), locLabel = Color(0xFF3E300A),
    ttsBg = Color(0xFFCADDD4), selBorder = Color(0xFF1B2E29), scrim = Color(0x66211E19),
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF2C2E2A), surface = Color(0xFF383B36), surface2 = Color(0xFF454842), line = Color(0xFF7C8075),
    text = Color(0xFFF3F0E7), sub = Color(0xFFD3CFC2), accent = Color(0xFFA3CDBE), onAccent = Color(0xFF10201A),
    accentSoft = Color(0xFF34514A), locate = Color(0xFF465232), locBorder = Color(0xFFC8E0A8), locLabel = Color(0xFFE4F0D4),
    ttsBg = Color(0xFF34514A), selBorder = Color(0xFFE2F2EB), scrim = Color(0x80000000),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

private val zhTw = LocaleList("zh-TW")

/** 經文用明體（系統的 Noto Serif CJK），介面用黑體。 */
object Type {
    val serif: FontFamily = FontFamily.Serif
    val sans: FontFamily = FontFamily.SansSerif

    fun ui(size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Color.Unspecified) =
        TextStyle(fontFamily = sans, fontSize = size.sp, fontWeight = weight, color = color, localeList = zhTw, lineHeight = (size * 1.4f).sp)

    fun scripture(size: Float, lineHeightMul: Float, color: Color) =
        TextStyle(fontFamily = serif, fontSize = size.sp, lineHeight = (size * lineHeightMul).sp, color = color, localeList = zhTw)
}

@Composable
fun SpeakBibleTheme(palette: Palette, content: @Composable () -> Unit) {
    val scheme = if (palette.dark) darkColorScheme(
        primary = palette.accent, onPrimary = palette.onAccent, background = palette.bg, surface = palette.bg,
        onSurface = palette.text, onBackground = palette.text, surfaceVariant = palette.surface, outline = palette.line,
        surfaceContainerLow = palette.bg, surfaceContainer = palette.surface, surfaceContainerHigh = palette.surface,
    ) else lightColorScheme(
        primary = palette.accent, onPrimary = palette.onAccent, background = palette.bg, surface = palette.bg,
        onSurface = palette.text, onBackground = palette.text, surfaceVariant = palette.surface, outline = palette.line,
        surfaceContainerLow = palette.bg, surfaceContainer = palette.surface, surfaceContainerHigh = palette.surface,
    )
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
