package app.bitz.cart

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The cart's physics, made like the coin jar's: the basket is seen from above, its items are discs
 * that slide toward whichever way the phone leans (the same [app.bitz.jar.Tilt] readings), knock
 * into each other and the basket's sides, spin when they rub, and settle and sleep when still.
 * A new item drops in from above (it has a height, [z], until it lands). Each item's price tag
 * hangs on a string and swings like a pendulum.
 *
 * Positions are in pixels; [gx]/[gy] are in m/s² on screen axes, like the jar's.
 */
class CartSim(val maxItems: Int = 48, seed: Int = 7) {
    companion object {
        const val G = 9.81f
        /** How wide the basket is in real life: sets how fast things slide. */
        private const val BASKET_METRES = 0.36f
        /** The basket's floor isn't flat ice: things slide on a slope but stop when it levels out. */
        private const val FLOOR_DRAG = 1.6f
        /** Only part of the lean shows on a basket seen from above. */
        private const val SLOPE = 0.55f
        private const val BOUNCE = 0.28f
        private const val SUBSTEPS = 4
        private const val ITERATIONS = 5
        /** Height (m) a new item falls from. */
        const val DROP_HEIGHT = 0.22f
        /** Length of the string that holds a price tag (fraction of the item's radius). */
        const val STRING = 0.9f
    }

    private val rnd = Random(seed)

    var count = 0; private set
    val ids = arrayOfNulls<String>(maxItems)
    val x = FloatArray(maxItems); val y = FloatArray(maxItems)
    val vx = FloatArray(maxItems); val vy = FloatArray(maxItems)
    val ang = FloatArray(maxItems); val spin = FloatArray(maxItems)
    val r = FloatArray(maxItems)
    /** Height above the floor (m) while dropping in; 0 once landed. */
    val z = FloatArray(maxItems); private val vz = FloatArray(maxItems)
    /** 1 while in the cart, falls to 0 while an item that was taken out fades away. */
    val life = FloatArray(maxItems); private val leaving = BooleanArray(maxItems)
    /** Angle of each price tag's string, measured from straight "down" on the screen. */
    val tag = FloatArray(maxItems); private val tagV = FloatArray(maxItems)

    var gx = 0f
    var gy = G
    var sleeping = false; private set
    /** Landings in the last step (for a tick of haptics). */
    var landings = 0; private set
    /** Hardest knock in the last step, m/s. */
    var impact = 0f; private set

    var left = 0f; private set
    var top = 0f; private set
    var right = 1f; private set
    var bottom = 1f; private set
    private var ppm = 1f
    private var quiet = 0
    private var sleepGx = 0f; private var sleepGy = 0f

    fun setBounds(l: Float, t: Float, rr: Float, b: Float) {
        left = l; top = t; right = rr; bottom = b
        ppm = max(1f, (rr - l) / BASKET_METRES)
        for (i in 0 until count) keepInside(i)
        wake()
    }

    fun index(id: String): Int { for (i in 0 until count) if (ids[i] == id && !leaving[i]) return i; return -1 }

    /**
     * Makes the cart hold [items] (id to radius in px). New items drop in when [animate], or are simply
     * there; items no longer listed fade away. Radii can change as the cart fills.
     */
    fun sync(items: List<Pair<String, Float>>, animate: Boolean) {
        val want = items.toMap()
        for (i in 0 until count) {
            val id = ids[i] ?: continue
            val nr = want[id]
            if (nr == null) { if (!animate) life[i] = 0f; leaving[i] = true } else r[i] = nr
        }
        if (!animate) compact()
        for ((id, rad) in items) {
            if (index(id) >= 0 || count >= maxItems) continue
            val i = count++
            ids[i] = id; r[i] = rad; leaving[i] = false; life[i] = 1f
            ang[i] = (rnd.nextFloat() - 0.5f) * 0.9f; spin[i] = 0f
            tag[i] = restTag(); tagV[i] = 0f
            vx[i] = 0f; vy[i] = 0f; lastVx[i] = 0f; lastVy[i] = 0f; accX[i] = 0f; accY[i] = 0f
            if (animate) {
                // Falls in from above, near the middle, so it's seen landing.
                val w = right - left; val h = bottom - top
                x[i] = left + w * (0.3f + rnd.nextFloat() * 0.4f)
                y[i] = top + h * (0.25f + rnd.nextFloat() * 0.3f)
                z[i] = DROP_HEIGHT; vz[i] = 0f
                spin[i] = (rnd.nextFloat() - 0.5f) * 5f
            } else {
                place(i)
                z[i] = 0f; vz[i] = 0f
            }
            keepInside(i)
        }
        wake()
    }

    /** Spreads a new item over the floor where there's room (for a cart that's simply there). */
    private fun place(i: Int) {
        var best = 0f; var bx = (left + right) / 2; var by = (top + bottom) / 2
        repeat(24) {
            val px = left + r[i] + rnd.nextFloat() * max(1f, right - left - 2 * r[i])
            val py = top + r[i] + rnd.nextFloat() * max(1f, bottom - top - 2 * r[i])
            var gap = Float.MAX_VALUE
            for (j in 0 until i) gap = min(gap, hypot(px - x[j], py - y[j]) - r[j] - r[i])
            if (gap > best || it == 0) { best = gap; bx = px; by = py }
        }
        x[i] = bx; y[i] = by
    }

