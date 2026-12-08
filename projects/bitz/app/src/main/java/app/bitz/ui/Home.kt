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
import app.bitz.link.Sources
import java.time.LocalTime

/** Standard scrolling page with Bitz margins (room at the bottom for the tab bar). */
@Composable
fun Page(content: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
        content = content,
    )
}

@Composable
fun HomeScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val due = data.upcoming(withinDays = 14)
    var hidden by rememberSaveable { mutableStateOf(false) }
    Page {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.bitz_coin), null, Modifier.size(44.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    val h = LocalTime.now().hour
                    Text(when { h < 12 -> "Good morning"; h < 18 -> "Good afternoon"; else -> "Good evening" },
                        style = MaterialTheme.typography.titleMedium)
                    Text("Bit by bit, you've got this.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
                Box {
                    RoundIcon(Icons.Outlined.NotificationsNone, "Inbox") { ui.go(Route.Inbox) }
                    if (data.inbox.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(10.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary))
                }
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Outlined.Settings, "Settings") { ui.go(Route.Settings) }
            }
        }

        item {
            Spacer(Modifier.height(18.dp))
            val safe = data.safeToSpend()
            HeroCard(Modifier.rise(0)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Safe to spend", style = MaterialTheme.typography.titleSmall, color = Color.White.copy(alpha = 0.9f), modifier = Modifier.weight(1f))
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).pressable(scaleTo = 0.85f) { hidden = !hidden },
                        contentAlignment = Alignment.Center) {
                        Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Hide amounts", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
                if (hidden) Text("₱ • • • • •", style = MaterialTheme.typography.displayMedium, color = Color.White, modifier = Modifier.padding(top = 6.dp))
                else MoneyText(safe, cur, MaterialTheme.typography.displayMedium, Color.White, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("until ${monthEnd().pretty()}", style = MaterialTheme.typography.labelSmall, color = Palette.Orange,
                        modifier = Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 9.dp, vertical = 4.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (safe < 0) "Dues are higher than your cash" else "after dues & goals",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                }
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth()) {
                    ActionTile("Spend", Icons.Outlined.ArrowOutward, Modifier.weight(1f), light = true) { ui.sheet(Sheet.AddTxn(TxnType.OUT)) }
                    ActionTile("Receive", Icons.Outlined.SouthWest, Modifier.weight(1f), light = true) { ui.sheet(Sheet.AddTxn(TxnType.IN)) }
                    ActionTile("Pay", Icons.Outlined.EventAvailable, Modifier.weight(1f), light = true) { ui.go(Route.Debts) }
                    ActionTile("Move", Icons.Outlined.SwapHoriz, Modifier.weight(1f), light = true) { ui.sheet(Sheet.Transfer) }
                }
            }
        }

        item {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.rise(1)) {
                StatTile("On hand", data.cashOnHand(), cur, hidden, Modifier.weight(1f)) { ui.go(Route.Wallets) }
                StatTile("You owe", data.totalDebt(), cur, hidden, Modifier.weight(1f)) { ui.go(Route.Debts) }
                StatTile("Saved", data.goals.sumOf { it.saved }, cur, hidden, Modifier.weight(1f)) { ui.go(Route.Goals) }
            }
        }

        if (data.inbox.isNotEmpty()) item {
            Spacer(Modifier.height(12.dp))
            BCard(onClick = { ui.go(Route.Inbox) }, color = extra.tint, modifier = Modifier.rise(2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Outlined.NotificationsActive)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${data.inbox.size} new from your linked apps", style = MaterialTheme.typography.titleSmall)
                        Text(data.inbox.map { Sources.name(it.source) }.distinct().joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    }
                    Text("Review", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item { SectionHeader("Coming up", "Pay plans") { ui.go(Route.Debts) } }
        if (due.isEmpty()) item {
            EmptyNote("Nothing due in the next 2 weeks", "Add your loans, SPayLater bills and monthly bills so Bitz can remind you before they're due.",
                "Add a pay plan") { ui.sheet(Sheet.EditDebt()) }
        } else item {
            ListCard(modifier = Modifier.rise(3)) {
                due.take(6).forEachIndexed { i, d ->
                    if (i > 0) Hairline(56.dp)
                    DueRow(d, cur) { ui.sheet(Sheet.Pay(d)) }
                }
                if (due.size > 6) Text("+${due.size - 6} more", style = MaterialTheme.typography.bodySmall, color = extra.muted,
                    modifier = Modifier.padding(start = 4.dp, top = 6.dp))
            }
        }

        item {
            SectionHeader("This month", "Budgets") { ui.go(Route.Budgets) }
            val spent = data.spentThisMonth(); val earned = data.earnedThisMonth()
            BCard(modifier = Modifier.rise(4)) {
                Row {
                    Column(Modifier.weight(1f)) {
                        Eyebrow("Spent"); MoneyText(spent, cur, MaterialTheme.typography.headlineSmall, decimals = false)
                    }
                    Column(Modifier.weight(1f)) {
                        Eyebrow("Came in"); MoneyText(earned, cur, MaterialTheme.typography.headlineSmall, extra.positive, decimals = false)
                    }
                }
                val top = data.budgets.map { it to data.spentThisMonth(it.category) }
                    .sortedByDescending { it.second / it.first.monthlyLimit }.take(3)
                if (top.isEmpty()) {
                    Text("Set a budget per category to see how you're tracking.", style = MaterialTheme.typography.bodySmall,
                        color = extra.muted, modifier = Modifier.padding(top = 12.dp))
                }
                top.forEach { (b, s) ->
                    Spacer(Modifier.height(14.dp))
                    BudgetLine(b, s, cur)
                }
            }
        }

        item {
            SectionHeader("Goals", if (data.goals.isEmpty()) "Start" else "See all") { ui.go(Route.Goals) }
            val streak = data.savingStreakWeeks()
            BCard(onClick = { ui.go(Route.Goals) }, modifier = Modifier.rise(5)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Outlined.LocalFireDepartment)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (streak > 0) "$streak-week saving streak" else "Start a saving streak", style = MaterialTheme.typography.titleSmall)
                        Text(dailyMotivation(), style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    }
                }
                data.goals.sortedByDescending { it.progress() }.filter { it.progress() < 1f }.take(2).forEach { g ->
                    Spacer(Modifier.height(16.dp))
                    Row {
                        Text(g.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text("${money(g.target - g.saved, cur, false)} to go", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    }
                    Spacer(Modifier.height(8.dp))
                    Bar(g.progress())
                }
            }
        }

        item { SectionHeader("Transactions", "View all") { ui.go(Route.Activity) } }
        val recent = data.txns.sortedByDescending { it.epochDay }.take(5)
        if (recent.isEmpty()) item {
            Text("Nothing logged yet. Tap + to add your first expense.", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
        } else item {
            ListCard(modifier = Modifier.rise(5)) {
                recent.forEachIndexed { i, t ->
                    if (i > 0) Hairline(56.dp)
                    val acc = data.accounts.find { it.id == t.accountId }
                    ListRow(
                        t.note.ifBlank { t.category }, "${t.category} · ${t.epochDay.relative()}",
                        (if (t.type == TxnType.IN) "+" else "−") + money(t.amount, cur),
                        trailingColor = if (t.type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface,
                        leading = { TxnIcon(t.type) },
                    ) { ui.sheet(Sheet.AddTxn(edit = t)) }
                }
            }
        }

        val pending = data.orders.filter { it.status != OrderStatus.DELIVERED }
        if (pending.isNotEmpty()) item {
            SectionHeader("Orders on the way", "All orders") { ui.go(Route.Orders) }
            ListCard {
                pending.take(4).forEachIndexed { i, o ->
                    if (i > 0) Hairline(56.dp)
                    ListRow(o.item, "${Sources.name(o.source)} · ${o.status.label}${o.etaEpochDay?.let { " · ETA ${it.relative()}" } ?: ""}",
                        money(o.amount, cur), o.pay.label, leading = { SourceBadge(o.source) }) { ui.sheet(Sheet.EditOrder(o)) }
                }
            }
        }
    }
}

@Composable
fun TxnIcon(type: TxnType) {
    val c = if (type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.primary
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(c.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(if (type == TxnType.IN) Icons.Outlined.SouthWest else Icons.Outlined.ArrowOutward, null, tint = c, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun StatTile(label: String, value: Double, cur: String, hidden: Boolean, modifier: Modifier, onClick: () -> Unit) {
    BCard(modifier.height(92.dp), onClick = onClick, radius = 24.dp, padding = 16.dp) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = extra.muted)
        Spacer(Modifier.weight(1f))
        if (hidden) Text("•••", style = MaterialTheme.typography.titleLarge)
        else MoneyText(value, cur, MaterialTheme.typography.titleLarge, decimals = false)
    }
}

@Composable
fun DueRow(d: DueItem, cur: String, actionLabel: String? = null, onPay: () -> Unit) {
    val late = d.epochDay < today()
    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onPay).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        SourceBadge(d.source, fallback = d.title)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (late) "Late · " else "") + d.epochDay.relative().replaceFirstChar { it.uppercase() } + " · " + d.subtitle,
                style = MaterialTheme.typography.bodySmall, color = if (late) extra.negative else extra.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(money(d.amount, cur), style = MaterialTheme.typography.titleSmall)
            Text(actionLabel ?: if (d.kind == DueKind.ORDER) "Received ›" else "Pay ›", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun BudgetLine(b: Budget, spent: Double, cur: String, onClick: (() -> Unit)? = null) {
    val p = (spent / b.monthlyLimit).toFloat()
    Column(if (onClick != null) Modifier.pressable(scaleTo = 0.98f, onClick = onClick) else Modifier) {
        Row {
            Text(b.category, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${money(spent, cur, false)} / ${money(b.monthlyLimit, cur, false)}", style = MaterialTheme.typography.bodySmall,
                color = if (p > 1f) extra.negative else extra.muted)
        }
        Spacer(Modifier.height(6.dp))
        Bar(p, if (p > 1f) extra.negative else MaterialTheme.colorScheme.primary)
    }
}
