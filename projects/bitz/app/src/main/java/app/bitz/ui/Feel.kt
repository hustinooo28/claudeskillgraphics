package app.bitz.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import app.bitz.R
import app.bitz.data.Repo

/** Sound + haptic feedback. Both can be switched off in Settings. */
object Feel {
    private var pool: SoundPool? = null
    private val ids = IntArray(7)

    fun init(ctx: Context) {
        if (pool != null) return
        val p = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        listOf(R.raw.sfx_tap, R.raw.sfx_select, R.raw.sfx_pop, R.raw.sfx_close, R.raw.sfx_success, R.raw.sfx_coin, R.raw.sfx_error)
            .forEachIndexed { i, res -> ids[i] = p.load(ctx, res, 1) }
        pool = p
    }

    enum class Kind(val sound: Int, val vol: Float) {
        TAP(0, 0.35f), SELECT(1, 0.4f), POP(2, 0.5f), CLOSE(3, 0.4f), SUCCESS(4, 0.6f), COIN(5, 0.6f), ERROR(6, 0.5f)
    }

    fun play(view: View, k: Kind) {
        val s = Repo.data.value.settings
        if (s.sounds) pool?.play(ids[k.sound], k.vol, k.vol, 1, 0, 1f)
        if (s.haptics) {
            val h = when (k) {
                Kind.TAP -> HapticFeedbackConstants.KEYBOARD_TAP
                Kind.SELECT -> HapticFeedbackConstants.CLOCK_TICK
                Kind.POP, Kind.CLOSE -> HapticFeedbackConstants.CONTEXT_CLICK
                Kind.SUCCESS, Kind.COIN ->
                    if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
                Kind.ERROR -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            }
            view.performHapticFeedback(h)
        }
    }
}

class FeelHandle(private val view: View) {
    fun tap() = Feel.play(view, Feel.Kind.TAP)
    fun select() = Feel.play(view, Feel.Kind.SELECT)
    fun pop() = Feel.play(view, Feel.Kind.POP)
    fun close() = Feel.play(view, Feel.Kind.CLOSE)
    fun success() = Feel.play(view, Feel.Kind.SUCCESS)
    fun coin() = Feel.play(view, Feel.Kind.COIN)
    fun error() = Feel.play(view, Feel.Kind.ERROR)
}

@Composable
fun rememberFeel(): FeelHandle {
    val v = LocalView.current
    return remember(v) { FeelHandle(v) }
}
