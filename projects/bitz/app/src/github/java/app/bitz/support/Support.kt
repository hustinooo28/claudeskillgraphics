package app.bitz.support

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** GitHub version: purchases only work in apps installed from Google Play, so it isn't offered. */
object Support {
    val state: StateFlow<SupportState> = MutableStateFlow(SupportState.Unavailable)
    @Suppress("UNUSED_PARAMETER") fun connect(ctx: Context) = Unit
    @Suppress("UNUSED_PARAMETER") fun buy(activity: Activity) = Unit
}