    /** Lets everything come to rest at once (reduced motion, previews). */
    fun settle(steps: Int = 480) {
        for (i in 0 until count) { z[i] = 0f; vz[i] = 0f }
        wake()
        repeat(steps) { step(1f / 120f) }
        for (i in 0 until count) { vx[i] = 0f; vy[i] = 0f; spin[i] = 0f; tagV[i] = 0f; tag[i] = restTag(); lastVx[i] = 0f; lastVy[i] = 0f; accX[i] = 0f; accY[i] = 0f }
        landings = 0; impact = 0f
    }

    /** A shake: everything jumps a little and gets knocked about. [strength] 0..1.5. */
    fun kick(strength: Float) {
        val s = strength.coerceIn(0f, 1.5f)
        for (i in 0 until count) {
            val a = rnd.nextFloat() * 6.2832f
            val v = (0.25f + rnd.nextFloat() * 0.45f) * s * ppm
            vx[i] += cos(a) * v; vy[i] += sin(a) * v
            spin[i] += (rnd.nextFloat() - 0.5f) * 9f * s
            if (z[i] <= 0f) vz[i] = max(vz[i], 0.6f * s)
        }
        wake()
    }

    /**
     * A tap at ([px], [py]). The item under the finger hops and the ones around it are nudged away;
     * returns that item, or -1 when the tap missed (then the whole cart gets a small rattle).
     */
    fun poke(px: Float, py: Float): Int {
        var hit = -1
        for (i in count - 1 downTo 0) if (!leaving[i] && hypot(px - x[i], py - y[i]) <= r[i] * 1.05f) { hit = i; break }
        if (hit < 0) { kick(0.35f); return -1 }
        vz[hit] = max(vz[hit], 1.1f)
        spin[hit] += (if (px < x[hit]) 1 else -1) * 6f
        tagV[hit] += (if (px < x[hit]) -1 else 1) * 7f
        for (j in 0 until count) if (j != hit) {
            val dx = x[j] - x[hit]; val dy = y[j] - y[hit]
            val d = hypot(dx, dy)
            val reach = (r[j] + r[hit]) * 1.6f
            if (d in 0.001f..reach) {
                val f = (1f - d / reach) * 0.35f * ppm
                vx[j] += dx / d * f; vy[j] += dy / d * f
            }
        }
        wake()
        return hit
    }

    fun wake() { sleeping = false; quiet = 0 }

    fun shouldWake(): Boolean = sleeping && (abs(gx - sleepGx) > 0.35f || abs(gy - sleepGy) > 0.35f)

    /** Which way a tag hangs when nothing moves: "down" as the phone is held. */
    private fun restTag(): Float = if (hypot(gx, gy) < 0.8f) 0f else atan2(-gx, gy)

    fun step(dt0: Float) {
        landings = 0; impact = 0f
        if (sleeping) return
        val dt = min(dt0, 1f / 30f) / SUBSTEPS
        val ax = gx * SLOPE * ppm; val ay = gy * SLOPE * ppm
        val drag = FLOOR_DRAG * ppm
        var moving = false
        repeat(SUBSTEPS) {
            for (i in 0 until count) {
                if (leaving[i]) { life[i] -= dt * 4f; continue }
                if (z[i] > 0f || vz[i] > 0f) {
                    // In the air: falls straight down onto the floor.
                    vz[i] -= G * dt
                    z[i] += vz[i] * dt
                    if (z[i] <= 0f) {
                        val hit = -vz[i]
                        z[i] = 0f
                        vz[i] = if (hit > 0.5f) hit * 0.32f else 0f
                        if (hit > 0.3f) { landings++; impact = max(impact, hit) }
                    }
                } else {
                    vx[i] += ax * dt; vy[i] += ay * dt
                    val sp = hypot(vx[i], vy[i])
                    if (sp > 0f) { val k = max(0f, sp - drag * dt) / sp; vx[i] *= k; vy[i] *= k }
                }
                x[i] += vx[i] * dt; y[i] += vy[i] * dt
                ang[i] += spin[i] * dt
                spin[i] *= 1f - min(1f, 2.6f * dt)
            }
            repeat(ITERATIONS) { collide() }
            for (i in 0 until count) keepInside(i, record = true)
            for (i in 0 until count) swingTag(i, ax, ay, dt)
        }
        compact()
        for (i in 0 until count) {
            if (hypot(vx[i], vy[i]) > 0.012f * ppm || abs(spin[i]) > 0.15f || z[i] > 0f || vz[i] != 0f || abs(tagV[i]) > 0.08f || leaving[i]) moving = true
        }
        if (moving) quiet = 0 else if (++quiet > 30) { sleeping = true; sleepGx = gx; sleepGy = gy }
    }

