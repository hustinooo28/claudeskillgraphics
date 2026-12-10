package app.bitz

import app.bitz.jar.Bounds
import app.bitz.jar.CoinSim
import org.junit.Assert.*
import org.junit.Test

class CoinSimTest {
    private val b = Bounds(left = 0f, top = 0f, right = 400f, bottom = 500f, rTop = 30f, rBottom = 60f,
        neckLeft = 120f, neckRight = 280f, spawnY = -40f)

    private fun sim() = CoinSim(maxCoins = 240, seed = 7).apply { setBounds(b, coinR = 20f); gx = 0f; gy = CoinSim.G }

    private fun run(s: CoinSim, seconds: Float) { repeat((seconds * 120).toInt()) { s.step(1f / 120f) } }

    private fun assertInside(s: CoinSim) {
        for (i in 0 until s.count) {
            val slack = 2f
            val rx = s.support(i, 1f, 0f); val ry = s.support(i, 0f, 1f)
            assertTrue("x=${s.x[i]}", s.x[i] >= b.left + rx - slack && s.x[i] <= b.right - rx + slack)
            assertTrue("y=${s.y[i]}", s.y[i] <= b.bottom - ry + slack)
        }
    }

    @Test fun targetFillsAndEmpties() {
        val s = sim()
        s.target(40); run(s, 8f)
        assertEquals(40, s.alive)
        assertInside(s)
        s.target(10); run(s, 6f)
        assertEquals(10, s.count)
    }

    @Test fun coinsSettleOnTheFloor() {
        val s = sim()
        s.target(12); run(s, 8f)
        val lowest = (0 until s.count).maxOf { s.y[it] + s.support(it, 0f, 1f) }
        assertEquals(b.bottom, lowest, 4f)
    }

    @Test fun tiltSlidesCoinsSideways() {
        val s = sim()
        s.target(20); run(s, 6f)
        val before = (0 until s.count).map { s.x[it] }.average()
        s.gx = 7f; s.gy = 7f; s.wake(); run(s, 4f)
        val after = (0 until s.count).map { s.x[it] }.average()
        assertTrue("$before -> $after", after > before + 20)
        assertInside(s)
    }

    @Test fun shakeLiftsCoinsAndTheyStayInside() {
        val s = sim()
        s.target(30); run(s, 6f)
        s.kick(1.5f)
        var maxV = 0f
        repeat(10) { s.step(1f / 120f); for (i in 0 until s.count) maxV = maxOf(maxV, -s.vy[i]) }
        assertTrue(maxV > 0f)
        run(s, 6f)
        assertInside(s)
        assertEquals(30, s.alive)
    }

    @Test fun prefillIsInstantAndAsleep() {
        val s = sim()
        s.prefill(25)
        assertEquals(25, s.count)
        assertTrue(s.sleeping)
        assertInside(s)
    }

    @Test fun capacityScalesWithCoinSize() {
        val big = CoinSim(seed = 1).apply { setBounds(b, 30f) }.capacity()
        val small = CoinSim(seed = 1).apply { setBounds(b, 15f) }.capacity()
        assertTrue(small > big * 3)
    }

    @Test fun coinsSettleAtMixedAnglesAndTumbleWhenShaken() {
        val s = sim()
        s.target(40); run(s, 10f)
        val sq = (0 until s.count).map { kotlin.math.abs(s.squash(it)) }
        assertTrue("some face-on", sq.any { it > 0.8f })
        assertTrue("some lying nearly flat", sq.any { it < 0.45f })
        val before = (0 until s.count).map { s.flip[it] }
        s.kick(1.5f); run(s, 0.3f)
        val moved = (0 until s.count).count { kotlin.math.abs(s.flip[it] - before[it]) > 0.3f }
        assertTrue("$moved tumbled", moved > s.count / 3)
    }

    @Test fun supportIsAnEllipse() {
        val s = sim()
        s.prefill(1)
        val r = s.r[0]
        val c = kotlin.math.abs(s.squash(0))
        // Along the long axis it's the full radius; across it, the squashed face plus the rim.
        val ux = kotlin.math.cos(s.axis[0]); val uy = kotlin.math.sin(s.axis[0])
        assertEquals(r, s.support(0, ux, uy), 0.01f)
        assertTrue(s.support(0, -uy, ux) <= r + 0.01f)
        assertTrue(s.support(0, -uy, ux) >= r * c - 0.01f)
    }

    private fun kinetic(s: CoinSim) = (0 until s.count).sumOf { (s.vx[it] * s.vx[it] + s.vy[it] * s.vy[it]).toDouble() }

    @Test fun pileComesToRestWithoutJitter() {
        val s = sim()
        s.target(80); run(s, 12f)
        val e1 = kinetic(s); run(s, 2f); val e2 = kinetic(s)
        // Settled: the pile falls asleep (the app stops simulating) and what's left is sub-millimetre noise.
        assertTrue("never fell asleep", s.sleeping)
        val ppm = s.ppm.toDouble()
        assertTrue("still moving: ${kotlin.math.sqrt(e1 / s.count) / ppm} m/s", kotlin.math.sqrt(e1 / s.count) / ppm < 0.005)
        assertTrue("still moving: ${kotlin.math.sqrt(e2 / s.count) / ppm} m/s", kotlin.math.sqrt(e2 / s.count) / ppm < 0.005)
    }

    @Test fun aDroppedCoinBouncesThenSettles() {
        val s = sim()
        s.target(1)
        var bounced = false; var wasFalling = false
        repeat(6 * 120) {
            s.step(1f / 120f)
            if (s.count > 0 && s.state[0] == CoinSim.ALIVE) {
                if (s.vy[0] > 50f) wasFalling = true
                if (wasFalling && s.vy[0] < -20f) bounced = true
            }
        }
        assertTrue("should bounce off the glass floor", bounced)
        assertEquals(b.bottom, s.y[0] + s.support(0, 0f, 1f), 3f)
    }

    @Test fun offCentreContactMakesCoinsTurn() {
        val s = sim()
        s.target(30); run(s, 3f)
        val before = (0 until s.count).map { s.axis[it] }
        s.gx = 8f; s.gy = 5f; s.wake(); run(s, 2f)
        val turned = (0 until s.count).count { kotlin.math.abs(s.axis[it] - before[it]) > 0.2f }
        assertTrue("$turned turned", turned > 3)
    }

    @Test fun fastEnoughForAFullJar() {
        val s = CoinSim(maxCoins = 240, seed = 3).apply { setBounds(b, coinR = 14f); gx = 0f; gy = CoinSim.G }
        s.target(220); run(s, 8f)
        s.kick(1f)
        val t0 = System.nanoTime()
        repeat(120) { s.step(1f / 60f) }
        val msPerFrame = (System.nanoTime() - t0) / 1e6 / 120
        assertTrue("$msPerFrame ms per frame", msPerFrame < 8.0)
    }

    /** A jar measured with no room (zero width mid-layout) gets no coins instead of looping forever. */
    @Test(timeout = 5_000) fun aJarWithNoRoomIsLeftEmptyInsteadOfHanging() {
        val none = app.bitz.jar.Bounds(left = 3f, top = 78f, right = -3f, bottom = 208f, rTop = 0f, rBottom = 0f, neckLeft = 3f, neckRight = -3f, spawnY = 62f)
        val s = CoinSim(seed = 1).apply { setBounds(none, coinR = none.width / 9f) }
        s.prefill(10)
        assertEquals(0, s.count)
    }
}
