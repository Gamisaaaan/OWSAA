package com.pocketcosmos.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.TimeUnit

class CosmosWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdates.request(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: Bundle
    ) {
        WidgetUpdates.request(context)
    }

    override fun onDisabled(context: Context) {
        WidgetUpdates.request(context, includingRemoval = true)
    }
}

internal object WidgetUpdates {
    const val PERIODIC = "cosmos.periodic"
    val lock = Mutex()

    fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, CosmosWidget::class.java))

    fun request(context: Context, includingRemoval: Boolean = false) {
        if (!includingRemoval && ids(context).isEmpty()) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            "cosmos.refresh", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<RefreshWidgets>().build()
        )
    }
}

class RefreshWidgets(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result = WidgetUpdates.lock.withLock {
        try {
            refresh()
            Result.success()
        } catch (_: IOException) {
            Result.retry()
        }
    }

    private suspend fun refresh() {
        val context = applicationContext
        val manager = AppWidgetManager.getInstance(context)
        val ids = WidgetUpdates.ids(context)
        val work = WorkManager.getInstance(context)
        if (ids.isEmpty()) {
            work.cancelUniqueWork(WidgetUpdates.PERIODIC)
            return
        }

        val repository = context.cosmosSettings()
        repository.initialize()
        val settings = repository.settings.first()
        if (WidgetUpdates.PERIODIC !in tags) {
            val periodic = PeriodicWorkRequestBuilder<RefreshWidgets>(
                settings.intervalMinutes.toLong(), TimeUnit.MINUTES
            ).setInitialDelay(settings.intervalMinutes.toLong(), TimeUnit.MINUTES)
                .addTag(WidgetUpdates.PERIODIC)
                .build()
            work.enqueueUniquePeriodicWork(WidgetUpdates.PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, periodic)
        }

        val music = MusicOrbit.state.value
        if (!music.active) {
            val time = settings.orbitTime(System.currentTimeMillis(), music.offsetAt(SystemClock.elapsedRealtime()))
            WidgetFrames(context).render(time, ids, manager)
        }
    }
}

internal class WidgetFrames(private val context: Context) {
    private val scenes = mutableMapOf<SceneSize, SolarScene>()
    private val rejectedWidgets = mutableSetOf<Int>()
    private val click = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun render(
        time: OrbitTime,
        ids: IntArray,
        manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    ) {
        val images = mutableMapOf<SceneSize, Bitmap>()
        fun makeViews(size: SceneSize): RemoteViews {
            val image = images.getOrPut(size) {
                val scene = scenes.getOrPut(size) { SolarScene(size, widget = true) }
                val raster = scene.render(scene.positions(time))
                Bitmap.createScaledBitmap(raster, size.width * 2, size.height * 2, false)
            }
            return RemoteViews(context.packageName, R.layout.cosmos_widget).apply {
                setImageViewBitmap(R.id.solar_image, image)
                setOnClickPendingIntent(R.id.widget_root, click)
            }
        }
        for (id in ids) {
            val options = manager.getAppWidgetOptions(id)
            val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 100)
            val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight)
            val portrait = SceneSize.widget(minWidth, maxHeight)
            val landscape = SceneSize.widget(maxWidth, minHeight)
            val views = if (portrait == landscape) {
                makeViews(portrait)
            } else {
                RemoteViews(makeViews(landscape), makeViews(portrait))
            }
            try {
                manager.updateAppWidget(id, views)
                rejectedWidgets.remove(id)
            } catch (error: IllegalArgumentException) {
                if (rejectedWidgets.add(id)) Log.w("PocketCosmos", "Widget $id rejected an image update", error)
            }
        }
        scenes.keys.retainAll(images.keys)
        rejectedWidgets.retainAll(ids.toSet())
    }
}
