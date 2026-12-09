package app.bitz.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.bitz.MainActivity
import app.bitz.R
import app.bitz.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Orange = Color(0xFFE85002)
private val Ink = Color(0xFF111111)
private val Muted = Color(0xFF646464)

/** Key for the deep link a widget tap opens ("add", "goals", "pay"). */
val OpenKey = ActionParameters.Key<String>("bitz_open")

private fun open(what: String) = actionStartActivity<MainActivity>(actionParametersOf(OpenKey to what))

private fun c(color: Color) = ColorProvider(color)

/** Refreshes both widgets shortly after data changes (debounced). */
object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        job?.cancel()
        job = scope.launch {
            delay(400)
            runCatching { BalanceWidget().updateAll(app); GoalWidget().updateAll(app); QuickWidget().updateAll(app) }
        }
    }
}

// ---------------------------------------------------------------- Safe to spend

class BalanceWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(120.dp, 120.dp), DpSize(260.dp, 120.dp), DpSize(260.dp, 200.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Repo.init(context)
        provideContent {
            val d by Repo.data.collectAsState()
            BalanceContent(d)
        }
    }
}

@Composable
private fun BalanceContent(d: AppData) {
    val size = LocalSize.current
    val cur = d.settings.currency
    val pct = if (d.jar.full > 0) (d.jar.balance / d.jar.full * 100).toInt().coerceAtLeast(0) else 0
    val sts = d.safeToSpend()
    val white = c(Color.White)
    val soft = c(Color.White.copy(alpha = 0.8f))
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_bg_orange)).padding(16.dp).clickable(open("home")),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(ImageProvider(R.drawable.bitz_coin), "Bitz", GlanceModifier.size(22.dp))
            Spacer(GlanceModifier.width(6.dp))
            Text(d.jar.name, style = TextStyle(color = soft, fontSize = 12.sp, fontWeight = FontWeight.Medium), modifier = GlanceModifier.defaultWeight())
        }
        Spacer(GlanceModifier.height(6.dp))
        Text(
            money(d.jar.balance, cur, decimals = false),
            style = TextStyle(color = white, fontSize = if (size.width < 200.dp) 24.sp else 30.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Text(
            if (sts.short > 0) "${money(sts.short, cur, false)} short for what's due"
            else "Safe to spend ${money(sts.safe, cur, false)} · ${money(sts.perDay, cur, false)}/day",
            style = TextStyle(color = soft, fontSize = 11.sp),
        )
        Spacer(GlanceModifier.defaultWeight())
        if (size.height >= 200.dp) {
            d.upcoming(14).take(2).forEach { due ->
                Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(due.title, style = TextStyle(color = white, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1, modifier = GlanceModifier.defaultWeight())
                    Text("${money(due.amount, cur, false)} · ${due.epochDay.relative()}", style = TextStyle(color = soft, fontSize = 12.sp))
                }
            }
            Spacer(GlanceModifier.height(8.dp))
        }
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (size.width >= 200.dp) {
                val next = d.upcoming(30).firstOrNull()
                Text(
                    next?.let { "Next: ${it.title} ${it.epochDay.relative()}" } ?: "Nothing due soon",
                    style = TextStyle(color = soft, fontSize = 11.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                )
            } else Spacer(GlanceModifier.defaultWeight())
            if (size.width >= 200.dp) {
                Chip("− Spend", open("out"), soft = true)
                Spacer(GlanceModifier.width(6.dp))
            }
            Chip("+ Add", open("add"))
        }
    }
}

/** A pill button on the orange widget: white with orange text, or (soft) see-through with white text. */
@Composable
private fun Chip(label: String, action: androidx.glance.action.Action, soft: Boolean = false) {
    Box(
        GlanceModifier.background(ImageProvider(if (soft) R.drawable.widget_chip_soft else R.drawable.widget_chip_white))
            .padding(horizontal = 12.dp, vertical = 7.dp).clickable(action),
    ) { Text(label, style = TextStyle(color = c(if (soft) Color.White else Orange), fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1) }
}

class BalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BalanceWidget()
}

// ---------------------------------------------------------------- Goal

class GoalWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(120.dp, 120.dp), DpSize(260.dp, 120.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Repo.init(context)
        provideContent {
            val d by Repo.data.collectAsState()
            GoalContent(d)
        }
    }
}

