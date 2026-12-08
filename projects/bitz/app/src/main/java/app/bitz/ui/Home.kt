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
        // Top bar: logo left, two quiet round buttons right.
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.bitz_coin), null, Modifier.size(40.dp))
                Spacer(Modifier.weight(1f))
                Box {
                    RoundIcon(Icons.Outlined.NotificationsNone, "Inbox") { ui.go(Route.Inbox) }
                    if (data.inbox.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(10.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary))
                }
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Outlined.Settings, "Settings") { ui.go(Route.Settings) }
            }
        }

        item { UpdateBanner() }

        // One big greeting.
        item {
            val h = LocalTime.now().hour
            Text(
                when { h < 12 -> "Good morning"; h < 18 -> "Good afternoon"; else -> "Good evening" },
                style = MaterialTheme.typography.displayMedium, modifier = Modifier.padding(top = 22.dp, bottom = 20.dp).rise(0),
            )
        }

        // The wallet: cards for where the money is, the pocket says how much is safe to spend.
        item {
            val safe = data.safeToSpend()
            val cards = data.accounts.filter { it.kind != AccountKind.CREDIT }.sortedByDescending { it.balance }.take(3)
            WalletStack(
                cards, cur, "Safe to spend", safe,
                if (safe < 0) "Dues are higher than your cash" else "until ${monthEnd().pretty()}, after dues and goals",
                hidden, onHide = { hidden = !hidden }, onEdit = { ui.sheet(Sheet.EditAccount(it)) },
                modifier = Modifier.rise(1), onSeeAll = { ui.go(Route.Wallets) },
            )
        }

        item {
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.rise(2)) {
                SoftButton("Add expense", Icons.Outlined.Add, Modifier.weight(1f)) { ui.sheet(Sheet.AddTxn(TxnType.OUT)) }
                SoftButton("Pay a due", Icons.Outlined.EventAvailable, Modifier.weight(1f)) { due.firstOrNull()?.let { ui.sheet(Sheet.Pay(it)) } ?: ui.go(Route.Debts) }
            }
        }

        item {
            SectionHeader("Spend & save", "See more") { ui.go(Route.Activity) }
            val budget = data.budgets.sumOf { it.monthlyLimit }
            val spent = data.spentThisMonth()
            val saved = data.goals.sumOf { it.saved }; val target = data.goals.sumOf { it.target }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.rise(3)) {
                SpendSaveCard("Spent in ${java.time.LocalDate.now().month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)}",
                    spent, if (budget > 0) "of ${money(budget, cur, false)} budget" else "this month", if (budget > 0) (spent / budget).toFloat() else 0f,
                    cur, hidden, Modifier.weight(1f)) { ui.go(Route.Budgets) }
                SpendSaveCard("Saved", saved, if (target > 0) "of ${money(target, cur, false)}" else "start a goal",
                    if (target > 0) (saved / target).toFloat() else 0f, cur, hidden, Modifier.weight(1f)) { ui.go(Route.Goals) }
            }
        }

        item { SectionHeader("Coming up", if (due.size > 3) "See all" else null) { ui.go(Route.Debts) } }
        if (due.isEmpty()) item {
            EmptyNote("Nothing due in the next 2 weeks", "Add a loan, SPayLater or bill and Bitz will remind you before it's due.",
                "Add a pay plan") { ui.sheet(Sheet.EditDebt()) }
        } else item {
            ListCard(modifier = Modifier.rise(3)) {
                due.take(3).forEachIndexed { i, d ->
                    if (i > 0) Hairline(56.dp)
                    DueRow(d, cur) { ui.sheet(Sheet.Pay(d)) }
                }
            }
        }

        val recent = data.txns.sortedByDescending { it.epochDay }.take(3)
        item { SectionHeader("Recent", if (data.txns.isNotEmpty()) "See all" else null) { ui.go(Route.Activity) } }
        if (recent.isEmpty()) item {
            Text("Nothing logged yet. Tap + to add your first expense.", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
        } else item {
            ListCard(modifier = Modifier.rise(4)) {
                recent.forEachIndexed { i, t ->
                    if (i > 0) Hairline(56.dp)
                    ListRow(
                        t.note.ifBlank { t.category }, t.epochDay.relative().replaceFirstChar { it.uppercase() },
                        (if (t.type == TxnType.IN) "+" else "−") + money(t.amount, cur),
                        trailingColor = if (t.type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface,
                        leading = { TxnIcon(t.type) },
                    ) { ui.sheet(Sheet.AddTxn(edit = t)) }
                }
            }
        }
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
private fun SpendSaveCard(title: String, value: Double, sub: String, progress: Float, cur: String, hidden: Boolean, modifier: Modifier, onClick: () -> Unit) {
    BCard(modifier, onClick = onClick, radius = 24.dp, padding = 16.dp) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(18.dp))
        if (hidden) Text("•••", style = MaterialTheme.typography.headlineSmall)
        else MoneyText(value, cur, MaterialTheme.typography.headlineSmall, decimals = false)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1)
        Spacer(Modifier.height(12.dp))
        Bar(progress, height = 6.dp, color = if (progress > 1f) extra.negative else MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Stat(label: String, value: Double, cur: String, hidden: Boolean, modifier: Modifier, accent: Boolean = false, onClick: () -> Unit) {
    Column(modifier.pressable(scaleTo = 0.96f, onClick = onClick).padding(horizontal = 16.dp, vertical = 18.dp)) {
        if (hidden) Text("•••", style = MaterialTheme.typography.titleLarge)
        else MoneyText(value, cur, MaterialTheme.typography.titleLarge, if (accent) MaterialTheme.colorScheme.primary else Color.Unspecified, decimals = false)
        Text(label, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun DueRow(d: DueItem, cur: String, onPay: () -> Unit) {
    val late = d.epochDay < today()
    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onPay).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        SourceBadge(d.source, fallback = d.title)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
