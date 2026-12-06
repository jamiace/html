package tw.speakbible.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import tw.speakbible.app.R
import tw.speakbible.core.Books
import tw.speakbible.core.Verse
import java.io.File

/** 複製與分享經文（文字、或做成經文圖卡給 Facebook／Instagram）。 */
object ShareVerses {
    const val LINE = "jp.naver.line.android"
    const val FACEBOOK = "com.facebook.katana"
    const val INSTAGRAM = "com.instagram.android"

    /** 手機上已安裝的 App 圖示（沒裝就是 null）。 */
    fun appIcon(ctx: Context, pkg: String): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
        val d = ctx.packageManager.getApplicationIcon(pkg)
        val px = (56 * ctx.resources.displayMetrics.density).toInt()
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        d.setBounds(0, 0, px, px)
        d.draw(cv)
        b.asImageBitmap()
    }.getOrNull()

    /** 「約翰福音 3:16-18」或「約翰福音 3:16, 18」。 */
    fun label(vs: List<Verse>): String {
        if (vs.isEmpty()) return ""
        val book = Books.all[vs[0].book].name
        val byChapter = vs.groupBy { it.chapter }
        return book + " " + byChapter.entries.joinToString("；") { (ch, list) ->
            val nums = list.flatMap { it.verseStart..it.verseEnd }.distinct().sorted()
            val parts = ArrayList<String>()
            var i = 0
            while (i < nums.size) {
                var j = i
                while (j + 1 < nums.size && nums[j + 1] == nums[j] + 1) j++
                parts += if (j > i) "${nums[i]}-${nums[j]}" else "${nums[i]}"
                i = j + 1
            }
            "$ch:" + parts.joinToString(", ")
        }
    }

    /** 經文本身不放節號；章節只寫在最後的出處。不相連的段落之間換行。 */
    fun body(vs: List<Verse>): String {
        val sb = StringBuilder()
        vs.forEachIndexed { i, v ->
            if (i > 0) {
                val p = vs[i - 1]
                if (!(p.chapter == v.chapter && v.verseStart == p.verseEnd + 1)) sb.append('\n')
            }
            sb.append(v.text)
        }
        return sb.toString()
    }

    fun text(vs: List<Verse>): String = "${body(vs)}\n——${label(vs)}（和合本）"

    fun copy(ctx: Context, vs: List<Verse>) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label(vs), text(vs)))
        Toast.makeText(ctx, "已複製：${label(vs)}", Toast.LENGTH_SHORT).show()
    }

    private fun start(ctx: Context, intent: Intent, appName: String?) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, if (appName != null) "這支手機沒有安裝 $appName" else "沒有可以分享的 App", Toast.LENGTH_LONG).show()
        }
    }

    fun line(ctx: Context, vs: List<Verse>) = start(
        ctx, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text(vs)).setPackage(LINE), "LINE",
    )

    /** Facebook 不接受預先填好的文字，所以分享經文圖卡，並把文字先放進剪貼簿方便貼上。 */
    fun facebook(ctx: Context, vs: List<Verse>) = image(ctx, vs, FACEBOOK, "Facebook")

    fun instagram(ctx: Context, vs: List<Verse>) = image(ctx, vs, INSTAGRAM, "Instagram")

    fun other(ctx: Context, vs: List<Verse>) = start(
        ctx, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text(vs)), "分享經文"), null,
    )

    private fun image(ctx: Context, vs: List<Verse>, pkg: String, appName: String) {
        val uri = cardUri(ctx, vs)
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label(vs), text(vs)))
        val i = Intent(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, text(vs))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .setPackage(pkg)
        start(ctx, i, appName)
    }

    /** 經文圖卡（1080×1350，IG 貼文比例），存在快取資料夾。 */
    fun cardUri(ctx: Context, vs: List<Verse>): Uri {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        // 水彩底＋米色紙，讓字清楚
        BitmapFactory.decodeResource(ctx.resources, R.drawable.watercolor_bg)?.let { bg ->
            val src = Rect(0, 0, bg.width, bg.height)
            val scale = maxOf(w.toFloat() / bg.width, h.toFloat() / bg.height)
            val dw = (bg.width * scale).toInt(); val dh = (bg.height * scale).toInt()
            cv.drawBitmap(bg, src, Rect((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        cv.drawColor(0xD9EDE4CF.toInt())
        val margin = 110
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF211E19.toInt(); typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL) }
        val body = body(vs)
        var size = 72f
        var layout: StaticLayout
        while (true) {
            tp.textSize = size
            layout = StaticLayout.Builder.obtain(body, 0, body.length, tp, w - margin * 2)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.45f).build()
            if (layout.height <= h - 520 || size <= 30f) break
            size -= 4f
        }
        val top = ((h - 160 - layout.height) / 2f).coerceAtLeast(150f)
        cv.save(); cv.translate(margin.toFloat(), top); layout.draw(cv); cv.restore()
        val rp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF355A51.toInt(); textSize = 50f; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textAlign = Paint.Align.RIGHT
        }
        cv.drawText("——${label(vs)}", (w - margin).toFloat(), top + layout.height + 110f, rp)
        val ap = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4A4338.toInt(); textSize = 34f; textAlign = Paint.Align.CENTER }
        cv.drawText("和合本　·　大聲說聖經", w / 2f, h - 70f, ap)
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "verse-${System.currentTimeMillis()}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }
}
