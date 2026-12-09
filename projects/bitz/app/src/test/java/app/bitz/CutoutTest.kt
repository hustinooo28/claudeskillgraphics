package app.bitz

import app.bitz.cart.Cutout
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

/**
 * On-device background removal on made-up photos: an object on a plain, noisy or shaded
 * background is found; a photo with no clear object (or one that's all object) gives no cutout,
 * so the app falls back to the whole photo.
 */
class CutoutTest {
    private val w = 120; private val h = 120

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    /** A disc of radius [r] at the centre: the "object". */
    private fun inside(x: Int, y: Int, r: Float = 34f) = hypot(x - w / 2f + 0.5f, y - h / 2f + 0.5f) <= r

    private fun image(bg: (Int, Int) -> Int, fg: (Int, Int) -> Int, shape: (Int, Int) -> Boolean = { x, y -> inside(x, y) }) =
        IntArray(w * h) { i -> val x = i % w; val y = i / w; if (shape(x, y)) fg(x, y) else bg(x, y) }

    private fun iou(m: BooleanArray, shape: (Int, Int) -> Boolean = { x, y -> inside(x, y) }): Float {
        var both = 0; var any = 0
        for (i in m.indices) { val t = shape(i % w, i / w); if (t && m[i]) both++; if (t || m[i]) any++ }
        return both.toFloat() / any
    }

    @Test fun objectOnAPlainBackground() {
        val px = image({ _, _ -> rgb(240, 236, 228) }, { _, _ -> rgb(200, 60, 30) })
        val m = Cutout.mask(px, w, h)!!
        assertTrue(iou(m) > 0.95f)
    }

    @Test fun objectOnANoisyBackground() {
        val rnd = Random(4)
        val px = image({ _, _ -> val n = rnd.nextInt(-10, 11); rgb(225 + n, 220 + n, 210 + n) },
            { _, _ -> val n = rnd.nextInt(-12, 13); rgb(40 + n, 90 + n, 170 + n) })
        val m = Cutout.mask(px, w, h)!!
        assertTrue(iou(m) > 0.9f)
    }

    @Test fun objectOnAShadedBackground() {
        // Light falling off from top to bottom, like a table under a lamp.
        val px = image({ _, y -> val v = 250 - y / 3; rgb(v, v - 4, v - 12) }, { _, _ -> rgb(30, 30, 35) })
        val m = Cutout.mask(px, w, h)!!
        assertTrue(iou(m) > 0.9f)
    }

    @Test fun objectWithAHoleKeepsItsOutline() {
        // A mug-like ring: the ring is found; at least most of it.
        val ring = { x: Int, y: Int -> inside(x, y, 34f) && !inside(x, y, 12f) }
        val px = image({ _, _ -> rgb(245, 245, 245) }, { _, _ -> rgb(180, 120, 40) }, ring)
        val m = Cutout.mask(px, w, h)!!
        assertTrue(iou(m, ring) > 0.85f)
    }

    @Test fun aPlainPhotoHasNoObject() {
        val px = IntArray(w * h) { rgb(128, 128, 128) }
        assertNull(Cutout.mask(px, w, h))
    }

    @Test fun anObjectFillingThePhotoIsNotCutOut() {
        // Close-up: the "object" runs off every edge, so there's nothing to cut away.
        val px = image({ _, _ -> rgb(240, 240, 240) }, { _, _ -> rgb(20, 120, 60) }, { x, y -> x in 1 until w - 1 && y in 1 until h - 1 })
        assertNull(Cutout.mask(px, w, h))
    }

    @Test fun tooSmallImagesAreSkipped() {
        assertNull(Cutout.mask(IntArray(100), 10, 10))
        assertNull(Cutout.mask(IntArray(5), w, h))
    }

    @Test fun theStickerIsCroppedWithAClearBackground() {
        val px = image({ _, _ -> rgb(240, 236, 228) }, { _, _ -> rgb(200, 60, 30) })
        val m = Cutout.mask(px, w, h)!!
        val (out, ow, oh) = Cutout.sticker(px, w, h, m, pad = 4)
        // 68 px across plus the soft edge and padding, nowhere near the full 120.
        assertTrue(ow in 70..82)
        assertTrue(oh in 70..82)
        assertEquals(ow * oh, out.size)
        assertEquals("corners are see-through", 0, out[0] ushr 24)
        val mid = out[(oh / 2) * ow + ow / 2]
        assertEquals(255, mid ushr 24)
        assertTrue(Cutout.similar(mid or (0xFF shl 24), rgb(200, 60, 30)))
    }
}
