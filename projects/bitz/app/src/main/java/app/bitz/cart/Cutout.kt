package app.bitz.cart

import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Cuts the thing you bought out of its photo, on the phone, with no model and no network.
 *
 * Product photos are usually one object near the middle on a plainer background (a table, a bed,
 * a wall, a shop counter), so:
 *  1. The background's colours are learned from a band along the photo's edges (k-means in CIELAB,
 *     where distances match what the eye sees).
 *  2. A flood fill grows the background inward from the edges. It may only step onto a pixel that
 *     looks like the background, and never across a strong colour edge, so it stops at the
 *     object's outline even where the object is close in colour to what's behind it.
 *  3. Whatever the flood didn't reach is the object. Specks are dropped, small parts that belong
 *     with the main one are kept, and the edge is smoothed.
 *  4. The result is checked: if the "object" is tiny, fills the photo, or runs along most of the
 *     border, it gives up (null) and the photo is used whole instead, rather than a bad cut.
 *
 * Works on plain ARGB pixel arrays so it runs (and is tested) anywhere.
 */
object Cutout {

    /** Object mask for a [w]×[h] ARGB image, or null if no clear object was found. */
    fun mask(px: IntArray, w: Int, h: Int): BooleanArray? {
        if (w < 16 || h < 16 || px.size != w * h) return null
        val n = w * h
        val lab = FloatArray(n * 3)
        for (i in 0 until n) toLab(px[i], lab, i * 3)

        // 1. Background colours from the border band.
        val band = max(2, min(w, h) / 40)
        val border = ArrayList<Int>()
        for (y in 0 until h) for (x in 0 until w) if (x < band || y < band || x >= w - band || y >= h - band) border += y * w + x
        val centers = kMeans(lab, border, k = 4)
        val dBg = FloatArray(n) { i -> nearest(lab, i, centers) }
        val borderD = border.map { dBg[it] }.sorted()
        val p90 = borderD[(borderD.size * 0.9).toInt().coerceAtMost(borderD.size - 1)]
        val t = (p90 * 2.2f).coerceIn(9f, 26f)
        val edgeStop = max(16f, t * 1.4f)

        // 2. Flood the background inward from the border.
        val bg = BooleanArray(n)
        val queue = IntArray(n)
        var head = 0; var tail = 0
        for (i in border) if (dBg[i] < t && !bg[i]) { bg[i] = true; queue[tail++] = i }
        while (head < tail) {
            val i = queue[head++]
            val x = i % w; val y = i / w
            fun visit(j: Int) {
                if (bg[j]) return
                val step = dist(lab, i, j)
                val like = dBg[j] < t || (dBg[j] < t * 1.6f && step < 4f)   // soft shadows and gradients
                if (like && step < edgeStop) { bg[j] = true; queue[tail++] = j }
            }
            if (x > 0) visit(i - 1)
            if (x < w - 1) visit(i + 1)
            if (y > 0) visit(i - w)
            if (y < h - 1) visit(i + w)
        }

        // 3. The object: what's left, cleaned up.
        var fg = BooleanArray(n) { !bg[it] }
        fg = close(fg, w, h)
        fg = keepMain(fg, w, h) ?: return null

        // 4. Sanity checks.
        val area = fg.count { it }
        if (area < n * 0.03 || area > n * 0.93) return null
        var onEdge = 0; var edge = 0
        for (x in 0 until w) { edge += 2; if (fg[x]) onEdge++; if (fg[(h - 1) * w + x]) onEdge++ }
        for (y in 0 until h) { edge += 2; if (fg[y * w]) onEdge++; if (fg[y * w + w - 1]) onEdge++ }
        if (onEdge > edge * 0.45) return null
        return fg
    }

