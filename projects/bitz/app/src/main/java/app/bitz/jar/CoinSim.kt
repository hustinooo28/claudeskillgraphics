package app.bitz.jar

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Inside of the jar in pixels: a rounded rectangle with its own top (shoulder) and bottom corner
 * radii, plus the neck opening that new coins fall through.
 */
data class Bounds(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val rTop: Float, val rBottom: Float,
    val neckLeft: Float, val neckRight: Float,
    /** Where a dropped coin appears (above the lid). */
    val spawnY: Float,
) {
    val width get() = right - left
    val height get() = bottom - top
    val neckCenter get() = (neckLeft + neckRight) / 2f
}

/**
 * Rigid-body coin physics.
 *
 * Every coin is a disc with mass, moment of inertia, linear and angular velocity. Seen through the
 * glass (from slightly above, like a jar on a table), a disc is an ellipse: its long axis turns with
 * the coin (in-plane rotation), its short axis depends on how far the disc is tipped (tumble).
 *
 * Each frame, in sub-steps:
 * 1. gravity from the phone's sensors accelerates every coin;
 * 2. contacts are found between coins and with the glass, at the real contact points of their
 *    outlines (so an off-centre push makes a coin turn, and a tilted coin tips over);
 * 3. a sequential-impulse solver resolves the contacts: non-penetration, Coulomb friction
 *    (coins slide, roll and stick) and restitution (a little bounce on hard hits);
 * 4. positions are integrated and any leftover overlap is projected out;
 * 5. the tumble follows its own rigid-body rule: gravity tips a disc toward lying flat, unless it's
 *    wedged between neighbours (static friction holds it), and scraping contacts set it spinning.
 *
 * No allocations per frame. Units: positions in px, gravity in m/s² (screen axes, +y down),
 * converted with [ppm].
 */
class CoinSim(val maxCoins: Int = 240, seed: Int = 11) {
    companion object {
        const val ALIVE = 0
        const val ENTERING = 1
        const val LEAVING = 2
        const val G = 9.81f
        private const val SUBSTEPS = 4
        private const val WARM = 0.85f
        /** Deceleration (m/s²) from the coins rubbing on the jar's front and back glass. */
        private const val GLASS_DRAG = 0.6f
        private const val ITERATIONS = 8
        /** We look at the jar from about 22° above, so a coin lying flat still shows its face. */
        const val VIEW_TILT = 0.38f
        private const val FRICTION = 0.42f
        private const val BOUNCE_COIN = 0.22f
        private const val BOUNCE_GLASS = 0.32f
        private const val MAX_CONTACTS_PER_COIN = 8
    }

    private val rnd = Random(seed)

    var count = 0; private set
    val x = FloatArray(maxCoins); val y = FloatArray(maxCoins)
    val vx = FloatArray(maxCoins); val vy = FloatArray(maxCoins)
    /** Long-axis angle on screen (radians) and its angular velocity. */
    val axis = FloatArray(maxCoins)
    private val w = FloatArray(maxCoins)
    val r = FloatArray(maxCoins)
    private val mass = FloatArray(maxCoins)
    /** Tumble: tilt of the disc's normal from "lying flat", radians, and its angular velocity. */
    val flip = FloatArray(maxCoins)
    private val flipSpeed = FloatArray(maxCoins)
    /** Rotation of the design on the coin (fixed for its lifetime). */
    val ang = FloatArray(maxCoins)
    /** 1 = fully visible; leaving coins fade out. */
    val life = FloatArray(maxCoins)
    val state = IntArray(maxCoins)
    /** Picks the coin's face; stable for the coin's lifetime. */
    val face = IntArray(maxCoins)
    private val landed = BooleanArray(maxCoins)
    private val age = FloatArray(maxCoins)
    private val contacts = IntArray(maxCoins)
    private val preX = FloatArray(maxCoins); private val preY = FloatArray(maxCoins)
    /** Fixed direction scraping sets each coin tumbling. */
    private val tumbleSign = FloatArray(maxCoins)

    /** Disc thickness as a fraction of the radius. */
    val thickness = 0.2f
    /** Diagnostics switches (tests). */
    internal var tumble = true
    internal var rotate = true

    var bounds: Bounds? = null; private set
    var baseR = 10f; private set
    /** Pixels per metre: how big the jar is "in real life". */
    var ppm = 3000f; private set

