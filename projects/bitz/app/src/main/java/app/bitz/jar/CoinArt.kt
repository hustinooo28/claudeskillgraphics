package app.bitz.jar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What's printed on a coin: one of Bitz's designs, or one of the user's photos. */
sealed interface CoinFace {
    val key: String
    data class Design(val id: String, val symbol: String = "₱") : CoinFace { override val key get() = "design:$id:$symbol" }
    data class Photo(val file: String, val bitmap: Bitmap) : CoinFace { override val key get() = "photo:$file" }
}

/**
 * Pre-rendered pieces of one coin at one size, put together each frame as a 3D disc:
 * the rim's [side] (a metal band) and [edge] (the far cap), then the [face], then the [shine].
 */
class CoinSprites(val face: Bitmap, val edge: Bitmap, val side: Bitmap, val shine: Bitmap, val radiusPx: Int)

/** Colours of one metal: face highlight → shadow, emblem, and the rim band. */
class Metal(
    val hi: Int, val mid: Int, val lo: Int,
    val field: Int, val fieldLo: Int,
    val mark: Int, val markLo: Int,
    val rimDark: Int, val rimLight: Int,
)

/** A Bitz coin design: a metal and an emblem. */
class CoinDesign(val id: String, val name: String, val metal: Metal, val emblem: Emblem)

enum class Emblem { PESO, STAR, HEART, MOON, LEAF, SUN, CROWN, BOLT }

object CoinArt {
    private fun c(v: Long) = v.toInt()

    val GOLD = Metal(c(0xFFFFE27A), c(0xFFFFC233), c(0xFFF29A12), c(0xFFF6A81E), c(0xFFE58A0C), c(0xFFF07F12), c(0xFFC85A06), c(0xFFB56508), c(0xFFFFE9A8))
    private val ROSE = Metal(c(0xFFFFE0D6), c(0xFFF7B3A0), c(0xFFE08A78), c(0xFFF0A28E), c(0xFFD67C6A), c(0xFFE2655A), c(0xFFB8473F), c(0xFFA85D50), c(0xFFFFE6DE))
    private val SILVER = Metal(c(0xFFFFFFFF), c(0xFFE3E8EE), c(0xFFB9C2CC), c(0xFFCDD5DE), c(0xFFA9B4C0), c(0xFF8C9AAB), c(0xFF64758A), c(0xFF7D8794), c(0xFFFFFFFF))
    private val JADE = Metal(c(0xFFC9F5D9), c(0xFF7FD9A2), c(0xFF3DAE6E), c(0xFF5CC48A), c(0xFF2F9A5D), c(0xFF23864E), c(0xFF146538), c(0xFF1F7A47), c(0xFFDDFBE8))
    private val SUNSET = Metal(c(0xFFFFE58A), c(0xFFFFB627), c(0xFFF07A12), c(0xFFF79A1E), c(0xFFE0700C), c(0xFFE24A0E), c(0xFFB0300A), c(0xFFB0520A), c(0xFFFFEDB0))
    private val PLATINUM = Metal(c(0xFFFFFFFF), c(0xFFE8ECF5), c(0xFFC5CDE0), c(0xFFD8DEEC), c(0xFFB3BDD6), c(0xFF7C8CB0), c(0xFF4C5C82), c(0xFF8E97AE), c(0xFFFFFFFF))

    /** Every built-in design. "gold" is the default; the rest are unlocked with streaks. */
    val designs = listOf(
        CoinDesign("gold", "Classic peso", GOLD, Emblem.PESO),
        CoinDesign("star", "Star coin", GOLD, Emblem.STAR),
        CoinDesign("heart", "Rose heart", ROSE, Emblem.HEART),
        CoinDesign("moon", "Silver moon", SILVER, Emblem.MOON),
        CoinDesign("leaf", "Jade leaf", JADE, Emblem.LEAF),
        CoinDesign("sun", "Sunburst", SUNSET, Emblem.SUN),
        CoinDesign("crown", "Platinum crown", PLATINUM, Emblem.CROWN),
        CoinDesign("bitz", "Bitz bolt", GOLD, Emblem.BOLT),
    )
    fun design(id: String) = designs.firstOrNull { it.id == id } ?: designs[0]

