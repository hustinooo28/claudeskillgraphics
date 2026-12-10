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
    private val ids = IntArray(Kind.entries.size)

    fun init(ctx: Context) {
        if (pool != null) return
        val p = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        Kind.entries.forEach { k -> ids[k.ordinal] = p.load(ctx, k.res, 1) }
        pool = p
    }

    /** Each moment has its own sound; volumes are balanced by measured loudness (taps stay very quiet). */
    enum class Kind(val res: Int, val vol: Float) {
        TAP(R.raw.sfx_tap, 0.14f),          // any press
        SELECT(R.raw.sfx_select, 0.4f),     // toggles, tabs, chips, saving a form
        POP(R.raw.sfx_pop, 0.45f),          // a sheet opens
        MENU(R.raw.sfx_menu, 0.45f),        // quick-add opens
        CLOSE(R.raw.sfx_close, 0.4f),
        COIN(R.raw.sfx_coin, 0.9f),         // paying a due
        INCOME(R.raw.sfx_income, 0.55f),    // money came in
        SAVE(R.raw.sfx_save, 0.65f),        // money into a goal
        SUCCESS(R.raw.sfx_success, 0.9f),   // milestone, goal reached, linked, unlocked
        FLIP(R.raw.sfx_flip, 0.7f),         // hide / show amounts
        ERROR(R.raw.sfx_error, 0.5f),
        THUD(R.raw.sfx_thud, 0.7f),         // something landing in the basket
    }

    /** A coin hitting glass or another coin: the coin sound, quieter and pitched up, never twice the same. */
    fun clink(strength: Float) {
        val s = Repo.data.value.settings
        if (!s.sounds || !s.jarFeedback) return
        val v = 0.08f + 0.32f * strength.coerceIn(0f, 1f)
        pool?.play(ids[Kind.COIN.ordinal], v, v, 0, 0, 1.35f + kotlin.random.Random.nextFloat() * 0.5f)
    }

    /** Something landing in the basket: a soft thud, quieter for small bumps, never twice the same. */
    fun thud(strength: Float) {
        val s = Repo.data.value.settings
        if (!s.sounds || !s.jarFeedback) return
        val v = 0.15f + 0.55f * strength.coerceIn(0f, 1f)
        pool?.play(ids[Kind.THUD.ordinal], v, v, 0, 0, 0.85f + kotlin.random.Random.nextFloat() * 0.3f)
    }

    fun play(view: View, k: Kind) {
        val s = Repo.data.value.settings
        if (s.sounds) pool?.play(ids[k.ordinal], k.vol, k.vol, 1, 0, 1f)
        if (s.haptics) {
            val h = when (k) {
                Kind.TAP -> HapticFeedbackConstants.KEYBOARD_TAP
                Kind.SELECT, Kind.FLIP -> HapticFeedbackConstants.CLOCK_TICK
                Kind.POP, Kind.CLOSE, Kind.MENU -> HapticFeedbackConstants.CONTEXT_CLICK
                Kind.SUCCESS, Kind.COIN, Kind.INCOME, Kind.SAVE, Kind.THUD ->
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
    fun menu() = Feel.play(view, Feel.Kind.MENU)
    fun flip() = Feel.play(view, Feel.Kind.FLIP)
    fun play(k: Feel.Kind) = Feel.play(view, k)
}

@Composable
fun rememberFeel(): FeelHandle {
    val v = LocalView.current
    return remember(v) { FeelHandle(v) }
}