    /** Gravity in m/s², screen axes. Set from the sensors every frame. */
    var gx = 0f
    var gy = G

    /** Lid opening, 0..1, eased toward open while coins go in or out. */
    var lid = 0f; private set
    var initialized = false
    var spawnGap = 0.07f

    private var pendingAdd = 0
    private var pendingRemove = 0
    private var spawnTimer = 0f
    private var removeTimer = 0f

    var sleeping = false; private set
    private var quietSteps = 0
    private var sleepGx = 0f; private var sleepGy = 0f

    // Per-step events, read by the UI for haptics and sound.
    /** Coins that landed for the first time in the last step. */
    var landings = 0; private set
    /** Hardest hit in the last step, m/s. */
    var impact = 0f; private set

    val alive: Int get() { var n = 0; for (i in 0 until count) if (state[i] != LEAVING) n++; return n }
    val busy: Boolean get() = pendingAdd > 0 || pendingRemove > 0 || (0 until count).any { state[it] != ALIVE }

    // ---------- shape ----------

    /** How much of the face you see: 1 = facing you, small = lying flat, negative = the back. */
    fun squash(i: Int): Float = sin(flip[i] + VIEW_TILT)

    /** Half-height of the outline across the long axis: the face ellipse plus the rim band. */
    private fun minorR(i: Int): Float {
        val c = abs(squash(i))
        return max(r[i] * c + r[i] * thickness * 0.5f * sqrt(max(0f, 1f - c * c)), r[i] * thickness * 0.55f)
    }

    /** Distance from the centre to the outline in direction (ux, uy) (a unit vector). */
    fun support(i: Int, ux: Float, uy: Float): Float {
        val ca = cos(axis[i]); val sa = sin(axis[i])
        val dl = ux * ca + uy * sa; val dm = -ux * sa + uy * ca
        val b = minorR(i)
        return sqrt(r[i] * r[i] * dl * dl + b * b * dm * dm)
    }

    private var spX = 0f; private var spY = 0f
    /** Outermost point of coin [i] in direction (ux, uy), relative to its centre → [spX], [spY]. */
    private fun supportPoint(i: Int, ux: Float, uy: Float) {
        val ca = cos(axis[i]); val sa = sin(axis[i])
        val dl = ux * ca + uy * sa; val dm = -ux * sa + uy * ca
        val a = r[i]; val b = minorR(i)
        val len = sqrt(a * a * dl * dl + b * b * dm * dm).coerceAtLeast(1e-6f)
        val lx = a * a * dl / len; val ly = b * b * dm / len
        spX = lx * ca - ly * sa; spY = lx * sa + ly * ca
    }

    private fun inertia(i: Int): Float { val b = minorR(i); return mass[i] * (r[i] * r[i] + b * b) / 4f }

    // ---------- lifecycle ----------

    /** How many coins make a full jar. */
    fun capacity(): Int {
        val b = bounds ?: return 0
        val area = b.width * b.height - (1f - PI.toFloat() / 4f) * (2 * b.rTop * b.rTop + 2 * b.rBottom * b.rBottom)
        // Coins mostly lie tipped over, so each takes about 0.55 of a face-on disc.
        return max(1, floor(0.78f * area / (PI.toFloat() * baseR * baseR * 0.55f)).toInt())
    }

    /**
     * Sets (or resizes) the jar. Coins already inside keep their relative position.
     * [coinR] is the average coin radius; [jarMetres] is how tall the inside of the jar is "in real life".
     */
    fun setBounds(b: Bounds, coinR: Float, jarMetres: Float = 0.16f) {
        val old = bounds
        if (old != null && old != b && count > 0) {
            val sx = b.width / old.width; val sy = b.height / old.height
            for (i in 0 until count) {
                x[i] = b.left + (x[i] - old.left) * sx; y[i] = b.top + (y[i] - old.top) * sy
                r[i] *= coinR / baseR
            }
        }
        bounds = b; baseR = coinR
        // Slower than real life so the motion reads well on a phone.
        ppm = b.height / jarMetres * 0.55f
        wake()
    }

    /** Adds or removes coins until the jar holds [n] (animated: they drop in or fly out). */
    fun target(n: Int) {
        val want = n.coerceIn(0, maxCoins)
        val have = alive + pendingAdd - pendingRemove
        if (want > have) {
            val add = want - have
            val cancel = min(add, pendingRemove); pendingRemove -= cancel; pendingAdd += add - cancel
        } else if (want < have) {
            val drop = have - want
            val cancel = min(drop, pendingAdd); pendingAdd -= cancel; pendingRemove += drop - cancel
        }
        wake()
    }

