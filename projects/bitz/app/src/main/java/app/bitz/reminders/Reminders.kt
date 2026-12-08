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
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.bitz.MainActivity
import app.bitz.R
import app.bitz.data.Repo
import app.bitz.data.money
import app.bitz.data.relative
import app.bitz.data.today
import app.bitz.data.upcoming
import java.util.concurrent.TimeUnit

object Reminders {
    const val CHANNEL = "dues"

    fun schedule(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Upcoming payments", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Bills, loan installments and pay-later dues" }
        )
        val req = PeriodicWorkRequestBuilder<DueWorker>(12, TimeUnit.HOURS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("bitz-dues", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class DueWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        Repo.init(ctx)
        val d = Repo.data.value
        if (!d.settings.remindersOn) return Result.success()
        val items = d.upcoming(withinDays = d.settings.remindDaysBefore)
        if (items.isEmpty()) return Result.success()

        // At most one reminder per day.
        val prefs = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        if (prefs.getLong("last", -1) == today()) return Result.success()

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        val cur = d.settings.currency
        val total = items.sumOf { it.amount }
        val lines = items.take(6).map { "${it.title} · ${money(it.amount, cur)} · ${it.epochDay.relative()}" }
        val pi = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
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
        return Result.success()
    }
}
