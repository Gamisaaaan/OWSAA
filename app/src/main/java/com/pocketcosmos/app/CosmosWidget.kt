package com.pocketcosmos.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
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
import java.util.concurrent.atomic.AtomicInteger

internal const val WIDGET_RETRY_MS = 1_000L

class CosmosWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetUpdates.invalidateLayout()
        WidgetUpdates.request(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: Bundle
    ) {
        WidgetUpdates.invalidateLayout()
        WidgetUpdates.request(context)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        WidgetUpdates.invalidateLayout()
    }

    override fun onDisabled(context: Context) {
        WidgetUpdates.request(context, includingRemoval = true)
    }
}

internal object WidgetUpdates {
    const val PERIODIC = "cosmos.periodic"
    val lock = Mutex()
    private val revision = AtomicInteger()
    val layoutRevision get() = revision.get()

    fun invalidateLayout() {
        revision.incrementAndGet()
    }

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
            WidgetFrames(context, manager).render(time, ids)
        }
    }
}

internal class WidgetFrames(
    private val context: Context,
    private val manager: AppWidgetManager = AppWidgetManager.getInstance(context),
    private val live: Boolean = false
) {
    private data class Layout(val portrait: SceneSize, val landscape: SceneSize)

    private val scenes = mutableMapOf<SceneSize, WidgetScene>()
    private val retryAfter = mutableMapOf<Layout, Long>()
    private val compactLayouts = mutableSetOf<Layout>()
    private var layouts = emptyMap<Layout, IntArray>()
    private var loadedRevision: Int? = null
    private val click = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun render(time: OrbitTime, ids: IntArray? = null, force: Boolean = false): Boolean {
        val revision = WidgetUpdates.layoutRevision
        val refreshLayout = force || loadedRevision != revision
        if (refreshLayout) {
            layouts = (ids ?: WidgetUpdates.ids(context)).asList().groupBy(::layoutOf)
                .mapValues { (_, widgetIds) -> widgetIds.toIntArray() }
            val sizes = layouts.keys.flatMap { listOf(it.portrait, it.landscape) }.toSet()
            scenes.keys.retainAll(sizes)
            retryAfter.keys.retainAll(layouts.keys)
            compactLayouts.retainAll(layouts.keys)
            loadedRevision = revision
        }
        val images = mutableMapOf<SceneSize, WidgetScene.Frame>()
        fun frame(size: SceneSize) = images.getOrPut(size) {
            scenes.getOrPut(size) { WidgetScene(size, live) }.frame(time)
        }
        val now = SystemClock.elapsedRealtime()
        for ((layout, widgetIds) in layouts) {
            val retryAt = retryAfter[layout]
            if (!refreshLayout && retryAt != null && now < retryAt) continue
            val portrait = frame(layout.portrait)
            val landscape = frame(layout.landscape)
            if (!refreshLayout && retryAt == null && !portrait.changed && !landscape.changed) continue

            fun send(compact: Boolean) {
                val portraitView = makeViews(if (compact) portrait.unscaled else portrait.bitmap)
                val views = if (layout.portrait == layout.landscape) {
                    portraitView
                } else {
                    val landscapeView = makeViews(if (compact) landscape.unscaled else landscape.bitmap)
                    RemoteViews(landscapeView, portraitView)
                }
                manager.updateAppWidget(widgetIds, views)
            }
            try {
                try {
                    send(layout in compactLayouts)
                } catch (error: IllegalArgumentException) {
                    // Retry at the original resolution if the widget host rejects a larger bitmap.
                    if (!compactLayouts.add(layout)) throw error
                    send(compact = true)
                }
                retryAfter.remove(layout)
            } catch (error: RuntimeException) {
                if (retryAfter.put(layout, now + WIDGET_RETRY_MS) == null) {
                    Log.w("PocketCosmos", "Widget update rejected", error)
                }
            }
        }
        return layouts.isNotEmpty()
    }

    private fun makeViews(bitmap: Bitmap) = RemoteViews(context.packageName, R.layout.cosmos_widget).apply {
        setImageViewBitmap(R.id.solar_image, bitmap)
        setOnClickPendingIntent(R.id.widget_root, click)
    }

    private fun layoutOf(id: Int): Layout {
        val options = manager.getAppWidgetOptions(id)
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 100)
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight)
        return Layout(SceneSize.widget(minWidth, maxHeight), SceneSize.widget(maxWidth, minHeight))
    }
}

private class WidgetScene(size: SceneSize, live: Boolean) {
    data class Frame(val bitmap: Bitmap, val unscaled: Bitmap, val changed: Boolean)

    private val scene = SolarScene(size, widget = true)
    // The complete scene is opaque. A 16-bit live frame keeps the 2× pixel artwork at half the size.
    private val bitmap = Bitmap.createBitmap(
        size.width * 2, size.height * 2,
        if (live) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
    )
    private val canvas = Canvas(bitmap)
    private val bounds = Rect(0, 0, bitmap.width, bitmap.height)
    private val paint = Paint().apply { isFilterBitmap = false }
    private var lastPositions: List<Pair<Int, Int>>? = null
    private lateinit var unscaled: Bitmap

    fun frame(time: OrbitTime): Frame {
        val positions = scene.positions(time)
        val changed = lastPositions != positions
        if (changed) {
            unscaled = scene.render(positions)
            canvas.drawBitmap(unscaled, null, bounds, paint)
            lastPositions = positions
        }
        return Frame(bitmap, unscaled, changed)
    }
}