    /** Drops [n] extra coins in from the top. */
    fun drop(n: Int = 1) { pendingAdd = min(maxCoins - count, pendingAdd + n); wake() }

    /** Instantly fills the jar with [n] settled coins (no animation). */
    fun prefill(n: Int) {
        val b = bounds ?: return
        // A jar laid out with no room (zero width while measuring) has nothing to fill: never loop on it.
        if (baseR <= 0f || b.width <= 2f * baseR || b.height <= 2f * baseR) { count = 0; initialized = true; return }
        count = 0; pendingAdd = 0; pendingRemove = 0
        val want = n.coerceIn(0, maxCoins)
        // Loose layers of mostly flat coins, then let real physics settle them.
        val dx = baseR * 2.05f; val dy = baseR * 1.05f
        var row = 0
        var cy = b.bottom - baseR * 0.6f
        while (count < want && cy > b.top + baseR) {
            var cx = b.left + baseR + (if (row % 2 == 1) baseR else 0f)
            while (count < want && cx <= b.right - baseR) {
                spawnAt(cx, cy, ALIVE)
                cx += dx
            }
            row++; cy -= dy
        }
        val sgx = gx; val sgy = gy
        gx = 0f; gy = G
        repeat(240) { step(1f / 120f) }
        gx = sgx; gy = sgy
        for (i in 0 until count) { vx[i] = 0f; vy[i] = 0f; w[i] = 0f; flipSpeed[i] = 0f; landed[i] = true }
        landings = 0; impact = 0f
        sleeping = true; sleepGx = gx; sleepGy = gy
        initialized = true
    }

    /** A shake or a tap: throws the coins away from the floor (against gravity), spinning and tumbling. */
    fun kick(strength: Float) {
        val b = bounds ?: return
        val gl = max(0.5f, hypot(gx, gy))
        val ux = -gx / gl; val uy = -gy / gl
        val s = strength.coerceIn(0.05f, 1.6f)
        // Velocity that lifts a coin about strength × 30 % of the jar height.
        val v = sqrt(2f * G * ppm * b.height * 0.3f * s)
        for (i in 0 until count) if (state[i] == ALIVE) {
            val k = 0.55f + rnd.nextFloat() * 0.6f
            vx[i] += ux * v * k + (rnd.nextFloat() - 0.5f) * v * 0.5f
            vy[i] += uy * v * k + (rnd.nextFloat() - 0.5f) * v * 0.3f
            w[i] += (rnd.nextFloat() - 0.5f) * 14f * s
            flipSpeed[i] += (rnd.nextFloat() - 0.5f) * 30f * s
        }
        wake()
    }

    fun wake() { sleeping = false; quietSteps = 0 }

    /** True if gravity moved enough since the sim fell asleep to start it up again. */
    fun shouldWake(): Boolean = sleeping && (abs(gx - sleepGx) > 0.35f || abs(gy - sleepGy) > 0.35f || pendingAdd > 0 || pendingRemove > 0)

    private fun spawnAt(sx: Float, sy: Float, st: Int) {
        if (count >= maxCoins) return
        val i = count++
        x[i] = sx; y[i] = sy; vx[i] = 0f; vy[i] = 0f
        r[i] = baseR * (0.92f + rnd.nextFloat() * 0.16f)
        mass[i] = (r[i] / baseR).let { it * it }
        ang[i] = rnd.nextFloat() * 6.283f
        life[i] = 1f; state[i] = st; face[i] = rnd.nextInt(1 shl 20)
        landed[i] = st == ALIVE; age[i] = 0f; contacts[i] = 0
        tumbleSign[i] = if (rnd.nextBoolean()) 1f else -1f
        if (st == ENTERING) {
            axis[i] = rnd.nextFloat() * PI.toFloat()
            w[i] = (rnd.nextFloat() - 0.5f) * 8f
            flip[i] = rnd.nextFloat() * 6.283f
            flipSpeed[i] = (9f + rnd.nextFloat() * 9f) * tumbleSign[i]
        } else {
            // Placed coins start roughly flat, a few propped up at an angle.
            axis[i] = (rnd.nextFloat() - 0.5f) * 0.5f
            w[i] = 0f
            flip[i] = if (rnd.nextFloat() < 0.3f) (0.5f + rnd.nextFloat() * 0.8f) * tumbleSign[i] else (rnd.nextFloat() - 0.5f) * 0.4f
            flipSpeed[i] = 0f
        }
    }

