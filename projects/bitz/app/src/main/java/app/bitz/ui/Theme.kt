package app.bitz.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bitz.R

/**
 * Bitz brand palette: branding orange + coin gold on white, black and three greys.
 * Flat everywhere; the branding gradient is reserved for the hero card.
 */
object Palette {
    val Orange = Color(0xFFE85002)
    val OrangeBright = Color(0xFFF16001)
    val Red = Color(0xFFC10801)
    val Sand = Color(0xFFD9C3AB)
    val Gold = Color(0xFFF5A915)
    val GoldDeep = Color(0xFFB97800)
    val GoldSoft = Color(0xFFFFE3A6)

    val Black = Color(0xFF000000)
    val White = Color(0xFFF9F9F9)
    val Paper = Color(0xFFFFFFFF)
    val Gray = Color(0xFF646464)
    val LightGray = Color(0xFFA7A7A7)
    val DarkGray = Color(0xFF333333)
    val Mist = Color(0xFFEFEFEF)
    val Line = Color(0xFFE4E4E4)
    val Coal = Color(0xFF141414)
    val Coal2 = Color(0xFF1E1E1E)

    /** Category/series colours: one orange, stepped down in strength, then greys. */
    val series = listOf(
        Orange, Orange.copy(alpha = 0.75f), Orange.copy(alpha = 0.55f), Orange.copy(alpha = 0.38f),
        Orange.copy(alpha = 0.24f), Gray, LightGray, Color(0xFFD6D6D6),
    )

    /** Late / over-budget: a deeper burnt orange, so the app stays orange-and-white. */
    val Burnt = Color(0xFFB23A00)
    val Deep = Color(0xFFC10801)

    /** Dark mode's oranges: the same hues, dimmer and deeper, so they don't glare on black. */
    val NightOrange = Color(0xFFC04A10)
    val NightBright = Color(0xFFC95A1E)
    val NightDeep = Color(0xFF8A2808)
    /** Orange text and small marks on black: a touch lighter than [NightOrange] so it stays readable. */
    val NightInk = Color(0xFFD2652C)

    private val DayGradient: Brush = Brush.linearGradient(
        0f to OrangeBright, 0.55f to Orange, 1f to Deep,
        start = Offset(0f, 0f), end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )
    private val NightGradient: Brush = Brush.linearGradient(
        0f to NightBright, 0.55f to NightOrange, 1f to NightDeep,
        start = Offset(0f, 0f), end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
    )

    /** The brand gradient: bright orange to deep red-orange, always paired with white; dimmer in dark mode. */
    val Gradient: Brush
        @androidx.compose.runtime.Composable @androidx.compose.runtime.ReadOnlyComposable
        get() = if (androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < 0.5f) NightGradient else DayGradient
}

@Immutable
data class Extra(
    val positive: Color,   // money in, savings — gold
    val negative: Color,   // late, over budget — red
    val warn: Color,
    val muted: Color,
    val hairline: Color,
    val tint: Color,       // soft orange wash
    val panel: Color,      // flat grey panel
    val ink: Color,        // solid buttons / dark tiles
    val onInk: Color,
)

val LocalExtra = staticCompositionLocalOf {
    Extra(Palette.Orange, Palette.Burnt, Palette.Orange, Palette.Gray, Color(0xFFEDEDED), Color(0xFFFFF1E8), Color(0xFFF3F3F3), Palette.Orange, Color.White)
}

private val Light = lightColorScheme(
    primary = Palette.Orange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE6D8),
    onPrimaryContainer = Color(0xFF3A1400),
    secondary = Palette.Orange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF1E8),
    onSecondaryContainer = Palette.Black,
    tertiary = Palette.DarkGray,
    background = Color(0xFFF3F2F0),
    onBackground = Color(0xFF111111),
    surface = Color(0xFFF3F2F0),
    onSurface = Color(0xFF111111),
    surfaceVariant = Palette.Mist,
    onSurfaceVariant = Palette.Gray,
    surfaceContainerLowest = Palette.Paper,
    surfaceContainerLow = Palette.Paper,
    surfaceContainer = Palette.Paper,
    surfaceContainerHigh = Palette.Paper,
    surfaceContainerHighest = Palette.Mist,
    outline = Palette.LightGray,
    outlineVariant = Palette.Line,
    error = Palette.Red,
)

