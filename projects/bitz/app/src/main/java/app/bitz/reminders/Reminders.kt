package app.bitz.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.bitz.MainActivity
import app.bitz.R
import app.bitz.data.AppData
import app.bitz.data.Repo
import app.bitz.data.Tone
import app.bitz.data.insights
import app.bitz.data.money
import app.bitz.data.relative
import app.bitz.data.today
import app.bitz.data.recap
import app.bitz.data.dueNotice
import app.bitz.data.savingsNotice
import app.bitz.data.inQuietHours
import app.bitz.data.nextIncome
import app.bitz.data.checkOffs
import app.bitz.data.isForToday
import app.bitz.data.isIncome
import app.bitz.data.MoneyTips
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Reminders {
    const val CHANNEL = "dues"
    const val ALERTS = "alerts"
    const val MORNING = "morning"

    fun schedule(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Upcoming payments", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Bills, loan installments and pay-later dues" }
        )
        nm.createNotificationChannel(
            NotificationChannel(ALERTS, "Money alerts", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Heads-ups before you overspend a budget or run short before payday" }
        )
        nm.createNotificationChannel(
            NotificationChannel(MORNING, "Morning reminder", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Around 8 am: today's streak goal and a money tip" }
        )
        val req = PeriodicWorkRequestBuilder<DueWorker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("bitz-dues", ExistingPeriodicWorkPolicy.KEEP, req)
        scheduleRecap(ctx, ExistingWorkPolicy.KEEP)
        scheduleDaily(ctx, "bitz-morning", 8, 5, MorningWorker::class.java, ExistingWorkPolicy.KEEP)
        scheduleDaily(ctx, "bitz-streak", 19, 30, StreakWorker::class.java, ExistingWorkPolicy.KEEP)
    }

    /** Runs [worker] once at the next [hour]:[minute]; the worker schedules its own next run. */
    fun scheduleDaily(ctx: Context, name: String, hour: Int, minute: Int, worker: Class<out androidx.work.ListenableWorker>, policy: ExistingWorkPolicy) {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(hour, minute)
        if (!at.isAfter(now.plusMinutes(5))) at = at.plusDays(1)
        val req = androidx.work.OneTimeWorkRequest.Builder(worker).setInitialDelay(Duration.between(now, at).toMinutes(), TimeUnit.MINUTES).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(name, policy, req)
    }

    fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openApp(ctx: Context, what: String? = null, code: Int = 0): PendingIntent = PendingIntent.getActivity(
        ctx, code, Intent(ctx, MainActivity::class.java).apply { what?.let { putExtra("bitz_open", it) } },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** A notification button that does one thing without opening the app (see [NotifAction]). */
    fun button(ctx: Context, code: Int, action: String, extras: Intent.() -> Unit = {}): PendingIntent = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, NotifAction::class.java).setAction(action).apply(extras),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The evening recap runs once a day around 8 pm and checks the setting itself, so turning it off needs no rescheduling. */
    fun scheduleRecap(ctx: Context, policy: ExistingWorkPolicy) {
        val now = LocalDateTime.now()
        var at = now.toLocalDate().atTime(20, 0)
        if (!at.isAfter(now.plusMinutes(5))) at = at.plusDays(1)
        val req = OneTimeWorkRequestBuilder<RecapWorker>().setInitialDelay(Duration.between(now, at).toMinutes(), TimeUnit.MINUTES).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("bitz-recap", policy, req)
    }
}

class RecapWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        // A failed run must not end the daily chain: the next one is booked whatever happens.
        runCatching { recap(ctx) }
        Reminders.scheduleRecap(ctx, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    private fun recap(ctx: Context) {
        Repo.init(ctx)
        val d = Repo.data.value
        val prefs = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (d.settings.recapOn && allowed && d.settings.onboarded && prefs.getLong("recap-last", -1) != today()) {
            val r = d.recap(today())
            val pi = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(ctx, Reminders.ALERTS)
                .setSmallIcon(R.drawable.ic_stat_bitz)
                .setContentTitle(r.title)
                .setContentText(r.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(r.body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(1003, n)
            prefs.edit().putLong("recap-last", today()).apply()
        }
    }
}

class DueWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Repo.init(ctx)
        val d = Repo.data.value
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()
        val prefs = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Quiet at night: this runs every 12 hours, so one of each day's two runs is always in the day.
        // Watchdog: if a daily chain (morning, evening streak, recap) ever stopped, this restarts it.
        // KEEP leaves a chain that is still booked alone.
        Reminders.scheduleDaily(ctx, "bitz-morning", 8, 5, MorningWorker::class.java, ExistingWorkPolicy.KEEP)
        Reminders.scheduleDaily(ctx, "bitz-streak", 19, 30, StreakWorker::class.java, ExistingWorkPolicy.KEEP)
        Reminders.scheduleRecap(ctx, ExistingWorkPolicy.KEEP)
        if (inQuietHours(LocalDateTime.now().hour) || !d.settings.onboarded) return Result.success()
        if (d.settings.remindersOn) dues(ctx, d, prefs, pi)
        if (d.settings.alertsOn) alert(ctx, d, prefs, pi)
        return Result.success()
    }

    private fun dues(ctx: Context, d: AppData, prefs: android.content.SharedPreferences, pi: PendingIntent) {
        // At most one reminder per day; what it says (late first, what "I paid" does) comes from dueNotice.
        if (prefs.getLong("last", -1) == today()) return
        val notice = d.dueNotice(d.settings.remindDaysBefore) ?: return
        val lines = notice.lines + listOfNotNull(notice.buttonNote)
        val b = NotificationCompat.Builder(ctx, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_bitz)
            .setContentTitle(notice.title)
            .setContentText(notice.lines.first())
            .setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } })
            .setContentIntent(Reminders.openApp(ctx, "pay", 11))
            .setAutoCancel(true)
        // The nearest one can be ticked off right here, only when the jar covers it: it's recorded as paid
        // from the jar, like ✓ on Home, and the note above says what that leaves.
        notice.payable?.let { first ->
            b.addAction(0, "I paid ${money(first.amount, d.settings.currency, false)}", Reminders.button(ctx, 21, NotifAction.PAID) {
                putExtra("kind", first.kind.name); putExtra("ref", first.refId); putExtra("due", first.epochDay); putExtra("index", first.installmentIndex); putExtra("id", 1001)
            })
        }
        NotificationManagerCompat.from(ctx).notify(1001, b.build())
        prefs.edit().putLong("last", today()).apply()
    }

    /**
     * The most important warning from Bitzy's check-up (a budget at 80 %, a jar that won't last until
     * payday, spending well above last week…), before it becomes a problem. Each warning is sent at most
     * once every 3 days, and never more than one alert a day.
     */
    private fun alert(ctx: Context, d: AppData, prefs: android.content.SharedPreferences, pi: PendingIntent) {
        val now = today()
        if (prefs.getLong("alert-last", -1) == now) return
        val sent = prefs.getStringSet("alert-sent", emptySet())!!.mapNotNull { e ->
            e.substringBeforeLast(':').takeIf { e.substringAfterLast(':').toLongOrNull()?.let { now - it < 3 } == true }?.let { it to e }
        }
        val pick = d.insights(now).firstOrNull { (it.tone == Tone.URGENT || it.tone == Tone.WARN) && sent.none { s -> s.first == it.id } } ?: return
        val n = NotificationCompat.Builder(ctx, Reminders.ALERTS)
            .setSmallIcon(R.drawable.ic_stat_bitz)
            .setContentTitle(pick.title)
            .setContentText(pick.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(pick.body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(1002, n)
        prefs.edit().putLong("alert-last", now).putStringSet("alert-sent", sent.map { it.second }.toSet() + "${pick.id}:$now").apply()
    }
}

/**
 * Every morning around 8 am, at most one notification: the payday nudge on a payday, else the savings
 * nudge when a goal's amount is due, else the everyday morning reminder (today's streak goal). Each
 * carries the day's money tip when the morning reminder is on.
 */
class MorningWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        // A failed run must not end the daily chain: tomorrow is booked whatever happens today.
        runCatching { morning(ctx) }
        Reminders.scheduleDaily(ctx, "bitz-morning", 8, 5, MorningWorker::class.java, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    private fun morning(ctx: Context) {
        Repo.init(ctx)
        val d = Repo.data.value
        val now = today()
        val prefs = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        if (!d.settings.onboarded || !Reminders.allowed(ctx) || prefs.getLong("morning-last", -1) == now) return
        val tip = if (d.settings.morningOn) "\n\n💡 ${MoneyTips.forDay(now)}" else ""
        var sent = false

        val inc = d.nextIncome(now - 1)?.takeIf { it.day == now }
        val freq = d.profile?.incomes?.firstOrNull { it.label == inc?.label }?.freq
        // Daily and school-day income would mean a payday nudge every morning: too many. Those are left out.
        val rare = freq != null && freq != app.bitz.data.Freq.DAILY && freq != app.bitz.data.Freq.SCHOOL_DAYS
        val alreadyIn = d.txns.any { it.isIncome && it.epochDay == now }
        if (inc != null && rare && !alreadyIn && d.settings.paydayOn && prefs.getLong("payday-last", -1) != now) {
            val cur = d.settings.currency
            val text = "Did your ${inc.label.lowercase()} come in? Add it and Bitz shows what to pay and save."
            val n = NotificationCompat.Builder(ctx, Reminders.ALERTS)
                .setSmallIcon(R.drawable.ic_stat_bitz)
                .setContentTitle("${inc.label} day")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text + tip))
                .setContentIntent(Reminders.openApp(ctx, "add", 12))
                .setAutoCancel(true)
                .addAction(0, "Add ${money(inc.amount, cur, false)}", Reminders.button(ctx, 22, NotifAction.ADD_INCOME) {
                    putExtra("amount", inc.amount); putExtra("label", inc.label); putExtra("id", 1004)
                })
                .addAction(0, "Different amount", Reminders.openApp(ctx, "add", 13))
                .build()
            NotificationManagerCompat.from(ctx).notify(1004, n)
            prefs.edit().putLong("payday-last", now).apply()
            sent = true
        }
        // A goal's planned amount is due today. Not on a payday morning (one nudge is enough).
        val savings = if (sent) null else d.savingsNotice(now)
        if (savings != null && d.settings.savingsNudgeOn && prefs.getLong("save-last", -1) != now) {
            val n = NotificationCompat.Builder(ctx, Reminders.ALERTS)
                .setSmallIcon(R.drawable.ic_stat_bitz)
                .setContentTitle(savings.title)
                .setContentText(savings.lines.first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(savings.lines.first() + tip))
                .setContentIntent(Reminders.openApp(ctx, "home", 16))
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(1006, n)
            prefs.edit().putLong("save-last", now).apply()
            sent = true
        }
        // Any other morning: today's goal and the tip. Skipped if Android ran this late (after noon),
        // so it is never a "good morning" in the afternoon.
        if (!sent && d.settings.morningOn && LocalDateTime.now().hour < 12) {
            val note = morningNote(d, now)
            val n = NotificationCompat.Builder(ctx, Reminders.MORNING)
                .setSmallIcon(R.drawable.ic_stat_bitz)
                .setContentTitle(note.title)
                .setContentText(note.line)
                .setStyle(NotificationCompat.BigTextStyle().bigText(note.line + tip))
                .setContentIntent(Reminders.openApp(ctx, "home", 17))
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(1007, n)
            sent = true
        }
        if (sent) prefs.edit().putLong("morning-last", now).apply()
    }
}