    private fun removeAt(i: Int) {
        val j = --count
        if (i == j) return
        x[i] = x[j]; y[i] = y[j]; vx[i] = vx[j]; vy[i] = vy[j]; axis[i] = axis[j]; w[i] = w[j]
        r[i] = r[j]; mass[i] = mass[j]; flip[i] = flip[j]; flipSpeed[i] = flipSpeed[j]; ang[i] = ang[j]
        life[i] = life[j]; state[i] = state[j]; face[i] = face[j]; landed[i] = landed[j]; age[i] = age[j]
        contacts[i] = contacts[j]; tumbleSign[i] = tumbleSign[j]
    }

    // ---------- stepping ----------

    /** Advances the simulation by [dt] seconds. */
    fun step(dt: Float) {
        val b = bounds ?: return
        if (baseR <= 0f || b.width <= 2f * baseR || b.height <= 2f * baseR) return
        landings = 0; impact = 0f
        val d = dt.coerceIn(0f, 1f / 30f)

        // Queue: coins drop in through the neck one after another; removals leave from the top.
        spawnTimer -= d; removeTimer -= d
        if (pendingAdd > 0 && spawnTimer <= 0f && count < maxCoins) {
            val half = (b.neckRight - b.neckLeft) / 2f - baseR
            spawnAt(b.neckCenter + (rnd.nextFloat() * 2f - 1f) * max(0f, half) * 0.7f, b.spawnY, ENTERING)
            pendingAdd--; spawnTimer = if (pendingAdd > 20) spawnGap * 0.35f else spawnGap
        }
        if (pendingRemove > 0 && removeTimer <= 0f) {
            var best = -1
            for (i in 0 until count) if (state[i] == ALIVE && (best < 0 || y[i] < y[best])) best = i
            if (best >= 0) { state[best] = LEAVING; pendingRemove-- } else pendingRemove = 0
            removeTimer = if (pendingRemove > 20) 0.02f else 0.045f
        }

        val h = d / SUBSTEPS
        val gax = gx * ppm; val gay = gy * ppm
        val fall = G * ppm
        val vmax = baseR * 0.8f / max(h, 1e-4f)
        repeat(SUBSTEPS) {
            // 1. Forces.
            for (i in 0 until count) {
                when (state[i]) {
                    ALIVE -> { vx[i] += gax * h; vy[i] += gay * h }
                    ENTERING -> { vy[i] += fall * h; vx[i] += (b.neckCenter - x[i]) * 0.5f * h }
                    LEAVING -> {
                        vx[i] = (b.neckCenter - x[i]) * 10f
                        vy[i] = min(vy[i], 0f) - fall * 0.35f * h - b.height * 2.5f * h
                    }
                }
                val sp = hypot(vx[i], vy[i]); if (sp > vmax) { vx[i] *= vmax / sp; vy[i] *= vmax / sp }
                contacts[i] = 0
            }
            // 2–3. Contacts and impulses.
            findContacts(b)
            prepareContacts()
            repeat(ITERATIONS) { solveContacts() }
            remember()
            // 4. Integrate, then project out leftover overlap.
            for (i in 0 until count) {
                x[i] += vx[i] * h; y[i] += vy[i] * h
                axis[i] += w[i] * h
            }
            for (i in 0 until count) { preX[i] = x[i]; preY[i] = y[i] }
            repeat(2) { projectPairs(); for (i in 0 until count) if (state[i] == ALIVE) projectWalls(i, b) }
            // What the projection undid was motion into a contact: drop that part of the velocity too,
            // or it builds up in deep piles faster than the impulses can take it out.
            for (i in 0 until count) if (state[i] == ALIVE) {
                val ddx = x[i] - preX[i]; val ddy = y[i] - preY[i]
                val dl = hypot(ddx, ddy)
                if (dl > 1e-3f) {
                    val ux = ddx / dl; val uy = ddy / dl
                    val vn = vx[i] * ux + vy[i] * uy
                    if (vn < 0f) { vx[i] -= ux * vn; vy[i] -= uy * vn }
                }
            }
            // 5. Tumble, landing and the other states.
            for (i in 0 until count) {
                when (state[i]) {
                    ALIVE -> {
                        val n = contacts[i]
                        val tip = 0.5f * fall / max(1f, r[i]) // ≈ g / r: how fast a disc on its rim falls over
                        flipSpeed[i] += when {
                            n >= 3 -> -tip * 0.08f * sin(2f * flip[i]) // wedged: static friction mostly holds it
                            n >= 1 -> -tip * sin(2f * flip[i])
                            else -> 0f
                        } * h
                        if (n >= 3) flipSpeed[i] *= exp(-22f * h) else if (n >= 1) flipSpeed[i] *= exp(-7f * h)
                        // Leaning on two or more coins, static friction holds a slow tilt where it is.
                        if (n >= 2 && abs(flipSpeed[i]) < 2.5f) flipSpeed[i] = 0f
                        if (tumble) flip[i] += flipSpeed[i] * h
                        if (n >= 1) {
                            w[i] *= exp(-1.2f * h) // rolling resistance
                            // The jar has depth: coins rub on its front and back glass (Coulomb, so they
                            // really stop instead of creeping forever).
                            val sp = hypot(vx[i], vy[i]); val dv = GLASS_DRAG * ppm * h
                            if (sp <= dv) { vx[i] = 0f; vy[i] = 0f } else { vx[i] -= vx[i] / sp * dv; vy[i] -= vy[i] / sp * dv }
                            val dw = dv / max(1f, r[i]); w[i] = if (abs(w[i]) <= dw) 0f else w[i] - sign(w[i]) * dw
                        }
                        if (!rotate) w[i] = 0f
                        age[i] += h
                        if (!landed[i] && age[i] > 0.8f) landed[i] = true
                    }
                    ENTERING -> {
                        // Keep it inside the neck until it's through.
                        val l = b.neckLeft + r[i]; val rr = b.neckRight - r[i]
                        if (x[i] < l) x[i] = l; if (x[i] > rr) x[i] = rr
                        flip[i] += flipSpeed[i] * h
                        if (y[i] >= b.top + r[i]) state[i] = ALIVE
                    }
                    LEAVING -> { life[i] -= h / 0.45f; flip[i] += 14f * h; axis[i] += 3f * h }
                }
            }
        }
        var i = 0
        while (i < count) { if (state[i] == LEAVING && (life[i] <= 0f || y[i] < b.spawnY - baseR * 4)) removeAt(i) else i++ }

        // Ease the lid open while anything is moving through the neck.
        val lidTarget = if (busy) 1f else 0f
        lid += (lidTarget - lid) * min(1f, d * if (lidTarget > lid) 14f else 6f)

        // Fall asleep when nothing has moved for a while (saves battery; sensors wake it).
        var fastest = 0f
        for (k in 0 until count) fastest = max(fastest, abs(vx[k]) + abs(vy[k]) + abs(w[k]) * r[k] + abs(flipSpeed[k]) * r[k] * 0.3f)
        if (!busy && fastest < 0.03f * ppm && lid < 0.02f) {
            if (++quietSteps > 30) { sleeping = true; sleepGx = gx; sleepGy = gy; lid = 0f }
        } else quietSteps = 0
    }

