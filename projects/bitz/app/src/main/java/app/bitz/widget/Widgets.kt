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
            runCatching { BalanceWidget().updateAll(app); GoalWidget().updateAll(app) }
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
            Box(
                GlanceModifier.background(ImageProvider(R.drawable.widget_chip_white)).padding(horizontal = 14.dp, vertical = 7.dp)
                    .clickable(open("add")),
            ) { Text("+ Add", style = TextStyle(color = c(Orange), fontSize = 13.sp, fontWeight = FontWeight.Bold)) }
        }
    }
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
            Text(
                "${money((g.target - g.saved).coerceAtLeast(0.0), cur, false)} to go",
                style = TextStyle(color = c(Muted), fontSize = 11.sp), maxLines = 1,
            )
            if (streak > 0 && LocalSize.current.width < 200.dp)
                Text("$streak-week streak", style = TextStyle(color = c(Orange), fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
        }
    }
}

class GoalWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GoalWidget()
}