/** The everyday morning reminder's words: a greeting and today's streak goal, from the same rules as Home. */
data class MorningNote(val title: String, val line: String)

fun morningNote(d: AppData, now: Long): MorningNote {
    val name = d.profile?.name?.trim().orEmpty()
    val streak = app.bitz.data.Streaks.current(d, now)
    val goal = app.bitz.ui.streakToday(d, now)
    val keep = streak > 0 && !app.bitz.data.Streaks.doneToday(d, now) && app.bitz.data.Streaks.counts(d, now)
    return MorningNote(
        title = if (name.isEmpty()) "Good morning" else "Good morning, $name",
        line = if (keep) "Keep your $streak-day streak: ${goal.replaceFirstChar { it.lowercase() }}" else goal,
    )
}

/** Evening, only when a streak would break tonight: log something, or say nothing was spent. */
class StreakWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        // A failed run must not end the daily chain: the next one is booked whatever happens.
        runCatching { streak(ctx) }
        Reminders.scheduleDaily(ctx, "bitz-streak", 19, 30, StreakWorker::class.java, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    private fun streak(ctx: Context) {
        Repo.init(ctx)
        val d = Repo.data.value
        val now = today()
        val streak = app.bitz.data.Streaks.current(d, now)
        val prefs = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        // Only on a streak day (an allowance day, or any day for weekly/monthly pay) that isn't done yet.
        if (d.settings.streakNudgeOn && d.settings.onboarded && streak > 0 && !app.bitz.data.Streaks.doneToday(d, now) &&
            app.bitz.data.Streaks.counts(d, now) && Reminders.allowed(ctx) && prefs.getLong("streak-last", -1) != now) {
            val next = app.bitz.data.Streaks.nextStage(streak)
            val more = next?.let { " ${it.days - streak} more day${if (it.days - streak == 1) "" else "s"} to ${it.name.lowercase()}." } ?: ""
            val b = NotificationCompat.Builder(ctx, Reminders.ALERTS)
                .setSmallIcon(R.drawable.ic_stat_bitz)
                .setContentTitle("Keep your $streak-day streak")
                .setContentIntent(Reminders.openApp(ctx, "home", 14))
                .setAutoCancel(true)
            b.setContentText(app.bitz.ui.streakToday(d, now) + more).addAction(0, "Open Bitz", Reminders.openApp(ctx, "home", 15))
            val n = b.build()
            NotificationManagerCompat.from(ctx).notify(1005, n)
            prefs.edit().putLong("streak-last", now).apply()
        }
    }
}