    // ---------- contacts ----------

    private val cap = maxCoins * MAX_CONTACTS_PER_COIN
    private var nc = 0
    private val cA = IntArray(cap); private val cB = IntArray(cap)       // cA = -1: the glass
    private val cNx = FloatArray(cap); private val cNy = FloatArray(cap) // normal, from A to B
    private val cAx = FloatArray(cap); private val cAy = FloatArray(cap) // contact point relative to A
    private val cBx = FloatArray(cap); private val cBy = FloatArray(cap) // … relative to B
    private val cKn = FloatArray(cap); private val cKt = FloatArray(cap)
    private val cBias = FloatArray(cap)
    private val cJn = FloatArray(cap); private val cJt = FloatArray(cap)
    private val cIIa = FloatArray(cap); private val cIIb = FloatArray(cap)
    private val cKey = LongArray(cap)

    // Warm starting: each contact starts from the impulse it needed last substep, so the weight of a deep
    // pile reaches the floor in a few iterations instead of the bottom coins sinking and popping back.
    private val tabMask = Integer.highestOneBit(cap * 2) * 2 - 1
    private val tKey = LongArray(tabMask + 1); private val tGen = IntArray(tabMask + 1)
    private val tJn = FloatArray(tabMask + 1); private val tJt = FloatArray(tabMask + 1)
    private var gen = 1
    private fun slot(key: Long): Int { val h = key * -7046029254386353131L; return (h ushr 40).toInt() and tabMask }

