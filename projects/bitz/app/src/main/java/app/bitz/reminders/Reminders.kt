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
import app.bitz.data.upcoming
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Reminders {
    const val CHANNEL = "dues"
    const val ALERTS = "alerts"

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
        val req = PeriodicWorkRequestBuilder<DueWorker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("bitz-dues", ExistingPeriodicWorkPolicy.KEEP, req)
        scheduleRecap(ctx, ExistingWorkPolicy.KEEP)
    }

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
        Reminders.scheduleRecap(ctx, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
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
        if (d.settings.remindersOn) dues(ctx, d, prefs, pi)
        if (d.settings.alertsOn) alert(ctx, d, prefs, pi)
        return Result.success()
    }

    private fun dues(ctx: Context, d: AppData, prefs: android.content.SharedPreferences, pi: PendingIntent) {
        val items = d.upcoming(withinDays = d.settings.remindDaysBefore)
        if (items.isEmpty()) return
        // At most one reminder per day.
        if (prefs.getLong("last", -1) == today()) return
        val cur = d.settings.currency
        val total = items.sumOf { it.amount }
        val lines = items.take(6).map { "${it.title} · ${money(it.amount, cur)} · ${it.epochDay.relative()}" }
        val n = NotificationCompat.Builder(ctx, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_bitz)
            .setContentTitle("${items.size} payment${if (items.size > 1) "s" else ""} coming up · ${money(total, cur)}")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } })
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(1001, n)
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
