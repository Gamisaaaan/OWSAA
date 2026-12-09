package com.pocketcosmos.app

import android.Manifest
import android.annotation.SuppressLint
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
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val EXTRA_OPEN_ASTRONOMY = "com.pocketcosmos.app.OPEN_ASTRONOMY"
private const val CHANNEL = "astronomy_events"

internal object AstronomyAlerts {
    private const val PERIODIC = "cosmos.astronomy.periodic"
    private const val IMMEDIATE = "cosmos.astronomy.immediate"

    fun sync(context: Context, enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        if (enabled) {
            work.enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<AstronomyAlertWorker>(12, TimeUnit.HOURS)
                    .setInitialDelay(12, TimeUnit.HOURS).build()
            )
            checkSoon(context)
        } else {
            work.cancelUniqueWork(PERIODIC)
            work.cancelUniqueWork(IMMEDIATE)
        }
    }

    fun checkSoon(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<AstronomyAlertWorker>().build()
        )
    }
}

class AstronomyAlertWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result = alertLock.withLock {
        try {
            showUpcoming()
            Result.success()
        } catch (_: IOException) {
            Result.retry()
        }
    }

    @SuppressLint("MissingPermission") // Checked on API 33+ immediately before posting.
    private suspend fun showUpcoming() {
        val context = applicationContext
        val store = context.cosmosSettings()
        val settings = store.settings.first()
        if (!settings.astronomyNotificationsEnabled) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
        ) return

        val data = AstronomyRepository.load(context)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val alreadyNotified = store.notifiedAstronomyIds()
        val upcoming = data.upcoming(settings.observationRegion, now).filter {
            it.id !in alreadyNotified && it.daysUntil(now, zone) <= 1
        }
        if (upcoming.isEmpty()) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "実際の天文イベント", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(EXTRA_OPEN_ASTRONOMY, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val sent = mutableSetOf<String>()
        for (event in upcoming) {
            val body = event.dateLabel(zone) + "\n" + event.visibility +
                if (data.isStale(now)) "\n同梱資料の更新から90日以上経過しています。" else ""
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(event.title)
                .setContentText(event.dateLabel(zone))
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build()
            try {
                manager.notify(event.id, 1, notification)
                sent += event.id
            } catch (_: SecurityException) {
                // The notification permission may have been revoked since the initial check.
                break
            }
        }
        if (sent.isNotEmpty()) store.recordAstronomyAlerts(sent, data.events.map { it.id }.toSet())
    }

    private companion object {
        val alertLock = Mutex()
    }
}
