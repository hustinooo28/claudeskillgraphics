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
    val scope = rememberCoroutineScope()
    val todo = remember(data) { data.checkOffs() }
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
            StreakPill(data, Modifier.padding(top = 8.dp).rise(0))
        }
        // The jar: what you actually have.
        item {
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).rise(1), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(jar.name, style = MaterialTheme.typography.titleSmall, color = extra.muted,
                    modifier = Modifier.pressable(scaleTo = 0.95f) { ui.sheet(Sheet.EditJar) }.padding(4.dp))
                Box(Modifier.pressable(scaleTo = 0.97f, feedback = { it.flip() }) { hidden = !hidden }) {
                    if (hidden) Text("••••••", style = MaterialTheme.typography.displayLarge)
                    else MoneyText(jar.balance, cur, MaterialTheme.typography.displayLarge, decimals = false)
                }
                Text(
                    when {
                        jar.balance <= 0 -> "Empty · tap Add funds to drop in your first coins"
                        fill >= 1f -> "Full! ${money(jar.balance - jar.full, cur, false)} over"
                        else -> "${(fill * 100).toInt()}% full · full at ${money(jar.full, cur, false)}"
                    },
                    style = MaterialTheme.typography.bodySmall, color = extra.muted,
                )
                // Visible without scrolling: how many things are waiting below, one tap to get there.
                if (todo.isNotEmpty()) {
                    val late = todo.count { it.late }
                    Row(
                        Modifier.padding(top = 10.dp).pressable(scaleTo = 0.94f) { scope.launch { list.animateScrollToItem(4) } }
                            .clip(CircleShape).background(if (late > 0) extra.negative.copy(alpha = 0.12f) else extra.tint)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            (if (late > 0) "$late late · " else "") + "${todo.size} to pay or save",
                            style = MaterialTheme.typography.labelLarge, color = if (late > 0) extra.negative else MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Outlined.ArrowDownward, "Show them", modifier = Modifier.size(16.dp),
                            tint = if (late > 0) extra.negative else MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(6.dp))
                CoinJar(
                    "main", fill, jar.lid, rememberCoinFaces(data.settings),
                    Modifier.fillMaxWidth(0.84f).aspectRatio(0.8f),
                    description = "${jar.name}: ${(fill * 100).toInt()}% full",
                )
                Text("Tilt your phone. Tap the jar to rattle it.", style = MaterialTheme.typography.bodySmall, color = extra.muted,
                    modifier = Modifier.padding(top = 2.dp))
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.rise(2)) {
                PrimaryButton("Add funds", Modifier.weight(1f)) { feel.tap(); ui.sheet(Sheet.AddTxn(TxnType.IN)) }
                SoftButton("Take out", Icons.Outlined.Remove, Modifier.weight(1f)) { ui.sheet(Sheet.AddTxn(TxnType.OUT)) }
            }
        }
        item { CheckOffCard(data, Modifier.padding(top = 24.dp).rise(2)) }
        item { GetStarted(data, Modifier.padding(top = 20.dp).rise(2)) }
        item { SummaryCard(data, Modifier.padding(top = 20.dp).rise(2)) }
        // One tip at a time on Home; the full check-up and the weekly plan live on the Plan tab.
        item { CheckUp(data, Modifier.padding(top = 22.dp).rise(3), limit = 1) { ui.go(Route.Plan) } }

        // Anything due within a week is already in "Did you do these?" above.
        val later = due.filter { it.epochDay > today() + 7 }
        if (due.isEmpty() || later.isNotEmpty()) item { SectionHeader(if (due.isEmpty()) "Coming up" else "Later", if (later.size > 3) "See all" else null) { ui.go(Route.Debts) } }
        if (due.isEmpty()) item {
            EmptyNote("Nothing due in the next 2 weeks", "Add a loan or bill and Bitz will plan your weekly set-asides and remind you before it's due.",
                "Add a loan") { ui.sheet(Sheet.EditDebt()) }
        } else if (later.isNotEmpty()) item {
            ListCard(modifier = Modifier.rise(4)) {
                later.take(3).forEachIndexed { i, d ->
                    if (i > 0) Hairline(56.dp)
                    DueRow(d, cur) { ui.sheet(Sheet.Pay(d)) }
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