private val Dark = darkColorScheme(
    primary = Palette.NightOrange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A1A08),
    onPrimaryContainer = Color(0xFFFFD9C4),
    secondary = Palette.NightOrange,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF3A1A08),
    onSecondaryContainer = Color(0xFFFFD9C4),
    tertiary = Palette.LightGray,
    background = Palette.Black,
    onBackground = Palette.White,
    surface = Palette.Black,
    onSurface = Palette.White,
    surfaceVariant = Palette.Coal2,
    onSurfaceVariant = Palette.LightGray,
    surfaceContainerLowest = Palette.Coal,
    surfaceContainerLow = Palette.Coal,
    surfaceContainer = Palette.Coal,
    surfaceContainerHigh = Palette.Coal2,
    surfaceContainerHighest = Palette.DarkGray,
    outline = Palette.Gray,
    outlineVariant = Palette.DarkGray,
    error = Color(0xFFFF5A3C),
)

/**
 * Inter (SIL OFL) — an open-source UI face in the same neo-grotesque family as Apple's San Francisco.
 * SF itself is licensed only for Apple platforms, so it can't ship inside an Android APK.
 * Text sizes use Inter; large sizes use Inter Display (like SF Text / SF Display).
 */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)
val InterDisplay = FontFamily(
    Font(R.font.inter_display_semibold, FontWeight.SemiBold),
    Font(R.font.inter_display_bold, FontWeight.Bold),
)

private val Reg = FontWeight.Normal
private val Med = FontWeight.Medium
private val Semi = FontWeight.SemiBold
private val Bold = FontWeight.Bold
/** Tabular figures so amounts don't jiggle while they count. */
private const val NUM = "tnum"

private fun d(w: FontWeight, size: Int, line: Int, track: Double) =
    TextStyle(fontFamily = InterDisplay, fontWeight = w, fontSize = size.sp, lineHeight = line.sp, letterSpacing = track.sp, fontFeatureSettings = NUM)
private fun t(w: FontWeight, size: Int, line: Int, track: Double) =
    TextStyle(fontFamily = Inter, fontWeight = w, fontSize = size.sp, lineHeight = line.sp, letterSpacing = track.sp, fontFeatureSettings = NUM)

// iOS-style scale: Large Title → Title → Headline → Body → Footnote → Caption.
private val Type = Typography(
    displayLarge = d(Bold, 40, 46, -1.0),
    displayMedium = d(Bold, 34, 40, -0.8),
    displaySmall = d(Semi, 28, 34, -0.6),
    headlineLarge = d(Bold, 32, 38, -0.8),     // large screen titles
    headlineMedium = d(Semi, 22, 28, -0.4),
    headlineSmall = d(Semi, 20, 25, -0.3),
    titleLarge = t(Semi, 19, 24, -0.4),        // section headers
    titleMedium = t(Semi, 16, 21, -0.3),       // row titles (Headline)
    titleSmall = t(Semi, 14, 19, -0.15),
    bodyLarge = t(Reg, 16, 22, -0.25),
    bodyMedium = t(Reg, 14, 19, -0.15),        // Subheadline
    bodySmall = t(Reg, 12, 16, -0.05),         // Footnote
    labelLarge = t(Semi, 15, 20, -0.2),        // buttons
    labelMedium = t(Med, 12, 16, -0.05),       // Caption
    labelSmall = t(Semi, 11, 13, 0.4),         // eyebrows (uppercase)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun BitzTheme(themePref: Int, content: @Composable () -> Unit) {
    val dark = when (themePref) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    // Orange + white. Greys only for secondary text and quiet surfaces.
    val extra = if (dark)
        Extra(Palette.NightInk, Color(0xFFE0784A), Palette.NightInk, Palette.LightGray, Palette.DarkGray, Color(0xFF231006),
            Palette.Coal2, Palette.NightOrange, Color.White)
    else
        Extra(Palette.Orange, Palette.Burnt, Palette.Orange, Palette.Gray, Color(0xFFEDEDED), Color(0xFFFFF1E8),
            Color(0xFFF3F3F3), Palette.Orange, Color.White)
    val scheme = if (dark) Dark else Light
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? android.app.Activity)?.window?.let { w ->
            androidx.core.view.WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalExtra provides extra) {
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = AppShapes) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides scheme.onBackground, content = content)
        }
    }
}
