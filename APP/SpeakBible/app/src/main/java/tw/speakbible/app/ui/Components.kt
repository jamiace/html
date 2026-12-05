package tw.speakbible.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 圓形圖示按鈕（觸控區 48dp）。 */
@Composable
fun IconButton48(ico: Ico, label: String, tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier, bg: Color = Color.Transparent, size: Dp = 48.dp, iconSize: Dp = 22.dp) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(ico, tint, iconSize) }
}

/** 實心主按鈕。 */
@Composable
fun PrimaryPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, ico: Ico? = null, height: Dp = 52.dp) {
    val c = LocalPalette.current
    Row(
        modifier
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(c.accent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (ico != null) { Icon(ico, c.onAccent, 20.dp); Spacer(Modifier.width(6.dp)) }
        Text(text, style = Type.ui(16, FontWeight.Bold, c.onAccent), maxLines = 1)
    }
}

/** 外框按鈕。 */
@Composable
fun OutlinePill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, ico: Ico? = null, height: Dp = 52.dp, strong: Boolean = true) {
    val c = LocalPalette.current
    Row(
        modifier
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .border(if (strong) 2.dp else 1.dp, if (strong) c.accent else c.line, RoundedCornerShape(height / 2))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (ico != null) { Icon(ico, if (strong) c.accent else c.text, 20.dp); Spacer(Modifier.width(6.dp)) }
        Text(text, style = Type.ui(if (strong) 16 else 15, if (strong) FontWeight.Bold else FontWeight.Medium, c.text), maxLines = 1)
    }
}

/** 可選取的格子：選中時實色底＋粗框＋打勾（長輩一眼看得出）。 */
@Composable
fun ChoiceBox(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp),
    minHeight: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    showCheck: Boolean = true,
    content: @Composable RowScope.(fg: Color, sub: Color) -> Unit,
) {
    val c = LocalPalette.current
    val fg = if (selected) c.onAccent else c.text
    val sub = if (selected) c.onAccent.copy(alpha = 0.9f) else c.sub
    Row(
        modifier
            .defaultMinSize(minHeight = minHeight)
            .clip(shape)
            .background(if (selected) c.accent else Color.Transparent)
            .border(if (selected) BorderStroke(3.dp, c.selBorder) else BorderStroke(1.dp, c.line), shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content(fg, sub)
        if (selected && showCheck) {
            Spacer(Modifier.width(6.dp))
            Icon(Ico.Check, fg, 22.dp)
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val c = LocalPalette.current
    Text(text, style = Type.ui(15, FontWeight.Medium, c.text), modifier = modifier.padding(bottom = 6.dp))
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, backIco: Ico = Ico.Back, trailing: @Composable RowScope.() -> Unit = {}) {
    val c = LocalPalette.current
    Column {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton48(backIco, if (backIco == Ico.Close) "關閉" else "返回", c.text, onBack)
            Text(title, style = Type.ui(19, FontWeight.Bold, c.text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
            trailing()
        }
    }
}

@Composable
fun HDivider() {
    val c = LocalPalette.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(c.line.copy(alpha = 0.45f)))
}
