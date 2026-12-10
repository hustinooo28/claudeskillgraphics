package app.bitz

import app.bitz.jar.Bounds
import app.bitz.jar.CoinSim
import org.junit.Assert.*
import org.junit.Test

/** The glass piggy bank's inside is a wide capsule whose round ends meet the coin slot. */
class PiggySimTest {
    private val b = Bounds(left = 21.1f, top = 75.5f, right = 154.9f, bottom = 199.6f, rTop = 52.8f, rBottom = 56.3f,
        neckLeft = 73.9f, neckRight = 102.1f, spawnY = 51.2f)

    /** Same maths as BottleGeom for the piggy spec. */
    private fun piggy(w: Float, h: Float): Bounds {
        val bodyL = w * 0.1f; val bodyR = w - bodyL; val bodyT = h * 0.3f; val bodyB = h * 0.83f
        val rTop = minOf((bodyR - bodyL) * 0.4f, (bodyR - bodyL) / 2f)
        val rBot = minOf(w * 0.34f, minOf((bodyR - bodyL) / 2f, bodyB - bodyT - rTop))
        val glass = maxOf(3f, w * 0.02f); val base = 0f
        val neckW = w * 0.2f; val neckL = (w - neckW) / 2f; val capT = h * 0.245f
        return Bounds(bodyL + glass, bodyT + glass * 0.6f, bodyR - glass, bodyB - glass - base,
            maxOf(0f, rTop - glass), maxOf(0f, minOf(rBot - glass, (bodyB - glass - base) - (bodyT + glass * 0.6f) - (rTop - glass))),
            neckL + glass, neckL + neckW - glass, capT - w * 0.05f)
    }

    @Test(timeout = 60_000) fun prefillSettlesAtEverySize() {
        for ((w, h) in listOf(60f to 85f, 120f to 170f, 165f to 233f, 180f to 255f, 330f to 412f, 360f to 450f, 600f to 750f, 99f to 140f)) {
            for (across in listOf(4.5f, 6f, 7f)) {
                val bb = piggy(w, h)
                val s = CoinSim(maxCoins = 240, seed = 7).apply { setBounds(bb, coinR = bb.width / (2f * across)); gx = 0f; gy = CoinSim.G }
                for (f in listOf(0.15f, 0.55f, 1f)) {
                    println("w=$w h=$h across=$across fill=$f cap=${s.capacity()} b=$bb")
                    s.prefill((s.capacity() * f).toInt())
                }
            }
        }
    }

    @Test(timeout = 60_000) fun screenshotSeeds() {
        for (key in listOf("shape-6-true", "shape-6-false", "piggy", "piggy-empty")) for ((w, h) in listOf(180f to 255f, 174f to 246f, 165f to 233f, 600f to 750f, 360f to 450f)) {
            val bb = piggy(w, h)
            val s = CoinSim(seed = key.hashCode()).apply { setBounds(bb, coinR = bb.width / (2f * 4.5f)); gx = 0f; gy = CoinSim.G }
            println("$key w=$w"); s.prefill((s.capacity() * 0.55f).toInt())
            val s2 = CoinSim(seed = key.hashCode()).apply { setBounds(bb, coinR = bb.width / (2f * 7f)); gx = 0f; gy = CoinSim.G }
            println("$key w=$w 7"); s2.prefill((s2.capacity() * 0.6f).toInt()); s2.prefill((s2.capacity() * 0.15f).toInt())
        }
    }

    @Test(timeout = 5_000) fun aJarWithNoRoomIsLeftEmptyInsteadOfHanging() {
        val none = Bounds(left = 3f, top = 78f, right = -3f, bottom = 208f, rTop = 0f, rBottom = 0f, neckLeft = 3f, neckRight = -3f, spawnY = 62f)
        val s = CoinSim(seed = 1).apply { setBounds(none, coinR = none.width / 9f) }
        s.prefill(10)
        assertEquals(0, s.count)
    }

    @Test(timeout = 20_000) fun prefillSettlesInThePiggy() {
        val s = CoinSim(maxCoins = 240, seed = 7).apply { setBounds(b, coinR = b.width / 9f); gx = 0f; gy = CoinSim.G }
        s.prefill((s.capacity() * 0.55f).toInt())
        assertTrue(s.count > 0)
        for (i in 0 until s.count) assertFalse(s.x[i].isNaN() || s.y[i].isNaN())
    }
}
