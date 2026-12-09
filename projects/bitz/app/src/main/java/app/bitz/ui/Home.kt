package app.bitz.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.R
import app.bitz.Route
import app.bitz.data.*
import kotlin.math.max
import androidx.compose.foundation.layout.aspectRatio
import java.time.LocalTime
import kotlinx.coroutines.launch

/** Standard scrolling page with Bitz margins (room at the bottom for the tab bar). */
@Composable
fun Page(state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), content: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(), state = state,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
        content = content,
    )
}

@Composable
fun HomeScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val due = data.upcoming(withinDays = 14)
    val feel = rememberFeel()
    var hidden by rememberSaveable { mutableStateOf(false) }
    val jar = data.jar
    val fill = if (jar.full > 0) (jar.balance / jar.full).toFloat() else 0f
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    Page(list) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.bitz_coin), null, Modifier.size(40.dp))
                Spacer(Modifier.weight(1f))
                RoundIcon(Icons.Outlined.AutoAwesome, "Ask Bitzy") { ui.go(Route.Bitzy) }
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Outlined.Settings, "Settings") { ui.go(Route.Settings) }
            }
        }
        item { UpdateBanner() }
        item {
            val h = LocalTime.now().hour
            val name = data.profile?.name?.takeIf { it.isNotBlank() }
            Text(
                (when { h < 12 -> "Good morning"; h < 18 -> "Good afternoon"; else -> "Good evening" }) + (name?.let { ", $it" } ?: ""),
                style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 18.dp).rise(0),
            )
        }
        // The jar on the left, as tall as what's beside it: the jar card (balance, how full, safe to spend) and the streak.
        item { JarHero(data, hidden, { hidden = !hidden }, Modifier.padding(top = 16.dp).rise(1)) }
        item {
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.rise(2)) {
                PrimaryButton("Add funds", Modifier.weight(1f)) { feel.tap(); ui.sheet(Sheet.AddTxn(TxnType.IN)) }
                SoftButton("Take out", Icons.Outlined.Remove, Modifier.weight(1f)) { ui.sheet(Sheet.AddTxn(TxnType.OUT)) }
            }
        }
        item { CheckOffCard(data, Modifier.padding(top = 24.dp).rise(2)) }
        item { GetStarted(data, Modifier.padding(top = 20.dp).rise(2)) }

        // Anything due within a week is already in "Did you do these?" above; nothing later means no section at all.
        val later = due.filter { it.epochDay > today() + 7 }
        if (later.isNotEmpty()) {
            item { SectionHeader("Coming up", if (later.size > 3) "See all" else null) { ui.go(Route.Debts) } }
            item {
                ListCard(modifier = Modifier.rise(4)) {
                    later.take(3).forEachIndexed { i, d ->
                        if (i > 0) Hairline(56.dp)
                        DueRow(d, cur) { ui.sheet(Sheet.Pay(d)) }
                    }
                }
            }
        }

        val recent = data.txns.sortedByDescending { it.epochDay }.take(3)
        item { SectionHeader("Recent", if (data.txns.isNotEmpty()) "See all" else null) { ui.go(Route.Activity) } }
        if (recent.isEmpty()) item {
            Text("Nothing logged yet. Add funds or take some out and it shows up here.", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
        } else item {
            ListCard(modifier = Modifier.rise(4)) {
                recent.forEachIndexed { i, t ->
                    if (i > 0) Hairline(56.dp)
                    ListRow(
                        t.note.ifBlank { t.category }, t.epochDay.ago().replaceFirstChar { it.uppercase() },
                        (if (t.type == TxnType.IN) "+" else "−") + money(t.amount, cur),
                        trailingColor = if (t.type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface,
                        leading = { TxnIcon(t.type) },
                    ) { ui.sheet(Sheet.AddTxn(edit = t)) }
                }
            }
        }
    }
}