    private fun remember() {
        gen++
        for (k in 0 until nc) {
            var sl = slot(cKey[k])
            while (tGen[sl] == gen) sl = (sl + 1) and tabMask
            tGen[sl] = gen; tKey[sl] = cKey[k]; tJn[sl] = cJn[k]; tJt[sl] = cJt[k]
        }
    }

    private fun warmStart(k: Int) {
        var sl = slot(cKey[k])
        while (tGen[sl] == gen) {
            if (tKey[sl] == cKey[k]) {
                cJn[k] = tJn[sl] * WARM; cJt[k] = tJt[sl] * WARM
                val tx = -cNy[k]; val ty = cNx[k]
                applyImpulse(k, cNx[k] * cJn[k] + tx * cJt[k], cNy[k] * cJn[k] + ty * cJt[k])
                return
            }
            sl = (sl + 1) and tabMask
        }
    }

    private var cols = 0; private var rows = 0; private var cell = 1f
    private var heads = IntArray(0)
    private val next = IntArray(maxCoins)

    private fun addContact(a: Int, bI: Int, nx: Float, ny: Float, px: Float, py: Float) {
        if (nc >= cap) return
        val k = nc++
        cA[k] = a; cB[k] = bI; cNx[k] = nx; cNy[k] = ny
        if (a >= 0) { cAx[k] = px - x[a]; cAy[k] = py - y[a] } else { cAx[k] = 0f; cAy[k] = 0f }
        cBx[k] = px - x[bI]; cBy[k] = py - y[bI]
        cJn[k] = 0f; cJt[k] = 0f
        cKey[k] = if (a >= 0) a.toLong() * 65536L + bI else {
            val f = when { ny < -0.999f -> 1; ny > 0.999f -> 2; nx > 0.999f -> 3; nx < -0.999f -> 4; else -> 0 }
            (1L shl 40) + bI * 8L + f
        }
        if (a >= 0) contacts[a]++
        contacts[bI]++
    }

    private fun findContacts(b: Bounds) {
        nc = 0
        cell = baseR * 2.3f
        val c = ceil(b.width / cell).toInt() + 2; val rw = ceil(b.height / cell).toInt() + 2
        if (c != cols || rw != rows) { cols = c; rows = rw; heads = IntArray(cols * rows) }
        heads.fill(-1)
        for (i in 0 until count) if (state[i] == ALIVE) {
            val cx = ((x[i] - b.left) / cell).toInt().coerceIn(0, cols - 1)
            val cy = ((y[i] - b.top) / cell).toInt().coerceIn(0, rows - 1)
            val k = cy * cols + cx
            next[i] = heads[k]; heads[k] = i
        }
        for (cy in 0 until rows) for (cx in 0 until cols) {
            var i = heads[cy * cols + cx]
            while (i >= 0) {
                var j = next[i]; while (j >= 0) { pairContact(i, j); j = next[j] }
                if (cx + 1 < cols) { j = heads[cy * cols + cx + 1]; while (j >= 0) { pairContact(i, j); j = next[j] } }
                if (cy + 1 < rows) {
                    if (cx > 0) { j = heads[(cy + 1) * cols + cx - 1]; while (j >= 0) { pairContact(i, j); j = next[j] } }
                    j = heads[(cy + 1) * cols + cx]; while (j >= 0) { pairContact(i, j); j = next[j] }
                    if (cx + 1 < cols) { j = heads[(cy + 1) * cols + cx + 1]; while (j >= 0) { pairContact(i, j); j = next[j] } }
                }
                i = next[i]
            }
        }
        for (i in 0 until count) if (state[i] == ALIVE) wallContacts(i, b)
    }

    /** Two coins: the outermost points of each toward the other; touching if they cross. */
    private fun pairContact(i: Int, j: Int) {
        val dx = x[j] - x[i]; val dy = y[j] - y[i]
        val far = r[i] + r[j] + 1f
        val d2 = dx * dx + dy * dy
        if (d2 >= far * far) return
        val dd = sqrt(max(d2, 1e-6f))
        val nx = if (d2 > 1e-6f) dx / dd else 0f
        val ny = if (d2 > 1e-6f) dy / dd else 1f
        supportPoint(i, nx, ny); val ax = x[i] + spX; val ay = y[i] + spY
        supportPoint(j, -nx, -ny); val bx = x[j] + spX; val by = y[j] + spY
        val depth = (ax - bx) * nx + (ay - by) * ny
        if (depth < -0.5f) return
        addContact(i, j, nx, ny, (ax + bx) / 2f, (ay + by) / 2f)
    }