    /**
     * The sticker: the object on a transparent background with a soft edge, cropped to fit with a
     * little room around it (the outline is drawn on screen, so its colour can follow the theme).
     * Returns the ARGB pixels and size.
     */
    fun sticker(px: IntArray, w: Int, h: Int, fg: BooleanArray, pad: Int = 4): Triple<IntArray, Int, Int> {
        // Soft edge: a 3×3 average of the mask becomes the alpha.
        val alpha = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var c = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) { c++; if (fg[yy * w + xx]) s++ }
            }
            alpha[y * w + x] = s.toFloat() / c
        }
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (alpha[y * w + x] > 0f) {
            x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y)
        }
        if (x1 < 0) return Triple(IntArray(0), 0, 0)
        val ow = x1 - x0 + 1 + pad * 2; val oh = y1 - y0 + 1 + pad * 2
        val out = IntArray(ow * oh)
        for (y in y0..y1) for (x in x0..x1) {
            val a = (alpha[y * w + x] * 255).toInt()
            if (a == 0) continue
            out[(y - y0 + pad) * ow + (x - x0 + pad)] = (a shl 24) or (px[y * w + x] and 0xFFFFFF)
        }
        return Triple(out, ow, oh)
    }

    // ---------- colour ----------

    private fun lin(c: Int): Float { val v = c / 255f; return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f) }
    private fun f(t: Float) = if (t > 0.008856f) cbrt(t) else 7.787f * t + 16f / 116f

    private fun toLab(argb: Int, out: FloatArray, o: Int) {
        val r = lin((argb shr 16) and 255); val g = lin((argb shr 8) and 255); val b = lin(argb and 255)
        val x = (0.4124f * r + 0.3576f * g + 0.1805f * b) / 0.95047f
        val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val z = (0.0193f * r + 0.1192f * g + 0.9505f * b) / 1.08883f
        val fx = f(x); val fy = f(y); val fz = f(z)
        out[o] = 116f * fy - 16f; out[o + 1] = 500f * (fx - fy); out[o + 2] = 200f * (fy - fz)
    }

    private fun dist(lab: FloatArray, i: Int, j: Int): Float {
        val a = i * 3; val b = j * 3
        val dl = lab[a] - lab[b]; val da = lab[a + 1] - lab[b + 1]; val db = lab[a + 2] - lab[b + 2]
        return sqrt(dl * dl + da * da + db * db)
    }

    private fun nearest(lab: FloatArray, i: Int, c: Array<FloatArray>): Float {
        var best = Float.MAX_VALUE
        val o = i * 3
        for (k in c) {
            val dl = lab[o] - k[0]; val da = lab[o + 1] - k[1]; val db = lab[o + 2] - k[2]
            best = min(best, dl * dl + da * da + db * db)
        }
        return sqrt(best)
    }

    private fun kMeans(lab: FloatArray, idx: List<Int>, k: Int): Array<FloatArray> {
        // Start from pixels spread along the border, then a few rounds of k-means.
        val c = Array(k) { m -> val i = idx[(idx.size.toLong() * m / k).toInt()] * 3; floatArrayOf(lab[i], lab[i + 1], lab[i + 2]) }
        repeat(6) {
            val sum = Array(k) { DoubleArray(3) }; val cnt = IntArray(k)
            for (i in idx) {
                val o = i * 3
                var best = 0; var bd = Float.MAX_VALUE
                for (m in 0 until k) {
                    val dl = lab[o] - c[m][0]; val da = lab[o + 1] - c[m][1]; val db = lab[o + 2] - c[m][2]
                    val d = dl * dl + da * da + db * db
                    if (d < bd) { bd = d; best = m }
                }
                sum[best][0] += lab[o].toDouble(); sum[best][1] += lab[o + 1].toDouble(); sum[best][2] += lab[o + 2].toDouble(); cnt[best]++
            }
            for (m in 0 until k) if (cnt[m] > 0) for (q in 0..2) c[m][q] = (sum[m][q] / cnt[m]).toFloat()
        }
        return c
    }

    // ---------- mask clean-up ----------

    /** Closing (grow then shrink by one pixel): fills hairline gaps along the outline. */
    private fun close(m: BooleanArray, w: Int, h: Int): BooleanArray = erode(dilate(m, w, h), w, h)

    private fun dilate(m: BooleanArray, w: Int, h: Int) = BooleanArray(m.size) { i ->
        val x = i % w; val y = i / w
        m[i] || (x > 0 && m[i - 1]) || (x < w - 1 && m[i + 1]) || (y > 0 && m[i - w]) || (y < h - 1 && m[i + w])
    }

    private fun erode(m: BooleanArray, w: Int, h: Int) = BooleanArray(m.size) { i ->
        val x = i % w; val y = i / w
        m[i] && (x == 0 || m[i - 1]) && (x == w - 1 || m[i + 1]) && (y == 0 || m[i - w]) && (y == h - 1 || m[i + w])
    }

    /** Keeps the biggest piece and any piece at least a fifth its size; drops specks. */
    private fun keepMain(m: BooleanArray, w: Int, h: Int): BooleanArray? {
        val label = IntArray(m.size) { -1 }
        val sizes = ArrayList<Int>()
        val stack = IntArray(m.size)
        for (s in m.indices) {
            if (!m[s] || label[s] >= 0) continue
            val id = sizes.size
            var top = 0; stack[top++] = s; label[s] = id; var size = 0
            while (top > 0) {
                val i = stack[--top]; size++
                val x = i % w; val y = i / w
                fun go(j: Int) { if (m[j] && label[j] < 0) { label[j] = id; stack[top++] = j } }
                if (x > 0) go(i - 1)
                if (x < w - 1) go(i + 1)
                if (y > 0) go(i - w)
                if (y < h - 1) go(i + w)
            }
            sizes += size
        }
        val biggest = sizes.maxOrNull() ?: return null
        val keep = sizes.map { it >= biggest / 5 && it >= m.size / 250 }
        return BooleanArray(m.size) { label[it] >= 0 && keep[label[it]] }
    }

    /** True when two colours are close enough to call the same (used by tests). */
    internal fun similar(a: Int, b: Int, tol: Int = 8): Boolean =
        abs(((a shr 16) and 255) - ((b shr 16) and 255)) <= tol && abs(((a shr 8) and 255) - ((b shr 8) and 255)) <= tol && abs((a and 255) - (b and 255)) <= tol
}
