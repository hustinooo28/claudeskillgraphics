package app.bitz.jar

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import kotlin.math.sqrt

/**
 * One shared sensor listener for every jar on screen.
 *
 * - Tilt: TYPE_GRAVITY (falls back to a low-passed TYPE_ACCELEROMETER) gives the direction of "down".
 * - Slosh: TYPE_LINEAR_ACCELERATION is added on top, so jerking the phone sideways moves the coins.
 * - Shake: a sharp spike in linear acceleration bumps [shakes]; jars turn that into an upward kick.
 *
 * Values are in m/s² on SCREEN axes (+x right, +y down), already corrected for display rotation.
 * Listeners are registered only while at least one jar is resumed ([acquire] / [release]).
 * No permission is needed for these sensors.
 */
object Tilt : SensorEventListener {
    @Volatile var sx = 0f; private set
    @Volatile var sy = CoinSim.G; private set
    /** Increments on every detected shake; [shakePower] is 0..1.5. */
    @Volatile var shakes = 0; private set
    @Volatile var shakePower = 0f; private set
    /** True once any real sensor reading has arrived. */
    @Volatile var live = false; private set

    private var users = 0
    private var sm: SensorManager? = null
    /** Display rotation, read when listening starts (Bitz is portrait, so this is normally 0). */
    private var rotation = Surface.ROTATION_0
    private var hasGravity = false
    private var hasLinear = false

    // Device-axis state.
    private var gX = 0f; private var gY = CoinSim.G; private var gZ = 0f
    private var lX = 0f; private var lY = 0f
    private var lastShake = 0L

    fun acquire(ctx: Context) {
        if (users++ > 0) return
        val m = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        sm = m
        @Suppress("DEPRECATION")
        rotation = runCatching {
            if (Build.VERSION.SDK_INT >= 30) ctx.display?.rotation
            else (ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
        }.getOrNull() ?: Surface.ROTATION_0
        val gravity = m.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val accel = m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val linear = m.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        hasGravity = gravity != null
        hasLinear = linear != null
        if (gravity != null) m.registerListener(this, gravity, SensorManager.SENSOR_DELAY_GAME)
        if (linear != null) m.registerListener(this, linear, SensorManager.SENSOR_DELAY_GAME)
        // Without a gravity sensor, the raw accelerometer supplies both tilt (low-pass) and shake (high-pass).
        if (!hasGravity || !hasLinear) accel?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun release() {
        if (users == 0) return
        if (--users > 0) return
        sm?.unregisterListener(this)
        sm = null
        lX = 0f; lY = 0f
        publish()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onSensorChanged(e: SensorEvent) {
        live = true
        when (e.sensor.type) {
            Sensor.TYPE_GRAVITY -> { gX = e.values[0]; gY = e.values[1]; gZ = e.values[2] }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                // Light smoothing so sensor noise doesn't make the pile shimmer.
                lX += (e.values[0] - lX) * 0.5f; lY += (e.values[1] - lY) * 0.5f
                detectShake(e.values[0], e.values[1], e.values[2])
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val a = 0.12f
                if (!hasGravity) { gX += (e.values[0] - gX) * a; gY += (e.values[1] - gY) * a; gZ += (e.values[2] - gZ) * a }
                if (!hasLinear) {
                    val x = e.values[0] - gX; val y = e.values[1] - gY; val z = e.values[2] - gZ
                    lX += (x - lX) * 0.5f; lY += (y - lY) * 0.5f
                    detectShake(x, y, z)
                }
            }
        }
        publish()
    }

    private fun detectShake(x: Float, y: Float, z: Float) {
        val mag = sqrt(x * x + y * y + z * z)
        val now = System.nanoTime()
        if (mag > 9f && now - lastShake > 220_000_000L) {
            lastShake = now
            shakePower = ((mag - 9f) / 14f + 0.35f).coerceAtMost(1.5f)
            shakes++
        }
    }

    /**
     * The coins feel gravity plus the opposite of the phone's own acceleration (what the
     * accelerometer measures). Device axes are mapped to screen axes for the current rotation.
     */
    private fun publish() {
        val ax = gX + lX * 0.6f
        val ay = gY + lY * 0.6f
        val (dx, dy) = when (rotation) {
            Surface.ROTATION_90 -> -ay to ax
            Surface.ROTATION_180 -> -ax to -ay
            Surface.ROTATION_270 -> ay to -ax
            else -> ax to ay
        }
        sx = -dx
        sy = dy
    }
}