    fun sprites(face: CoinFace, radiusPx: Int): CoinSprites {
        val r = max(4, radiusPx)
        val metal = when (face) { is CoinFace.Design -> design(face.id).metal; is CoinFace.Photo -> GOLD }
        return CoinSprites(
            when (face) {
                is CoinFace.Design -> designFace(r, design(face.id), face.symbol)
                is CoinFace.Photo -> photo(r, face.bitmap)
            },
            edge(r, metal), side(r, metal), shine(r), r,
        )
    }

    private fun blank(r: Int) = Bitmap.createBitmap(r * 2, r * 2, Bitmap.Config.ARGB_8888)
    private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /**
     * A struck coin, lit from the top left: a bevelled outer rim, a recessed field, a raised inner
     * ring and an embossed emblem (light edge up-left, shadow down-right).
     */
    private fun designFace(r: Int, d: CoinDesign, symbol: String): Bitmap {
        val bmp = blank(r); val cv = Canvas(bmp); val p = paint()
        val f = r.toFloat(); val m = d.metal
        // Outer rim: bright top-left, deep bottom-right.
        p.shader = LinearGradient(0f, 0f, 2 * f, 2 * f, intArrayOf(m.hi, m.mid, m.lo), floatArrayOf(0.1f, 0.5f, 0.95f), Shader.TileMode.CLAMP)
        cv.drawCircle(f, f, f, p)
        // Recessed field: the light falls the other way (it's sunk in).
        p.shader = LinearGradient(0f, 0f, 2 * f, 2 * f, intArrayOf(m.fieldLo, m.field, m.mid), floatArrayOf(0.15f, 0.55f, 0.9f), Shader.TileMode.CLAMP)
        cv.drawCircle(f, f, f * 0.8f, p)
        p.shader = RadialGradient(f, f, f * 0.8f, intArrayOf(m.mid, 0x00000000), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        p.alpha = 110; cv.drawCircle(f, f, f * 0.8f, p); p.alpha = 255; p.shader = null
        // Raised inner ring.
        p.style = Paint.Style.STROKE
        p.strokeWidth = f * 0.045f
        p.shader = LinearGradient(0f, 0f, 2 * f, 2 * f, m.rimLight, m.lo, Shader.TileMode.CLAMP)
        cv.drawCircle(f, f, f * 0.7f, p)
        p.shader = null; p.style = Paint.Style.FILL
        // Emblem.
        val path = emblem(d.emblem, f, symbol, p)
        if (path != null) {
            val o = f * 0.035f
            cv.save(); cv.translate(-o, -o); p.color = m.rimLight; p.alpha = 210; cv.drawPath(path, p); cv.restore()
            cv.save(); cv.translate(o, o); p.color = m.markLo; p.alpha = 230; cv.drawPath(path, p); cv.restore()
            p.alpha = 255
            p.shader = LinearGradient(f * 0.5f, f * 0.4f, f * 1.5f, f * 1.6f, m.mark, m.markLo, Shader.TileMode.CLAMP)
            cv.drawPath(path, p); p.shader = null
        }
        return bmp
    }

    /** The emblem as a path centred on the coin (radius [f]). */
    private fun emblem(e: Emblem, f: Float, symbol: String, p: Paint): Path? {
        val path = Path()
        when (e) {
            Emblem.PESO -> {
                val tp = Paint(p).apply {
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER; textSize = f * 0.95f
                }
                val base = f - (tp.descent() + tp.ascent()) / 2f
                tp.getTextPath(symbol, 0, symbol.length, f, base, path)
            }
            Emblem.BOLT -> {
                // The Bitz lightning bolt.
                val s = f * 0.5f
                path.moveTo(f + s * 0.22f, f - s * 1.0f)
                path.lineTo(f - s * 0.62f, f + s * 0.12f)
                path.lineTo(f - s * 0.02f, f + s * 0.12f)
                path.lineTo(f - s * 0.28f, f + s * 1.0f)
                path.lineTo(f + s * 0.62f, f - s * 0.16f)
                path.lineTo(f + s * 0.04f, f - s * 0.16f)
                path.close()
            }
            Emblem.STAR -> {
                val ro = f * 0.5f; val ri = ro * 0.47f
                for (k in 0 until 10) {
                    val a = -Math.PI / 2 + k * Math.PI / 5
                    val rr = if (k % 2 == 0) ro else ri
                    val x = f + (cos(a) * rr).toFloat(); val y = f + 0.03f * f + (sin(a) * rr).toFloat()
                    if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                // Softer points, like a pressed star.
                p.pathEffect = android.graphics.CornerPathEffect(f * 0.06f)
                val rounded = Path(); p.getFillPath(path, rounded); p.pathEffect = null
                return rounded
            }
            Emblem.HEART -> {
                val s = f * 0.46f; val cx = f; val cy = f + s * 0.12f
                path.moveTo(cx, cy + s * 0.85f)
                path.cubicTo(cx - s * 1.25f, cy + s * 0.05f, cx - s * 0.85f, cy - s * 0.95f, cx, cy - s * 0.42f)
                path.cubicTo(cx + s * 0.85f, cy - s * 0.95f, cx + s * 1.25f, cy + s * 0.05f, cx, cy + s * 0.85f)
                path.close()
            }
            Emblem.MOON -> {
                path.addCircle(f - f * 0.04f, f, f * 0.44f, Path.Direction.CW)
                path.op(Path().apply { addCircle(f + f * 0.17f, f - f * 0.1f, f * 0.38f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
            }
            Emblem.LEAF -> {
                val s = f * 0.5f
                path.moveTo(f - s * 0.75f, f + s * 0.75f)
                path.cubicTo(f - s * 0.9f, f - s * 0.3f, f - s * 0.1f, f - s * 0.95f, f + s * 0.8f, f - s * 0.8f)
                path.cubicTo(f + s * 0.95f, f + s * 0.1f, f + s * 0.3f, f + s * 0.9f, f - s * 0.75f, f + s * 0.75f)
                path.close()
                // Vein.
                path.op(Path().apply {
                    moveTo(f - s * 0.62f, f + s * 0.62f); lineTo(f + s * 0.62f, f - s * 0.62f)
                    lineTo(f + s * 0.56f, f - s * 0.68f); lineTo(f - s * 0.68f, f + s * 0.56f); close()
                }, Path.Op.DIFFERENCE)
            }
            Emblem.SUN -> {
                path.addCircle(f, f, f * 0.2f, Path.Direction.CW)
                for (k in 0 until 8) {
                    val a = k * Math.PI / 4
                    val ray = Path()
                    val tip = f * 0.52f; val base = f * 0.26f; val half = 0.2
                    ray.moveTo(f + (cos(a) * tip).toFloat(), f + (sin(a) * tip).toFloat())
                    ray.lineTo(f + (cos(a + half) * base).toFloat(), f + (sin(a + half) * base).toFloat())
                    ray.lineTo(f + (cos(a - half) * base).toFloat(), f + (sin(a - half) * base).toFloat())
                    ray.close()
                    path.op(ray, Path.Op.UNION)
                }
            }
            Emblem.CROWN -> {
                val w = f * 0.48f; val top = f - f * 0.34f; val base = f + f * 0.2f; val dip = f - f * 0.04f
                path.moveTo(f - w, base)
                path.lineTo(f - w * 1.02f, top + f * 0.08f)
                path.lineTo(f - w * 0.5f, dip)
                path.lineTo(f, top)
                path.lineTo(f + w * 0.5f, dip)
                path.lineTo(f + w * 1.02f, top + f * 0.08f)
                path.lineTo(f + w, base)
                path.close()
                // Band under the points and a jewel on each tip.
                path.op(Path().apply {
                    addRoundRect(RectF(f - w, base + f * 0.05f, f + w, base + f * 0.17f), f * 0.03f, f * 0.03f, Path.Direction.CW)
                    addCircle(f - w * 1.02f, top + f * 0.06f, f * 0.065f, Path.Direction.CW)
                    addCircle(f, top - f * 0.02f, f * 0.075f, Path.Direction.CW)
                    addCircle(f + w * 1.02f, top + f * 0.06f, f * 0.065f, Path.Direction.CW)
                }, Path.Op.UNION)
            }
        }
        return path
    }

    /** The user's photo in a gold bezel, so it still reads as a coin. */
    private fun photo(r: Int, src: Bitmap): Bitmap {
        val bmp = blank(r); val cv = Canvas(bmp); val p = paint()
        val f = r.toFloat(); val m = GOLD
        p.shader = LinearGradient(0f, 0f, 2 * f, 2 * f, intArrayOf(m.hi, m.mid, m.lo), floatArrayOf(0.1f, 0.5f, 0.95f), Shader.TileMode.CLAMP)
        cv.drawCircle(f, f, f, p); p.shader = null
        val inner = f * 0.8f
        cv.save()
        cv.clipPath(Path().apply { addCircle(f, f, inner, Path.Direction.CW) })
        val side = min(src.width, src.height)
        val srcRect = Rect((src.width - side) / 2, (src.height - side) / 2, (src.width + side) / 2, (src.height + side) / 2)
        cv.drawBitmap(src, srcRect, RectF(f - inner, f - inner, f + inner, f + inner), p)
        cv.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = f * 0.05f
        p.shader = LinearGradient(0f, 0f, 2 * f, 2 * f, m.lo, m.rimLight, Shader.TileMode.CLAMP)
        cv.drawCircle(f, f, inner, p)
        return bmp
    }

    /** Metal band colours across the rim, as seen from the front: dark at both ends, a bright streak left of centre. */
    private fun rimShader(f: Float, m: Metal) = LinearGradient(0f, 0f, 2 * f, 0f,
        intArrayOf(m.rimDark, m.lo, m.rimLight, m.mid, m.lo, m.rimDark), floatArrayOf(0f, 0.12f, 0.34f, 0.55f, 0.85f, 1f), Shader.TileMode.CLAMP)

    /** The far cap of the disc (only its lower edge peeks out under the rim band). */
    private fun edge(r: Int, m: Metal): Bitmap {
        val bmp = blank(r); val cv = Canvas(bmp); val p = paint()
        val f = r.toFloat()
        p.shader = rimShader(f, m); cv.drawCircle(f, f, f, p)
        p.shader = null; p.color = Color.argb(60, 60, 25, 0); cv.drawCircle(f, f, f, p)
        return bmp
    }

    /** The rim band: one row of the metal gradient, stretched to the visible thickness. */
    private fun side(r: Int, m: Metal): Bitmap {
        val bmp = Bitmap.createBitmap(r * 2, 4, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = paint()
        p.shader = rimShader(r.toFloat(), m); cv.drawRect(0f, 0f, 2f * r, 4f, p)
        return bmp
    }

    /** Specular highlight top-left, soft shade bottom-right and a thin outline. */
    private fun shine(r: Int): Bitmap {
        val bmp = blank(r); val cv = Canvas(bmp); val p = paint()
        val f = r.toFloat()
        cv.clipPath(Path().apply { addCircle(f, f, f, Path.Direction.CW) })
        p.shader = RadialGradient(f * 0.6f, f * 0.5f, f * 0.8f,
            intArrayOf(Color.argb(150, 255, 255, 255), Color.argb(30, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        cv.drawCircle(f, f, f, p)
        p.shader = RadialGradient(f * 1.5f, f * 1.6f, f * 1.1f,
            intArrayOf(Color.argb(60, 90, 40, 0), Color.TRANSPARENT), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        cv.drawCircle(f, f, f, p)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, f * 0.035f)
        p.color = Color.argb(90, 122, 60, 4)
        cv.drawCircle(f, f, f - p.strokeWidth / 2, p)
        return bmp
    }

    private val tmp = RectF()

    /**
     * Draws one coin as a 3D disc.
     *
     * @param axisDeg screen direction of the disc's long axis.
     * @param squash cos of the tilt: 1 = facing you, 0 = edge-on, negative = the back is showing.
     * @param spinDeg rotation of the design about the coin's own centre.
     * @param lightDeg where the highlight sits.
     * @param rimSign which side of the face the rim shows on (+1 below the long axis, −1 above).
     * @param thickness disc thickness as a fraction of the radius.
     * @param back sprites for the back face (tails); null = same design.
     */
    fun draw3D(
        cv: Canvas, sp: CoinSprites, x: Float, y: Float, r: Float,
        axisDeg: Float, squash: Float, spinDeg: Float, lightDeg: Float, paint: Paint,
        rimSign: Float = 1f, thickness: Float = 0.2f, back: CoinSprites? = null,
    ) {
        val s = abs(squash).coerceAtLeast(0.035f)
        val off = r * thickness * sqrt(max(0f, 1f - squash * squash)) * rimSign
        val showing = if (squash < 0f && back != null) back else sp
        cv.save()
        cv.translate(x, y); cv.rotate(axisDeg)
        if (abs(off) > 0.35f) {
            // Far cap, then the band between the two caps.
            tmp.set(-r, off - r * s, r, off + r * s); cv.drawBitmap(sp.edge, null, tmp, paint)
            tmp.set(-r, min(0f, off), r, max(0f, off)); cv.drawBitmap(sp.side, null, tmp, paint)
        }
        cv.scale(1f, s)
        cv.save(); cv.rotate(if (squash < 0f) -spinDeg else spinDeg)
        tmp.set(-r, -r, r, r); cv.drawBitmap(showing.face, null, tmp, paint)
        cv.restore()
        cv.rotate(lightDeg - axisDeg)
        cv.drawBitmap(showing.shine, null, tmp, paint)
        cv.restore()
    }
}

/**
 * Photo coins. Any image the user picks is decoded at a reduced size, centre-cropped to a
 * square, scaled to 256 px and saved as WebP in the app's private storage (a few KB each).
 * No size limit on what's picked: big photos are sampled down while decoding.
 */
object CoinStore {
    private const val SIZE = 256
    private val cache = HashMap<String, Bitmap>()

    private fun dir(ctx: Context) = File(ctx.filesDir, "coins").apply { mkdirs() }

    suspend fun import(ctx: Context, uri: Uri, slot: Int): String? = withContext(Dispatchers.IO) {
        runCatching {
            val decoded = decode(ctx, uri) ?: return@runCatching null
            val side = min(decoded.width, decoded.height)
            val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
            val out = Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
            val name = "coin${slot}_${System.currentTimeMillis()}.webp"
            FileOutputStream(File(dir(ctx), name)).use { s ->
                @Suppress("DEPRECATION")
                out.compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, 82, s)
            }
            synchronized(cache) { cache[name] = out }
            name
        }.getOrNull()
    }

    private fun decode(ctx: Context, uri: Uri): Bitmap? {
        val cr = ctx.contentResolver
        return if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, uri)) { dec, info, _ ->
                val shortest = min(info.size.width, info.size.height)
                dec.setTargetSampleSize(max(1, shortest / (SIZE * 2)))
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            if (o.outWidth <= 0 || o.outHeight <= 0) return null
            var sample = 1
            while (min(o.outWidth, o.outHeight) / (sample * 2) >= SIZE * 2) sample *= 2
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }
    }

    fun load(ctx: Context, name: String): Bitmap? {
        synchronized(cache) { cache[name]?.let { return it } }
        val f = File(dir(ctx), name)
        if (!f.exists()) return null
        val b = BitmapFactory.decodeFile(f.path) ?: return null
        synchronized(cache) { cache[name] = b }
        return b
    }

    fun delete(ctx: Context, name: String?) {
        if (name == null) return
        synchronized(cache) { cache.remove(name) }
        File(dir(ctx), name).delete()
    }

    fun deleteAll(ctx: Context) { synchronized(cache) { cache.clear() }; dir(ctx).deleteRecursively() }
}