    private val lastVx = FloatArray(maxItems); private val lastVy = FloatArray(maxItems)
    private val accX = FloatArray(maxItems); private val accY = FloatArray(maxItems)

    /**
     * The tag is a pendulum hanging from its item. It feels the lean of the phone minus how the item
     * itself is speeding up (so it lags behind when the item slides and swings on when it stops).
     */
    private fun swingTag(i: Int, ax: Float, ay: Float, dt: Float) {
        accX[i] = accX[i] * 0.75f + (vx[i] - lastVx[i]) / dt * 0.25f
        accY[i] = accY[i] * 0.75f + (vy[i] - lastVy[i]) / dt * 0.25f
        lastVx[i] = vx[i]; lastVy[i] = vy[i]
        val len = max(1f, r[i] * STRING)
        val gxP = ax - accX[i]; val gyP = ay - accY[i]
        val gl = hypot(gxP, gyP)
        if (gl > 0.05f * ppm) {
            var d = atan2(-gxP, gyP) - tag[i]
            while (d > Math.PI) d -= (2 * Math.PI).toFloat()
            while (d < -Math.PI) d += (2 * Math.PI).toFloat()
            tagV[i] += sin(d) * gl / len * dt
        }
        tagV[i] -= tagV[i] * min(1f, 3.2f * dt)
        tag[i] += tagV[i] * dt
    }

    private fun collide() {
        for (i in 0 until count) {
            if (leaving[i] || z[i] > 0.04f) continue
            for (j in i + 1 until count) {
                if (leaving[j] || z[j] > 0.04f) continue
                val dx = x[j] - x[i]; val dy = y[j] - y[i]
                val rr = r[i] + r[j]
                val d2 = dx * dx + dy * dy
                if (d2 >= rr * rr) continue
                val d = sqrt(d2).coerceAtLeast(0.001f)
                val nx = if (d2 > 0f) dx / d else 1f; val ny = if (d2 > 0f) dy / d else 0f
                val mi = r[i] * r[i]; val mj = r[j] * r[j]
                val wi = mj / (mi + mj); val wj = mi / (mi + mj)
                val pen = (rr - d) * 0.8f
                x[i] -= nx * pen * wi; y[i] -= ny * pen * wi
                x[j] += nx * pen * wj; y[j] += ny * pen * wj
                val rvx = vx[j] - vx[i]; val rvy = vy[j] - vy[i]
                val vn = rvx * nx + rvy * ny
                if (vn < 0f) {
                    val jn = -(1f + BOUNCE) * vn
                    vx[i] -= nx * jn * wi; vy[i] -= ny * jn * wi
                    vx[j] += nx * jn * wj; vy[j] += ny * jn * wj
                    // Rubbing sideways turns them a little.
                    val vt = rvx * -ny + rvy * nx
                    spin[i] -= vt / max(1f, r[i]) * 0.25f
                    spin[j] -= vt / max(1f, r[j]) * 0.25f
                    impact = max(impact, -vn / ppm)
                }
            }
        }
    }

    private fun keepInside(i: Int, record: Boolean = false) {
        val ri = r[i]
        val l = left + ri; val rr = right - ri; val t = top + ri; val b = bottom - ri
        fun hit(v: Float) { if (record) impact = max(impact, abs(v) / ppm) }
        if (x[i] < l) { x[i] = min(l, (left + right) / 2); if (vx[i] < 0f) { hit(vx[i]); spin[i] += vy[i] / max(1f, ri) * 0.3f; vx[i] = -vx[i] * BOUNCE } }
        if (x[i] > rr) { x[i] = max(rr, (left + right) / 2); if (vx[i] > 0f) { hit(vx[i]); spin[i] -= vy[i] / max(1f, ri) * 0.3f; vx[i] = -vx[i] * BOUNCE } }
        if (y[i] < t) { y[i] = min(t, (top + bottom) / 2); if (vy[i] < 0f) { hit(vy[i]); spin[i] -= vx[i] / max(1f, ri) * 0.3f; vy[i] = -vy[i] * BOUNCE } }
        if (y[i] > b) { y[i] = max(b, (top + bottom) / 2); if (vy[i] > 0f) { hit(vy[i]); spin[i] += vx[i] / max(1f, ri) * 0.3f; vy[i] = -vy[i] * BOUNCE } }
    }

    /** Drops items that have finished fading out. */
    private fun compact() {
        var k = 0
        for (i in 0 until count) {
            if (leaving[i] && life[i] <= 0f) continue
            if (k != i) {
                ids[k] = ids[i]; x[k] = x[i]; y[k] = y[i]; vx[k] = vx[i]; vy[k] = vy[i]; ang[k] = ang[i]; spin[k] = spin[i]
                r[k] = r[i]; z[k] = z[i]; vz[k] = vz[i]; life[k] = life[i]; leaving[k] = leaving[i]; tag[k] = tag[i]; tagV[k] = tagV[i]
                lastVx[k] = lastVx[i]; lastVy[k] = lastVy[i]; accX[k] = accX[i]; accY[k] = accY[i]
            }
            k++
        }
        for (i in k until count) ids[i] = null
        count = k
    }
}
