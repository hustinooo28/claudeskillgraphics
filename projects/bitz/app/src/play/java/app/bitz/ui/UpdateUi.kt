package app.bitz.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Play Store version: updates come from Google Play, so there's no banner and no update settings. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun UpdateBanner(modifier: Modifier = Modifier) = Unit

@Composable
@Suppress("UNUSED_PARAMETER")
fun UpdateSettings(auto: Boolean, onAuto: (Boolean) -> Unit) = Unit