@Composable
private fun GoalContent(d: AppData) {
    val cur = d.settings.currency
    val g = d.goals.filter { it.progress() < 1f }.maxByOrNull { it.progress() } ?: d.goals.firstOrNull()
    val streak = d.savingStreakWeeks()
    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_bg_white)).padding(16.dp).clickable(open("goals")),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(g?.name ?: "Savings goal", style = TextStyle(color = c(Ink), fontSize = 13.sp, fontWeight = FontWeight.Bold),
                maxLines = 1, modifier = GlanceModifier.defaultWeight())
            if (streak > 0 && LocalSize.current.width >= 200.dp)
                Text("$streak-wk streak", style = TextStyle(color = c(Orange), fontSize = 11.sp, fontWeight = FontWeight.Bold))
        }
        Spacer(GlanceModifier.defaultWeight())
        if (g == null) {
            Text("Start a goal", style = TextStyle(color = c(Orange), fontSize = 22.sp, fontWeight = FontWeight.Bold))
            Text("Tap to pick a challenge", style = TextStyle(color = c(Muted), fontSize = 11.sp))
        } else {
            Text("${(g.progress() * 100).toInt()}%", style = TextStyle(color = c(Orange), fontSize = 30.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(6.dp))
            LinearProgressIndicator(
                progress = g.progress(), modifier = GlanceModifier.fillMaxWidth().height(8.dp),
                color = c(Orange), backgroundColor = c(Color(0xFFF1F1F1)),
            )
            Spacer(GlanceModifier.height(6.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${money((g.target - g.saved).coerceAtLeast(0.0), cur, false)} to go",
                    style = TextStyle(color = c(Muted), fontSize = 11.sp), maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                )
                Box(GlanceModifier.background(ImageProvider(R.drawable.widget_chip_orange)).padding(horizontal = 10.dp, vertical = 5.dp)
                    .clickable(open("save:${g.id}"))) {
                    Text(if (LocalSize.current.width < 200.dp) "+" else "+ Save", style = TextStyle(color = c(Color.White), fontSize = 12.sp, fontWeight = FontWeight.Bold))
                }
            }
            if (streak > 0 && LocalSize.current.width < 200.dp)
                Text("$streak-week streak", style = TextStyle(color = c(Orange), fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
}

class GoalWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GoalWidget()
}

// ---------------------------------------------------------------- Quick actions

private val AmountKey = ActionParameters.Key<Double>("amount")
private val CategoryKey = ActionParameters.Key<String>("category")
private val NoteKey = ActionParameters.Key<String>("note")
private val KeyKey = ActionParameters.Key<String>("key")

/**
 * One row of buttons: Add funds and Take out open the app on that sheet; your usual spends
 * ("Jeep ₱26") and "All done" are recorded right from the home screen, no app needed.
 */
class QuickWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(250.dp, 60.dp), DpSize(250.dp, 130.dp), DpSize(340.dp, 60.dp), DpSize(340.dp, 130.dp), DpSize(340.dp, 180.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Repo.init(context)
        provideContent {
            val d by Repo.data.collectAsState()
            QuickContent(d)
        }
    }
}

@Composable
private fun QuickContent(d: AppData) {
    val size = LocalSize.current
    val cur = d.settings.currency
    val tall = size.height >= 130.dp
    val sts = d.safeToSpend()
    val now = today()
    // Your usual spends (the ones you record again and again) become one-tap buttons.
    val spends = d.templates(now, max = if (size.width >= 340.dp) 3 else 2).filter { it.amount <= d.jar.balance }
    val last = d.txns.firstOrNull { it.epochDay == now && it.minute != null && nowMinute() - it.minute!! in 0..2 }
    Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_bg_orange)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (tall) {
            Row(GlanceModifier.fillMaxWidth().clickable(open("home")), verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.bitz_coin), "Bitz", GlanceModifier.size(20.dp))
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    last?.let { "Saved ${it.note.ifBlank { it.category }} ${money(it.amount, cur, false)} ✓" }
                        ?: if (sts.short > 0) "${money(sts.short, cur, false)} short for what's due" else "Safe to spend ${money(sts.safe, cur, false)}",
                    style = TextStyle(color = c(Color.White), fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                Text(money(d.jar.balance, cur, false), style = TextStyle(color = c(Color.White.copy(alpha = 0.8f)), fontSize = 12.sp))
            }
            // "Did you do these?" on the home screen: the next thing to pay or save, ticked in one tap.
            val nx = d.checkOffs(now).firstOrNull()
            if (nx != null) {
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight().clickable(open("home"))) {
                        Text(nx.question, style = TextStyle(color = c(Color.White), fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                        Text("${money(nx.amount, cur, false)} · ${nx.sub.substringBefore(" · ")}", style = TextStyle(color = c(Color.White.copy(alpha = 0.8f)), fontSize = 11.sp), maxLines = 1)
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    if (nx.amount <= d.jar.balance + 0.005)
                        Chip("✓", actionRunCallback<CheckOffAction>(actionParametersOf(KeyKey to nx.key)))
                }
            }
            Spacer(GlanceModifier.defaultWeight())
        }
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Chip("+ Add", open("add"))
            Spacer(GlanceModifier.width(6.dp))
            Chip("− Spend", open("out"), soft = true)
            spends.forEach { t ->
                Spacer(GlanceModifier.width(6.dp))
                Chip(t.label, actionRunCallback<QuickSpendAction>(actionParametersOf(AmountKey to t.amount, CategoryKey to t.category, NoteKey to t.note)), soft = true)
            }
            if (spends.isEmpty() && Streaks.canCheckIn(d, now) && Streaks.counts(d, now)) {
                Spacer(GlanceModifier.width(6.dp))
                Chip("All done ✓", actionRunCallback<CheckInAction>(), soft = true)
            }
            Spacer(GlanceModifier.defaultWeight())
            Box(GlanceModifier.size(34.dp).background(ImageProvider(R.drawable.widget_chip_soft)).clickable(open("bitzy")), contentAlignment = Alignment.Center) {
                Text("✦", style = TextStyle(color = c(Color.White), fontSize = 16.sp, fontWeight = FontWeight.Bold))
            }
        }
        if (tall && size.height >= 170.dp && spends.isNotEmpty() && Streaks.canCheckIn(d, now) && Streaks.counts(d, now)) {
            Spacer(GlanceModifier.height(8.dp))
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Keep your ${Streaks.current(d, now)}-day streak", style = TextStyle(color = c(Color.White.copy(alpha = 0.85f)), fontSize = 12.sp),
                    modifier = GlanceModifier.defaultWeight())
                Chip("All done ✓", actionRunCallback<CheckInAction>(), soft = true)
            }
        }
    }
}