/**
 * Buttons on Bitz notifications. Each does exactly what its label says, the same as doing it in
 * the app: nothing else changes, and nothing is sent anywhere.
 */
class NotifAction : android.content.BroadcastReceiver() {
    companion object {
        const val CHECK_IN = "app.bitz.CHECK_IN"
        const val ADD_INCOME = "app.bitz.ADD_INCOME"
        const val PAID = "app.bitz.PAID"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        Repo.init(ctx)
        val cur = Repo.data.value.settings.currency
        val msg = when (intent.action) {
            // Old "All done" buttons on notifications from before 1.13.2: the streak keeps itself now.
            CHECK_IN -> "Your streak counts by itself now, once today's goal is done."
            ADD_INCOME -> {
                val amt = intent.getDoubleExtra("amount", 0.0).takeIf { it > 0 } ?: return
                // One entry per payday: pressing the button again doesn't add it twice.
                Repo.addTxn(app.bitz.data.Txn(id = "payday-${today()}-${intent.getStringExtra("label")}", epochDay = today(), amount = amt,
                    type = app.bitz.data.TxnType.IN, category = intent.getStringExtra("label") ?: "Income", minute = app.bitz.data.nowMinute()))
                    ?: "Added ${money(amt, cur, false)} to your jar."
            }
            PAID -> {
                val ref = intent.getStringExtra("ref") ?: return
                if (intent.getStringExtra("kind") == app.bitz.data.DueKind.BILL.name) { Repo.payBill(ref, true, intent.getLongExtra("due", -1).takeIf { it >= 0 }) ?: "Marked paid. It's out of your jar." }
                else when (val r = Repo.payInstallment(ref, intent.getIntExtra("index", -1), true)) {
                    is app.bitz.data.RepayResult.Rejected -> r.message
                    else -> "Recorded. It's out of your jar and credited to the installment."
                }
            }
            else -> return
        }
        Repo.saveNow()
        NotificationManagerCompat.from(ctx).cancel(intent.getIntExtra("id", 0))
        android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}