@Composable
private fun JarHero(data: AppData, hidden: Boolean, onHide: () -> Unit, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val jar = data.jar
    val fill = if (jar.full > 0) (jar.balance / jar.full).toFloat() else 0f
    // The cards on the right are measured first; the jar tile then gets exactly their height.
    androidx.compose.ui.layout.Layout(
        contents = listOf(
            {
                // Just the jar, as tall as the cards beside it. No card behind it.
                Box {
                    CoinJar(
                        "main", fill, jar.lid, rememberCoinFaces(data.settings),
                        Modifier.fillMaxSize(), coinsAcross = 6f,
                        description = "${jar.name}: ${(fill * 100).toInt()}% full",
                    )
                    Box(Modifier.align(Alignment.BottomEnd)) { RoundIcon(Icons.Outlined.Palette, "Customize coins", size = 34.dp) { ui.go(Route.Coins) } }
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    JarCard(data, fill, hidden, onHide)
                    StreakCalendar(data)
                }
            },
        ),
        modifier = modifier.fillMaxWidth(),
    ) { (left, right), c ->
        val gap = 12.dp.roundToPx()
        val lw = ((c.maxWidth - gap) * 0.4f).toInt()
        val rw = c.maxWidth - gap - lw
        val rp = right.map { it.measure(androidx.compose.ui.unit.Constraints(minWidth = rw, maxWidth = rw)) }
        val h = maxOf(rp.maxOfOrNull { it.height } ?: 0, 200.dp.roundToPx())
        val lp = left.map { it.measure(androidx.compose.ui.unit.Constraints.fixed(lw, h)) }
        layout(c.maxWidth, h) {
            lp.forEach { it.place(0, 0) }
            rp.forEach { it.place(lw + gap, 0) }
        }
    }
}

/** The jar's card: name, balance, how full (its limit), and safe to spend on a layer of its own. */
@Composable
private fun JarCard(data: AppData, fill: Float, hidden: Boolean, onHide: () -> Unit) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val jar = data.jar
    val s = remember(data) { data.safeToSpend() }
    BCard(brush = Palette.Gradient, radius = 24.dp, padding = 12.dp) {
        CompositionLocalProvider(LocalContentColor provides Color.White, LocalOnHero provides true) {
            Row(Modifier.pressable(scaleTo = 0.95f) { ui.sheet(Sheet.EditJar) }, verticalAlignment = Alignment.CenterVertically) {
                Text(jar.name, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Outlined.Edit, "Edit jar", Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.85f))
            }
            val big = if (jar.balance >= 100_000) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium
            Box(Modifier.pressable(scaleTo = 0.97f, feedback = { it.flip() }, onClick = onHide)) {
                if (hidden) Text("••••••", style = big, color = Color.White)
                else MoneyText(jar.balance, cur, big, Color.White, decimals = false)
            }
            // The limit: how much makes the jar full. One tap to change it.
            Column(Modifier.padding(top = 4.dp).pressable(scaleTo = 0.97f) { ui.sheet(Sheet.EditJar) }) {
                Bar(fill, color = Color.White, height = 4.dp)
                Text("${(fill * 100).toInt().coerceAtLeast(0)}% of ${money(jar.full, cur, false)}", style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 3.dp))
            }
            Spacer(Modifier.height(8.dp))
            // Safe to spend, layered on the card.
            Column(
                Modifier.fillMaxWidth().pressable(scaleTo = 0.97f) { ui.sheet(Sheet.SafeToSpend) }
                    .clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                when {
                    jar.balance <= 0 && data.txns.isEmpty() ->
                        Text("Empty. Tap Add funds to drop in your first coins.", style = MaterialTheme.typography.bodySmall, color = Color.White)
                    s.short > 0 -> {
                        Text("${money(s.short, cur, false)} short", style = MaterialTheme.typography.titleSmall, color = Color.White)
                        Text("for what's due by ${s.until.pretty()}", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
                    }
                    else -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Safe to spend ", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                            Text(money(s.safe, cur, false), style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
                            Icon(Icons.Outlined.ChevronRight, "See why", Modifier.size(16.dp), tint = Color.White)
                        }
                        Text("${money(s.perDay, cur, false)}/day · to ${s.until.pretty()}", style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (s.stale && data.txns.isNotEmpty()) Text(
                    if (s.gap == null) "May be high: no spending yet" else "May be high: ${s.gap} days not updated",
                    style = MaterialTheme.typography.bodySmall, color = Color.White, maxLines = 2)
            }
        }
    }
}