/** Records a usual spend straight from the widget (only if the jar has it). */
class QuickSpendAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.init(context)
        val amount = parameters[AmountKey] ?: return
        val d = Repo.data.value
        val cur = d.settings.currency
        val msg = if (amount > d.jar.balance + 0.005) "Your jar only has ${money(d.jar.balance, cur, false)}." else {
            Repo.addTxn(Txn(epochDay = today(), amount = amount, type = TxnType.OUT, category = parameters[CategoryKey] ?: "Other",
                note = parameters[NoteKey] ?: "", minute = nowMinute()))
            Repo.saveNow()
            "Saved ${money(amount, cur, false)}. Undo it from Activity in Bitz."
        }
        kotlinx.coroutines.withContext(Dispatchers.Main) { android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show() }
        QuickWidget().update(context, glanceId)
    }
}

/** ✓ on the widget: the same as ticking it on Home (pays from the jar, or saves to the goal). */
class CheckOffAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.init(context)
        val c = Repo.data.value.checkOffs(today()).firstOrNull { it.key == parameters[KeyKey] } ?: return
        // Validated and saved before it says so.
        val r = Repo.checkOff(c)
        Repo.saveNow()
        val msg = when (r) {
            is CheckResult.Done -> (if (c.kind == CheckOff.Kind.GOAL) "Saved to ${c.name}." else "Recorded ${c.name} from your jar.") + " You can reverse it in Bitz."
            is CheckResult.Failed -> r.message
        }
        kotlinx.coroutines.withContext(Dispatchers.Main) { android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show() }
        QuickWidget().update(context, glanceId)
    }
}

/** "All done today" from the widget: keeps the streak once nothing's left to pay or save today. */
class CheckInAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.init(context)
        val ok = Repo.checkIn(); Repo.saveNow()
        kotlinx.coroutines.withContext(Dispatchers.Main) {
            android.widget.Toast.makeText(context, if (ok) "All done. Streak kept!" else "Something's still due today. Check it off first.", android.widget.Toast.LENGTH_SHORT).show()
        }
        QuickWidget().update(context, glanceId)
    }
}

class QuickWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickWidget()
}
