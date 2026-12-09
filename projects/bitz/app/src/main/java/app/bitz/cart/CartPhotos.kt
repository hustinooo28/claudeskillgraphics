package app.bitz.cart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.text.TextPaint
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pictures of what you bought. A photo is shrunk, its background is cut away on the phone
 * ([Cutout]; nothing is uploaded), and the result is kept as a PNG sticker in the app's own
 * storage. When no clear object is found, the whole photo is used with rounded corners.
 * Items without a photo use an emoji drawn with the phone's own emoji font.
 */
object CartPhotos {
    /** Longest side the cutout works on: enough for a sticker, fast to process. */
    private const val WORK = 360
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private fun dir(ctx: Context) = File(ctx.filesDir, "cart").apply { mkdirs() }

    /** Cuts out and saves the photo at [uri]; the file name, or null when it couldn't be read. */
    suspend fun import(ctx: Context, uri: Uri, id: String): String? = withContext(Dispatchers.Default) {
        runCatching {
            val src = decode(ctx, uri) ?: return@runCatching null
            val sticker = makeSticker(src)
            val name = "item_$id.png"
            FileOutputStream(File(dir(ctx), name)).use { sticker.compress(Bitmap.CompressFormat.PNG, 100, it) }
            cache.put(name, sticker)
            name
        }.getOrNull()
    }

    /** The sticker for a photo: the object alone when it can be found, else the photo, rounded. */
    fun makeSticker(src: Bitmap): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val fg = Cutout.mask(px, w, h)
        if (fg != null) {
            val (out, ow, oh) = Cutout.sticker(px, w, h, fg)
            if (ow > 0) return Bitmap.createBitmap(out, ow, oh, Bitmap.Config.ARGB_8888)
        }
        return rounded(src)
    }

    private fun rounded(src: Bitmap): Bitmap {
        val side = min(src.width, src.height)
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = side * 0.2f
        c.drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), r, r, p)
        p.xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        c.drawBitmap(src, -(src.width - side) / 2f, -(src.height - side) / 2f, p)
        return out
    }

    private fun decode(ctx: Context, uri: Uri): Bitmap? {
        val cr = ctx.contentResolver
        val raw = if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder already turns the picture the way the camera held it.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, uri)) { dec, info, _ ->
                val longest = max(info.size.width, info.size.height)
                if (longest > WORK) {
                    val s = WORK.toFloat() / longest
                    dec.setTargetSize((info.size.width * s).roundToInt().coerceAtLeast(1), (info.size.height * s).roundToInt().coerceAtLeast(1))
                }
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            if (o.outWidth <= 0 || o.outHeight <= 0) return null
            var sample = 1
            while (max(o.outWidth, o.outHeight) / (sample * 2) >= WORK) sample *= 2
            val b = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
            val deg = runCatching {
                cr.openInputStream(uri)?.use {
                    when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                }
            }.getOrNull() ?: 0f
            if (deg == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg) }, true)
        }
        val longest = max(raw.width, raw.height)
        val fit = if (longest > WORK) Bitmap.createScaledBitmap(raw, (raw.width * WORK / longest).coerceAtLeast(1), (raw.height * WORK / longest).coerceAtLeast(1), true) else raw
        return if (fit.config == Bitmap.Config.ARGB_8888) fit else fit.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun load(ctx: Context, name: String): Bitmap? {
        cache.get(name)?.let { return it }
        val f = File(dir(ctx), name)
        if (!f.exists()) return null
        val b = BitmapFactory.decodeFile(f.path) ?: return null
        cache.put(name, b)
        return b
    }

    fun delete(ctx: Context, name: String?) {
        if (name == null) return
        cache.remove(name)
        File(dir(ctx), name).delete()
    }

    /** Removes pictures no item uses any more (an add that was cancelled, an item taken out). */
    fun keepOnly(ctx: Context, used: Set<String>) {
        dir(ctx).listFiles()?.forEach { f -> if (f.name !in used) { cache.remove(f.name); f.delete() } }
    }

    fun deleteAll(ctx: Context) { cache.evictAll(); dir(ctx).deleteRecursively() }

    // ---------- drawing ----------

    private val emojiCache = LruCache<String, Bitmap>(64)

    /** [emoji] drawn by the phone's emoji font, [size] px tall. */
    fun emoji(emoji: String, size: Int): Bitmap {
        val key = "$emoji@$size"
        emojiCache.get(key)?.let { return it }
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * 0.78f; typeface = Typeface.DEFAULT }
        val fm = p.fontMetrics
        val tw = max(1f, p.measureText(emoji))
        val bw = max(size, tw.roundToInt() + 4); val bh = size
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawText(emoji, (bw - tw) / 2f, bh / 2f - (fm.ascent + fm.descent) / 2f, p)
        emojiCache.put(key, b)
        return b
    }

    private val outlineCache = LruCache<String, Bitmap>(48)

    /**
     * The sticker look: [src] scaled so its longest side is [size] px, with a thick [outline] around
     * its shape (the silhouette, tinted, stamped in a ring) and a soft drop shadow.
     */
    fun outlined(key: String, src: Bitmap, size: Int, outline: Int, color: Int, shadow: Int): Bitmap {
        val k = "$key@$size/$outline/$color/$shadow"
        outlineCache.get(k)?.let { return it }
        val s = size.toFloat() / max(src.width, src.height)
        val sw = max(1, (src.width * s).roundToInt()); val sh = max(1, (src.height * s).roundToInt())
        val scaled = Bitmap.createScaledBitmap(src, sw, sh, true)
        val pad = outline + 6
        val out = Bitmap.createBitmap(sw + pad * 2, sh + pad * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        // Shadow, then the outline ring, then the picture.
        p.colorFilter = PorterDuffColorFilter(shadow, PorterDuff.Mode.SRC_IN)
        val steps = 20
        for (i in 0 until steps) {
            val a = (i * 2 * Math.PI / steps)
            c.drawBitmap(scaled, pad + cos(a).toFloat() * outline, pad + 3f + sin(a).toFloat() * outline + outline * 0.35f, p)
        }
        p.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        for (ring in listOf(outline.toFloat(), outline * 0.5f)) for (i in 0 until steps) {
            val a = (i * 2 * Math.PI / steps)
            c.drawBitmap(scaled, pad + cos(a).toFloat() * ring, pad + sin(a).toFloat() * ring, p)
        }
        p.colorFilter = null
        c.drawBitmap(scaled, pad.toFloat(), pad.toFloat(), p)
        outlineCache.put(k, out)
        return out
    }
}
