package app.bitz

import app.bitz.cart.CartSim
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

/** The cart's physics: things stay in the basket, slide the way the phone leans, land, and rest. */
class CartSimTest {
    private fun sim(n: Int, animate: Boolean = false) = CartSim().apply {
        setBounds(0f, 0f, 600f, 400f)
        sync((0 until n).map { "i$it" to 50f }, animate)
    }

    private fun CartSim.inside() = (0 until count).all { x[it] in left + r[it] - 1f..right - r[it] + 1f && y[it] in top + r[it] - 1f..bottom - r[it] + 1f }

    private fun CartSim.overlap(): Float {
        var worst = 0f
        for (i in 0 until count) for (j in i + 1 until count) worst = maxOf(worst, r[i] + r[j] - hypot(x[i] - x[j], y[i] - y[j]))
        return worst
    }

    @Test fun itemsSettleInsideWithoutPilingIntoEachOther() {
        val s = sim(10)
        s.settle()
        assertEquals(10, s.count)
        assertTrue(s.inside())
        assertTrue("overlap ${s.overlap()}", s.overlap() < 6f)
    }

    @Test fun itemsSlideTheWayThePhoneLeans() {
        val s = sim(4)
        s.gx = CartSim.G; s.gy = 0f        // phone on its side: "down" is to the right
        s.settle()
        val mean = (0 until s.count).map { s.x[it] }.average()
        assertTrue("mean x $mean", mean > 420)
    }

    @Test fun slidingItemsDoNotKeepSpinning() {
        // Rocking the phone back and forth: items slosh from side to side, but they slide, not roll.
        val s = sim(6)
        s.settle()
        val start = (0 until s.count).map { s.ang[it] }
        var maxSpin = 0f
        for (t in 0 until 600) {
            val lean = kotlin.math.sin(t / 60.0 * 2.5).toFloat() * 5f
            s.gx = lean; s.gy = lean * 0.5f
            s.wake(); s.step(1f / 60f)
            for (i in 0 until s.count) maxSpin = maxOf(maxSpin, kotlin.math.abs(s.spin[i]))
        }
        val turned = (0 until s.count).maxOf { kotlin.math.abs(s.ang[it] - start[it]) }
        assertTrue("max spin $maxSpin", maxSpin <= 4f)
        assertTrue("turned $turned rad", turned < 3f)
        // ...and they do move with the lean.
        s.gx = -CartSim.G; s.gy = 0f
        repeat(240) { s.step(1f / 60f) }
        assertTrue((0 until s.count).map { s.x[it] }.average() < 260)
    }

    @Test fun aNewItemDropsInAndLands() {
        val s = sim(2)
        s.settle()
        s.sync(listOf("i0" to 50f, "i1" to 50f, "new" to 50f), animate = true)
        val k = s.index("new")
        assertTrue(s.z[k] > 0f)
        var landed = false
        repeat(240) { s.step(1f / 120f); if (s.landings > 0) landed = true }
        assertTrue(landed)
        assertEquals(0f, s.z[s.index("new")], 0f)
        assertTrue(s.inside())
    }

    @Test fun aStillCartGoesToSleepAndWakesWhenTilted() {
        val s = sim(5)
        s.settle()
        repeat(120) { s.step(1f / 60f) }
        assertTrue(s.sleeping)
        s.gx = 6f
        assertTrue(s.shouldWake())
    }

    @Test fun tappingAnItemFindsItAndMissingRattlesTheCart() {
        val s = sim(3)
        s.settle()
        val i = s.index("i1")
        assertEquals(i, s.poke(s.x[i], s.y[i]))
        assertFalse(s.sleeping)
        assertEquals(-1, s.poke(-100f, -100f))
    }

    @Test fun removedItemsFadeOut() {
        val s = sim(3)
        s.settle()
        s.sync(listOf("i0" to 50f, "i2" to 50f), animate = true)
        assertEquals(-1, s.index("i1"))
        repeat(60) { s.step(1f / 60f) }
        assertEquals(2, s.count)
        s.sync(listOf("i0" to 50f), animate = false)
        assertEquals(1, s.count)
    }
}