    /** The glass: floor, walls, shoulders and the rounded corners. Normals point into the jar. */
    private fun wallContacts(i: Int, b: Bounds) {
        val cx = x[i]; val cy = y[i]
        val ci = cornerOf(i, b)
        if (ci >= 0) {
            val ux = cornerUx; val uy = cornerUy
            supportPoint(i, ux, uy)
            if (cornerDist + ux * spX + uy * spY > cornerRad - 0.5f) addContact(-1, i, -ux, -uy, cx + spX, cy + spY)
        }
        supportPoint(i, 0f, 1f); if (cy + spY > b.bottom - 0.5f) addContact(-1, i, 0f, -1f, cx + spX, cy + spY)
        supportPoint(i, 0f, -1f); if (cy + spY < b.top + 0.5f) addContact(-1, i, 0f, 1f, cx + spX, cy + spY)
        supportPoint(i, -1f, 0f); if (cx + spX < b.left + 0.5f) addContact(-1, i, 1f, 0f, cx + spX, cy + spY)
        supportPoint(i, 1f, 0f); if (cx + spX > b.right - 0.5f) addContact(-1, i, -1f, 0f, cx + spX, cy + spY)
    }

    private var cornerUx = 0f; private var cornerUy = 0f; private var cornerDist = 0f; private var cornerRad = 0f
    private var cornerCx = 0f; private var cornerCy = 0f
    /**
     * Which rounded corner coin [i]'s centre sits in (0–3, or -1 for none). Fills the corner's centre and
     * radius and the unit direction from that centre to the coin. Contacts and projection both use this.
     */
    private fun cornerOf(i: Int, b: Bounds): Int {
        val cx = x[i]; val cy = y[i]
        val rb = b.rBottom; val rt = b.rTop
        val k = when {
            cx < b.left + rb && cy > b.bottom - rb -> { cornerCx = b.left + rb; cornerCy = b.bottom - rb; cornerRad = rb; 0 }
            cx > b.right - rb && cy > b.bottom - rb -> { cornerCx = b.right - rb; cornerCy = b.bottom - rb; cornerRad = rb; 1 }
            cx < b.left + rt && cy < b.top + rt -> { cornerCx = b.left + rt; cornerCy = b.top + rt; cornerRad = rt; 2 }
            cx > b.right - rt && cy < b.top + rt -> { cornerCx = b.right - rt; cornerCy = b.top + rt; cornerRad = rt; 3 }
            else -> -1
        }
        if (k < 0) return -1
        val dx = cx - cornerCx; val dy = cy - cornerCy; val l = hypot(dx, dy)
        if (l < 1e-4f) return -1
        cornerUx = dx / l; cornerUy = dy / l; cornerDist = l
        return k
    }

    private fun prepareContacts() {
        val threshold = 0.25f * ppm
        for (k in 0 until nc) {
            val a = cA[k]; val bI = cB[k]
            val nx = cNx[k]; val ny = cNy[k]; val tx = -ny; val ty = nx
            val ima = if (a >= 0) 1f / mass[a] else 0f; val imb = 1f / mass[bI]
            val iia = if (a >= 0) 1f / inertia(a) else 0f; val iib = 1f / inertia(bI)
            cIIa[k] = iia; cIIb[k] = iib
            val rna = cAx[k] * ny - cAy[k] * nx; val rnb = cBx[k] * ny - cBy[k] * nx
            val rta = cAx[k] * ty - cAy[k] * tx; val rtb = cBx[k] * ty - cBy[k] * tx
            cKn[k] = 1f / (ima + imb + rna * rna * iia + rnb * rnb * iib)
            cKt[k] = 1f / (ima + imb + rta * rta * iia + rtb * rtb * iib)
            // Closing speed along the normal: a hard hit bounces a little, and is reported for haptics/sound.
            val hit = -relVel(k, nx, ny)
            cBias[k] = if (hit > threshold) hit * (if (a < 0) BOUNCE_GLASS else BOUNCE_COIN) else 0f
            // A real hit also knocks the coin over a little (a turn out of the screen's plane).
            if (cBias[k] > 0f) {
                val kick = hit / max(1f, r[bI]) * 0.25f
                flipSpeed[bI] += tumbleSign[bI] * kick
                if (a >= 0) flipSpeed[a] += tumbleSign[a] * kick
            }
            if (cBias[k] == 0f) warmStart(k) // (a bounce starts fresh)
            val hitMs = hit / ppm
            if (hitMs > impact) impact = hitMs
            if (hitMs > 0.12f) {
                if (!landed[bI]) { landed[bI] = true; landings++ }
                if (a >= 0 && !landed[a]) { landed[a] = true; landings++ }
            }
        }
    }

