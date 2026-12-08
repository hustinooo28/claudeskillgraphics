package app.bitz.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.bitz.data.Account
import app.bitz.data.AccountKind
import app.bitz.data.money
import app.bitz.link.Sources
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private val PEEK = 46.dp        // visible strip of each card while tucked in
private val OPEN = 132.dp       // how far a tapped card slides out
private val CARD_H = 156.dp
private val POCKET_H = 200.dp
private val TUCK = 6.dp         // pocket lip over the last card
private val TAB = 34.dp

/**
 * A wallet: account cards in their app's colours, tucked into a stitched orange pocket that shows
 * the headline number. Cards slide up out of the pocket one after another when the screen opens;
 * tapping a card pulls it out to show its details, tapping again tucks it back in.
 */
@Composable
fun WalletStack(
    accounts: List<Account>,
    cur: String,
    label: String,
    amount: Double,
    sub: String?,
    hidden: Boolean,
    onHide: () -> Unit,
    onEdit: (Account) -> Unit,
    modifier: Modifier = Modifier,
    onSeeAll: (() -> Unit)? = null,
    openId: String? = null,
) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(openId) }
    val tab = if (onSeeAll != null) TAB else 0.dp
    val peeks = accounts.map { a -> animateDpAsState(if (open == a.id) OPEN else PEEK, spring(dampingRatio = 0.78f, stiffness = 380f), label = "peek").value }
    val pocketTop = tab + peeks.fold(0.dp) { s, p -> s + p } - TUCK

    Box(modifier.fillMaxWidth().height(pocketTop + POCKET_H)) {
        if (onSeeAll != null) {
            Box(
                Modifier.padding(horizontal = 26.dp).fillMaxWidth().height(TAB + 24.dp)
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(extra.panel)
                    .pressable(scaleTo = 0.98f, onClick = onSeeAll),
                contentAlignment = Alignment.TopCenter,
            ) {
                Row(Modifier.height(TAB), verticalAlignment = Alignment.CenterVertically) {
                    Text("See all", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = extra.muted, modifier = Modifier.size(14.dp))
                }
            }
        }

        var top = tab
        accounts.forEachIndexed { i, a ->
            val cardTop = top
            top += peeks[i]
            // Slide up out of the pocket, staggered, on first show.
            val rise = remember(a.id) { Animatable(if (Motion.entrance) 0f else 1f) }
            LaunchedEffect(a.id) {
                if (rise.value < 1f) { snapshotFlow { app.bitz.Launch.ready }.first { it }; delay(220L + i * 80L); rise.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 260f)) }
            }
            val hiddenDrop = pocketTop - cardTop + 12.dp
            WalletCard(
                a, cur, hidden, open == a.id,
                Modifier.offset { IntOffset(0, (cardTop + hiddenDrop * (1f - rise.value)).roundToPx()) },
                onTap = { open = if (open == a.id) null else a.id },
                onEdit = { onEdit(a) },
                onOpenApp = Sources.byKey(a.source)?.takeIf { it.packageHints.isNotEmpty() }?.let { s -> { Sources.open(ctx, s) } },
            )
        }

        Pocket(label, amount, cur, sub, hidden, onHide, Modifier.offset { IntOffset(0, pocketTop.roundToPx()) })
    }
}

@Composable
private fun WalletCard(
    a: Account, cur: String, hidden: Boolean, isOpen: Boolean, modifier: Modifier,
    onTap: () -> Unit, onEdit: () -> Unit, onOpenApp: (() -> Unit)?,
) {
    val look = walletLook(a)
    val fg = look.fg
    Column(
        modifier.padding(horizontal = 12.dp).fillMaxWidth().height(CARD_H)
            .pressable(scaleTo = 0.985f, feedback = { it.select() }, onClick = onTap)
            .clip(RoundedCornerShape(22.dp)).background(look.bg)
            .padding(horizontal = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(PEEK - TUCK), verticalAlignment = Alignment.CenterVertically) {
            AppLogo(a.source, a.name, 24.dp, onCard = true)
            Spacer(Modifier.width(10.dp))
            Text(a.name, style = MaterialTheme.typography.titleSmall, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f))
            Text(if (hidden) "•••" else money(a.balance, cur), style = MaterialTheme.typography.titleSmall, color = fg)
        }
        // Details: only seen when this card is pulled out.
        Spacer(Modifier.height(10.dp))
        Text(
            a.kind.label + (Sources.byKey(a.source)?.let { " · " + it.name } ?: "") +
                (if (a.kind == AccountKind.CREDIT && a.creditLimit > 0) " · limit ${money(a.creditLimit, cur, false)}" else ""),
            style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.75f),
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.graphicsAlpha(if (isOpen) 1f else 0f)) {
            CardPill("Edit balance", fg, onEdit)
            if (onOpenApp != null) CardPill("Open app", fg, onOpenApp)
        }
    }
}

@Composable
private fun CardPill(label: String, fg: Color, onClick: () -> Unit) {
    Text(
        label, style = MaterialTheme.typography.labelMedium, color = fg,
        modifier = Modifier.pressable(scaleTo = 0.92f, onClick = onClick).clip(CircleShape)
            .background(fg.copy(alpha = 0.16f)).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun Pocket(label: String, amount: Double, cur: String, sub: String?, hidden: Boolean, onHide: () -> Unit, modifier: Modifier) {
    val stitch = Color.White.copy(alpha = 0.38f)
    Box(
        modifier.fillMaxWidth().height(POCKET_H).clip(RoundedCornerShape(30.dp)).background(Palette.Gradient)
            .padding(7.dp)
            .drawBehind {
                drawRoundRect(
                    stitch, cornerRadius = CornerRadius(24.dp.toPx()),
                    style = Stroke(1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 6.dp.toPx()))),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
            AnimatedContent(
                hidden,
                transitionSpec = {
                    (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) { it / 2 } + fadeIn(tween(160))) togetherWith
                        (slideOutVertically(tween(140)) { -it / 2 } + fadeOut(tween(120)))
                },
                label = "pocketAmount",
            ) { h ->
                if (h) Text("₱ • • • • •", style = MaterialTheme.typography.displayLarge, color = Color.White)
                else MoneyText(amount, cur, MaterialTheme.typography.displayLarge, Color.White, decimals = false)
            }
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.pressable(scaleTo = 0.92f, feedback = { it.flip() }, onClick = onHide).clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (hidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, null, tint = Color.White, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (hidden) "Show balance" else "Hide balance", style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
        }
    }
}

private fun Modifier.graphicsAlpha(a: Float) = this.graphicsLayer { alpha = a }
