package app.bitz.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette as ColorPalette
import app.bitz.data.Account
import app.bitz.data.AccountKind
import app.bitz.link.Sources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The real app icon and a matching card colour for a linked app.
 *
 * Bitz ships no third-party logos. The icon is read on the device from the app the user already
 * has installed (PackageManager, no network), and the card colour is picked from that icon. When
 * the app isn't installed, a monogram and an approximate fallback colour are used instead.
 */
@Immutable
data class AppArt(val icon: ImageBitmap?, val color: Color?)

object AppIcons {
    private val cache = mutableStateMapOf<String, AppArt>()

    fun cached(key: String?): AppArt? = key?.let { cache[it] }

    suspend fun load(ctx: Context, key: String?): AppArt? {
        if (key == null) return null
        cache[key]?.let { return it }
        val src = Sources.byKey(key) ?: return null
        if (src.packageHints.isEmpty()) return AppArt(null, null).also { cache[key] = it }
        val art = withContext(Dispatchers.IO) {
            runCatching {
                val pm = ctx.packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val pkg = pm.queryIntentActivities(launcher, 0)
                    .map { it.activityInfo.packageName }
                    .firstOrNull { p -> src.packageHints.any { p.lowercase().contains(it) } }
                    ?: return@runCatching AppArt(null, null)
                val bmp = pm.getApplicationIcon(pkg).toBitmap(144, 144)
                val pal = ColorPalette.from(bmp).maximumColorCount(12).generate()
                val swatch = pal.vibrantSwatch ?: pal.dominantSwatch ?: pal.darkVibrantSwatch
                AppArt(bmp.asImageBitmap(), swatch?.rgb?.let { Color(it) })
            }.getOrDefault(AppArt(null, null))
        }
        cache[key] = art
        return art
    }
}

@Composable
fun rememberAppArt(key: String?): AppArt? {
    val ctx = LocalContext.current
    val art by produceState(AppIcons.cached(key), key) { value = AppIcons.load(ctx, key) }
    return art
}

/** Card colours when the app isn't installed. Approximations of each brand's main colour. */
private val fallback = mapOf(
    "gcash" to Color(0xFF1A6BFF),
    "shopee" to Color(0xFFEE4D2D),
    "tiktok" to Color(0xFF151515),
    "maya" to Color(0xFF0E9F5D),
    "lazada" to Color(0xFF1B2072),
    "gotyme" to Color(0xFF243447),
    "bank" to Color(0xFF37474F),
)

@Immutable
data class WalletLook(val bg: Color, val fg: Color, val icon: ImageBitmap?)

@Composable
fun walletLook(a: Account): WalletLook {
    val art = rememberAppArt(a.source)
    val bg = art?.color ?: fallback[a.source] ?: when (a.kind) {
        AccountKind.CASH -> Color(0xFF2B3A42)
        AccountKind.SAVINGS -> Color(0xFF5B3A1E)
        AccountKind.CREDIT -> Color(0xFF3A3A44)
        else -> Color(0xFF3F3F46)
    }
    return WalletLook(bg, if (bg.luminance() > 0.6f) Color(0xFF111111) else Color.White, art?.icon)
}

/** The app's real icon if installed, otherwise a monogram. */
@Composable
fun AppLogo(key: String?, fallbackName: String, size: Dp, onCard: Boolean = false) {
    val art = rememberAppArt(key)
    val shape = RoundedCornerShape(size * 0.28f)
    if (art?.icon != null) {
        Image(art.icon, Sources.name(key), Modifier.size(size).clip(shape))
    } else {
        val label = (Sources.byKey(key)?.name ?: fallbackName).take(1).uppercase()
        Box(
            Modifier.size(size).clip(if (onCard) shape else CircleShape)
                .background(if (onCard) Color.White.copy(alpha = 0.22f) else extra.panel),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = if (onCard) Color.White else androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.42f).sp)
        }
    }
}
