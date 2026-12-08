package tw.speakbible.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** 12/6 以前的版本用的是舊套件名稱，和現在的 App 是兩個不同的 App（名字、圖示都一樣）。 */
const val OLD_PACKAGE = "tw.speakbible.app"

fun oldAppInstalled(ctx: Context): Boolean =
    runCatching { ctx.packageManager.getPackageInfo(OLD_PACKAGE, 0); true }.getOrDefault(false)

/**
 * 手機上還留著舊版時，在閱讀畫面最上面提醒，按一下就叫出系統的移除畫面（由使用者自己確認）。
 * 每次回到 App 都重新檢查，移除後提醒自動消失。
 */
@Composable
fun OldAppNotice() {
    val ctx = LocalContext.current
    val c = LocalPalette.current
    var present by remember { mutableStateOf(oldAppInstalled(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { present = oldAppInstalled(ctx) }
    if (!present) return
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .border(1.5.dp, c.accent, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text("手機裡還有一個舊版的「大聲說聖經」", style = Type.ui(17, FontWeight.Bold, c.text))
        Spacer(Modifier.height(4.dp))
        Text("名字和圖示一樣，打開到它就會看到舊畫面。\n移除舊版就好，這個新版的資料不受影響。", style = Type.ui(15, color = c.sub))
        Spacer(Modifier.height(10.dp))
        PrimaryPill("移除舊版", onClick = {
            runCatching {
                ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$OLD_PACKAGE")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }, modifier = Modifier.fillMaxWidth(), height = 48.dp)
    }
}