    /** Velocity of B's contact point relative to A's, along (ux, uy). */
    private fun relVel(k: Int, ux: Float, uy: Float): Float {
        val a = cA[k]; val bI = cB[k]
        var rvx = vx[bI] - w[bI] * cBy[k]; var rvy = vy[bI] + w[bI] * cBx[k]
        if (a >= 0) { rvx -= vx[a] - w[a] * cAy[k]; rvy -= vy[a] + w[a] * cAx[k] }
        return rvx * ux + rvy * uy
    }

    private fun applyImpulse(k: Int, px: Float, py: Float) {
        val a = cA[k]; val bI = cB[k]
        vx[bI] += px / mass[bI]; vy[bI] += py / mass[bI]
        w[bI] += (cBx[k] * py - cBy[k] * px) * cIIb[k]
        if (a >= 0) {
            vx[a] -= px / mass[a]; vy[a] -= py / mass[a]
            w[a] -= (cAx[k] * py - cAy[k] * px) * cIIa[k]
        }
    }

    private fun solveContacts() {
        for (k in 0 until nc) {
            val nx = cNx[k]; val ny = cNy[k]; val tx = -ny; val ty = nx
            // Non-penetration (plus restitution).
            val vn = relVel(k, nx, ny)
            var jn = cKn[k] * (-vn + cBias[k])
            val oldN = cJn[k]; cJn[k] = max(0f, oldN + jn); jn = cJn[k] - oldN
            applyImpulse(k, nx * jn, ny * jn)
            // Coulomb friction: tangential impulse limited by µ × normal impulse.
            val vt = relVel(k, tx, ty)
            var jt = cKt[k] * -vt
            val maxF = FRICTION * cJn[k]
            val oldT = cJt[k]; cJt[k] = (oldT + jt).coerceIn(-maxF, maxF); jt = cJt[k] - oldT
            applyImpulse(k, tx * jt, ty * jt)
        }
    }

    // ---------- leftover overlap ----------

    private fun projectPairs() {
        for (k in 0 until nc) {
            val i = cA[k]; if (i < 0) continue
            val j = cB[k]
            val dx = x[j] - x[i]; val dy = y[j] - y[i]
            val dd = hypot(dx, dy).coerceAtLeast(1e-4f)
            val ux = dx / dd; val uy = dy / dd
            val depth = support(i, ux, uy) + support(j, -ux, -uy) - dd
            if (depth <= 0.2f) continue
            val wi = 1f / mass[i]; val wj = 1f / mass[j]
            val corr = (depth - 0.2f) * 0.8f / (wi + wj)
            x[i] -= ux * corr * wi; y[i] -= uy * corr * wi
            x[j] += ux * corr * wj; y[j] += uy * corr * wj
        }
    }

    /** Keeps coin [i] inside the rounded-rectangle jar: the same walls [wallContacts] sees. */
    private fun projectWalls(i: Int, b: Bounds) {
        var e = support(i, 0f, 1f); if (y[i] + e > b.bottom) y[i] = b.bottom - e
        e = support(i, 0f, -1f); if (y[i] - e < b.top) y[i] = b.top + e
        e = support(i, -1f, 0f); if (x[i] - e < b.left) x[i] = b.left + e
        e = support(i, 1f, 0f); if (x[i] + e > b.right) x[i] = b.right - e
        if (cornerOf(i, b) >= 0) {
            val s = support(i, cornerUx, cornerUy)
            if (cornerDist + s > cornerRad) {
                val d = max(0f, cornerRad - s)
                x[i] = cornerCx + cornerUx * d; y[i] = cornerCy + cornerUy * d
            }
        }
    }
}
