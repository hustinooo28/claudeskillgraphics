package app.bitz.cart

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import app.bitz.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

/**
 * Sharing a receipt: it's drawn into a story-sized picture (an orange backdrop, the receipt tilted
 * a little, the Bitz coin at the bottom) and handed to Android's share sheet, so it can go to
 * Messenger, Instagram or anywhere else. Nothing leaves the phone until you pick an app; the picture
 * is kept only in the app's cache and replaced the next time.
 */
object ShareReceipt {
    private const val W = 1080
    private const val H = 1920

    /** The picture to share, [receipt] in the middle. */
    fun compose(ctx: Context, receipt: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), intArrayOf(0xFFF7A447.toInt(), 0xFFF16001.toInt(), 0xFFC10801.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        p.shader = RadialGradient(W * 0.2f, H * 0.12f, W * 0.9f, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        p.shader = null
        // The receipt, as big as fits, tilted like it was just dropped on a table.
        val s = min(W * 0.82f / receipt.width, H * 0.72f / receipt.height)
        c.save()
        c.translate(W / 2f, H * 0.46f)
        c.rotate(-3f)
        c.scale(s, s)
        p.colorFilter = android.graphics.PorterDuffColorFilter(0x40000000, android.graphics.PorterDuff.Mode.SRC_IN)
        c.drawBitmap(receipt, -receipt.width / 2f + 10f / s, -receipt.height / 2f + 26f / s, p)
        p.colorFilter = null
        c.drawBitmap(receipt, -receipt.width / 2f, -receipt.height / 2f, p)
        c.restore()
        // The coin and the name at the bottom.
        val coin = BitmapFactory.decodeResource(ctx.resources, R.drawable.bitz_logo)
        val cs = 92
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt(); textSize = 52f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val label = "made with Bitz"
        val tw = text.measureText(label)
        val total = cs + 22 + tw
        val x0 = (W - total) / 2f
        val y = H - 150f
        if (coin != null) c.drawBitmap(coin, null, android.graphics.RectF(x0, y - cs / 2f, x0 + cs, y + cs / 2f), p)
        c.drawText(label, x0 + cs + 22, y + 18f, text)
        return out
    }

    /** Shares a picture bundled with the app (the support QR). False when it couldn't be shared. */
    suspend fun shareDrawable(ctx: Context, res: Int, name: String, title: String): Boolean {
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
                val f = File(dir, name)
                ctx.resources.openRawResource(res).use { input -> FileOutputStream(f).use { input.copyTo(it) } }
                FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f)
            }.getOrNull()
        } ?: return false
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching { ctx.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    }

    /** Saves the picture and opens the share sheet. False when it couldn't be saved. */
    suspend fun share(ctx: Context, receipt: Bitmap, title: String): Boolean {
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
                val f = File(dir, "bitz-receipt.png")
                FileOutputStream(f).use { compose(ctx, receipt).compress(Bitmap.CompressFormat.PNG, 100, it) }
                FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f)
            }.getOrNull()
        } ?: return false
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            ctx.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