/** Save / pay / spend-per-day for this week, from the weekly plan. */
@Composable
fun WeekCard(plan: WeeklyPlan, cur: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    BCard(modifier, onClick = onClick, padding = 18.dp) {
        if (plan.health == Health.NO_INCOME) {
            Text("Tell Bitz what you earn", style = MaterialTheme.typography.titleSmall)
            Text("Then it works out what to save and pay each week.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            return@BCard
        }
        Row {
            WeekStat("Save", plan.toSave, cur, Modifier.weight(1f))
            WeekStat("Pay", plan.toPay, cur, Modifier.weight(1f))
            WeekStat("Spend / day", plan.perDay, cur, Modifier.weight(1f), accent = true)
        }
        Spacer(Modifier.height(12.dp))
        val inc = max(plan.income, 1.0)
        Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(extra.panel)) {
            val save = (plan.toSave / inc).toFloat().coerceIn(0f, 1f)
            val pay = (plan.toPay / inc).toFloat().coerceIn(0f, 1f - save)
            if (save > 0f) Box(Modifier.weight(save).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            if (pay > 0f) Box(Modifier.weight(pay).fillMaxHeight().background(Palette.Red))
            val rest = 1f - save - pay
            if (rest > 0f) Spacer(Modifier.weight(rest))
        }
        Text("${plan.health.title} · of about ${money(plan.income, cur, false)} coming in",
            style = MaterialTheme.typography.bodySmall, color = if (plan.health == Health.OVER) extra.negative else extra.muted,
            modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun WeekStat(label: String, value: Double, cur: String, modifier: Modifier, accent: Boolean = false) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = extra.muted)
        MoneyText(value, cur, MaterialTheme.typography.titleLarge, if (accent) MaterialTheme.colorScheme.primary else Color.Unspecified, decimals = false)
    }
}

/** White pill on the gradient hero; [solid] = white fill, otherwise a translucent white. */
@Composable
fun HeroPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, solid: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.pressable(scaleTo = 0.94f, onClick = onClick).clip(CircleShape)
            .background(if (solid) Color.White else Color.White.copy(alpha = 0.2f))
            .padding(start = if (icon != null) 12.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (solid) Palette.Orange else Color.White
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge, color = c)
    }
}

@Composable
fun TxnIcon(type: TxnType) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(extra.panel), contentAlignment = Alignment.Center) {
        Icon(if (type == TxnType.IN) Icons.Outlined.SouthWest else Icons.Outlined.ArrowOutward, null,
            tint = if (type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SoftButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(54.dp).pressable(scaleTo = 0.95f, onClick = onClick).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun DueRow(d: DueItem, cur: String, onPay: () -> Unit) {
    val late = d.epochDay < today()
    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onPay).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Monogram(d.title)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (d.label.isNotBlank()) { Spacer(Modifier.width(6.dp)); LabelChip(d.label) }
            }
            Text(d.subtitle, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(money(d.amount, cur), style = MaterialTheme.typography.titleSmall)
            Text(if (late) "Late" else d.epochDay.relative().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall,
                color = if (late) extra.negative else extra.muted)
        }
    }
}

@Composable
fun BudgetLine(st: BudgetStatus, cur: String, onClick: (() -> Unit)? = null) {
    val p = st.used.toFloat()
    val color = when { p >= 1f -> extra.negative; p >= 0.8f -> extra.warn; else -> MaterialTheme.colorScheme.primary }
    val per = when (st.budget.period) { BudgetPeriod.DAY -> "today"; BudgetPeriod.WEEK -> "this week"; BudgetPeriod.MONTH -> "this month" }
    Column(if (onClick != null) Modifier.pressable(scaleTo = 0.98f, onClick = onClick) else Modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(st.budget.category, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${money(st.spent, cur, false)} / ${money(st.limit, cur, false)}", style = MaterialTheme.typography.bodySmall,
                color = if (p >= 0.8f) color else extra.muted)
        }
        Spacer(Modifier.height(6.dp))
        Bar(p, color)
        Text(
            when {
                p >= 1f -> "Over by ${money(-st.left, cur, false)} $per"
                st.daysLeft > 1 -> "${money(st.left, cur, false)} left $per · ${money(st.perDayLeft, cur, false)}/day" +
                    (if (st.carried > 0.5) " · ${money(st.carried, cur, false)} rolled over" else "")
                else -> "${money(st.left, cur, false)} left $per" + (if (st.carried > 0.5) " · ${money(st.carried, cur, false)} rolled over" else "")
            },
            style = MaterialTheme.typography.bodySmall, color = if (p >= 1f) extra.negative else extra.muted, modifier = Modifier.padding(top = 4.dp),
        )
    }
}
