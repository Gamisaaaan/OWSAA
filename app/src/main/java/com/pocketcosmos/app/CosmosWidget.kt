package com.pocketcosmos.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val WIDGET_RETRY_MS = 1_000L
private const val DELETED_IDS = "deleted_widget_ids"
private const val OLD_IDS = "old_widget_ids"
private const val RESTORED_IDS = "restored_widget_ids"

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
        WidgetUpdates.request(context, workDataOf(DELETED_IDS to ids))
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        WidgetUpdates.invalidateLayout()
        WidgetUpdates.request(
            context,
            workDataOf(OLD_IDS to oldWidgetIds, RESTORED_IDS to newWidgetIds)
        )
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

    fun request(context: Context, data: Data = Data.EMPTY, includingRemoval: Boolean = false) {
        if (data == Data.EMPTY && !includingRemoval && ids(context).isEmpty()) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            "cosmos.refresh", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<RefreshWidgets>().setInputData(data).build()
        )
    }
}

internal fun WidgetConfig.hasLivePlanets() = mode == WidgetMode.SOLAR_SYSTEM && showPlanets

internal fun hasExpandedHud(widthDp: Int, heightDp: Int) = widthDp >= 220 && heightDp >= 140

internal data class WidgetViewSize(
    val scene: SceneSize,
    val short: Boolean,
    val tall: Boolean,
    val narrow: Boolean,
    val clockScale: Float,
    val canShowBattery: Boolean,
    val canShowAstronomyEvent: Boolean
)

internal fun widgetViewSize(widthDp: Int, heightDp: Int, fontScale: Float, profile: WidgetConfig): WidgetViewSize {
    // Launchers report space in dp, including for grids with different cell sizes.
    val short = heightDp < 80
    val tall = hasExpandedHud(widthDp, heightDp)
    val clockSp = profile.clockSize.timeSp + if (profile.showDate) profile.clockSize.dateSp else 0f
    val clockHeight = clockSp * fontScale * 1.15f
    val metricSp = if (profile.showBattery || profile.showMode || profile.showSpeed) 37f else 22f
    // Reserve the short clock panel's 3dp outer and 2dp inner padding on each edge.
    val clockScale = if (short) {
        ((heightDp - 10f) / (profile.clockSize.timeSp * fontScale * 1.2f)).coerceIn(.25f, 1f)
    } else 1f
    return WidgetViewSize(
        scene = SceneSize.widget(widthDp, heightDp),
        short = short,
        tall = tall,
        narrow = widthDp < 260,
        clockScale = clockScale,
        canShowBattery = !short && heightDp >= clockHeight + 40f,
        canShowAstronomyEvent = tall && heightDp >= clockHeight + metricSp * fontScale + 22f
    )
}

internal enum class WidgetCharge { CHARGING, FULL, OTHER }

internal data class WidgetBattery(val percent: Int, val charge: WidgetCharge)

internal fun widgetBattery(level: Int, scale: Int, status: Int): WidgetBattery? {
    if (scale <= 0 || level !in 0..scale) return null
    val percent = ((level.toLong() * 100 + scale / 2) / scale).toInt()
    val charge = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> WidgetCharge.CHARGING
        BatteryManager.BATTERY_STATUS_FULL -> WidgetCharge.FULL
        else -> WidgetCharge.OTHER
    }
    return WidgetBattery(percent, charge)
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
        val configStore = context.widgetConfigs()
        val ids = WidgetUpdates.ids(context)
        inputData.getIntArray(DELETED_IDS)?.let { deleted ->
            configStore.remove(deleted.filter { it !in ids }.toIntArray())
        }
        val restored = inputData.getIntArray(RESTORED_IDS)
        if (restored != null) {
            configStore.restore(inputData.getIntArray(OLD_IDS) ?: intArrayOf(), restored, workId = id.toString())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                for (id in restored) {
                    if (id in ids) {
                        manager.updateAppWidgetOptions(id, Bundle().apply {
                            putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true)
                        })
                    }
                }
            }
        }
        val work = WorkManager.getInstance(context)
        if (ids.isEmpty()) {
            work.cancelUniqueWork(WidgetUpdates.PERIODIC)
            return
        }

        val repository = context.cosmosSettings()
        repository.initialize()
        val settings = repository.settings.first()
        val periodicRun = WidgetUpdates.PERIODIC in tags
        if (!periodicRun) {
            val periodic = PeriodicWorkRequestBuilder<RefreshWidgets>(
                settings.intervalMinutes.toLong(), TimeUnit.MINUTES
            ).setInitialDelay(settings.intervalMinutes.toLong(), TimeUnit.MINUTES)
                .addTag(WidgetUpdates.PERIODIC)
                .build()
            work.enqueueUniquePeriodicWork(WidgetUpdates.PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, periodic)
        }

        val profiles = configStore.configs.first()
        val music = MusicOrbit.state.value
        val refreshIds = if (music.active && periodicRun) {
            ids.filterNot { (profiles[it] ?: WidgetConfig()).hasLivePlanets() }.toIntArray()
        } else {
            ids
        }
        val wall = System.currentTimeMillis()
        val time = settings.orbitTime(wall, music.offsetAt(SystemClock.elapsedRealtime()))
        WidgetFrames(context, manager).render(time, profiles, refreshIds, wall, settings, music.active)
    }
}

internal class WidgetFrames(
    private val context: Context,
    private val manager: AppWidgetManager = AppWidgetManager.getInstance(context),
    private val live: Boolean = false
) {
    private data class Layout(val portrait: WidgetViewSize, val landscape: WidgetViewSize, val profile: WidgetConfig)
    private data class SceneKey(val size: SceneSize, val profile: WidgetConfig)

    private val scenes = mutableMapOf<SceneKey, WidgetScene>()
    private val retryAfter = mutableMapOf<Layout, Long>()
    private val compactLayouts = mutableSetOf<Layout>()
    private val clicks = mutableMapOf<Int, PendingIntent>()
    private var layouts = emptyMap<Layout, IntArray>()
    private var loadedRevision: Int? = null
    private var loadedProfiles: Map<Int, WidgetConfig> = emptyMap()

    fun render(
        time: OrbitTime,
        profiles: Map<Int, WidgetConfig>,
        ids: IntArray? = null,
        wall: Long = System.currentTimeMillis(),
        settings: CosmosSettings? = null,
        musicActive: Boolean = false,
        force: Boolean = false
    ): Boolean {
        val revision = WidgetUpdates.layoutRevision
        val refreshLayout = force || loadedRevision != revision || loadedProfiles != profiles
        if (refreshLayout) {
            layouts = (ids ?: WidgetUpdates.ids(context)).asList()
                .mapNotNull { id ->
                    val profile = profiles[id] ?: WidgetConfig()
                    if (live && !profile.hasLivePlanets()) null else id to layoutOf(id, profile)
                }
                .groupBy({ it.second }, { it.first })
                .mapValues { (_, widgetIds) -> widgetIds.toIntArray() }
            val keys = layouts.keys.flatMap { layout ->
                listOf(SceneKey(layout.portrait.scene, layout.profile), SceneKey(layout.landscape.scene, layout.profile))
            }.toSet()
            scenes.keys.retainAll(keys)
            clicks.keys.retainAll(layouts.values.flatMap { it.asIterable() }.toSet())
            retryAfter.keys.retainAll(layouts.keys)
            compactLayouts.retainAll(layouts.keys)
            loadedRevision = revision
            loadedProfiles = profiles
        }
        val images = mutableMapOf<SceneKey, WidgetScene.Frame>()
        val event = settings?.let { cosmicEventAt(wall, it.eventFrequency, animated = false) }
        fun frame(size: WidgetViewSize, profile: WidgetConfig): WidgetScene.Frame {
            val key = SceneKey(size.scene, profile)
            return images.getOrPut(key) {
                scenes.getOrPut(key) { WidgetScene(key.size, key.profile, live) }.frame(time, wall, event)
            }
        }

        // Read the sticky broadcast at most once per normal refresh, and only for a visible gauge.
        val battery = if (!live && layouts.keys.any { layout ->
            layout.profile.mode == WidgetMode.SPACESHIP_HUD && layout.profile.showBattery &&
                (layout.portrait.canShowBattery || layout.landscape.canShowBattery)
        }) readBattery() else null

        val nextAstronomyEvent = if (!live && settings != null && layouts.keys.any { layout ->
            layout.profile.mode == WidgetMode.SPACESHIP_HUD && layout.profile.showNextAstronomyEvent &&
                (layout.portrait.canShowAstronomyEvent || layout.landscape.canShowAstronomyEvent)
        }) readNextAstronomyEvent(settings, wall) else null

        val now = SystemClock.elapsedRealtime()
        for ((layout, widgetIds) in layouts) {
            val retryAt = retryAfter[layout]
            if (!refreshLayout && retryAt != null && now < retryAt) continue
            val portrait = frame(layout.portrait, layout.profile)
            val landscape = frame(layout.landscape, layout.profile)
            if (!refreshLayout && retryAt == null && !portrait.changed && !landscape.changed) continue

            fun send(compact: Boolean) {
                for (id in widgetIds) {
                    val tap = clicks.getOrPut(id) { widgetClick(id) }
                    val portraitView = makeViews(
                        if (compact) portrait.unscaled else portrait.bitmap,
                        layout.portrait, layout.profile, tap, battery, settings, musicActive, nextAstronomyEvent
                    )
                    val views = if (layout.portrait == layout.landscape) {
                        portraitView
                    } else {
                        val landscapeView = makeViews(
                            if (compact) landscape.unscaled else landscape.bitmap,
                            layout.landscape, layout.profile, tap, battery, settings, musicActive, nextAstronomyEvent
                        )
                        RemoteViews(landscapeView, portraitView)
                    }
                    manager.updateAppWidget(id, views)
                }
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

    private fun makeViews(
        bitmap: Bitmap,
        size: WidgetViewSize,
        profile: WidgetConfig,
        tap: PendingIntent,
        battery: WidgetBattery?,
        settings: CosmosSettings?,
        musicActive: Boolean,
        nextAstronomyEvent: String?
    ) = RemoteViews(
        context.packageName, if (size.short) R.layout.cosmos_widget_compact else R.layout.cosmos_widget
    ).apply {
        setImageViewBitmap(R.id.solar_image, bitmap)
        setOnClickPendingIntent(R.id.widget_root, tap)

        val bottom = profile.clockPosition == ClockPosition.BOTTOM_LEFT ||
            profile.clockPosition == ClockPosition.BOTTOM_RIGHT
        val right = profile.clockPosition == ClockPosition.TOP_RIGHT ||
            profile.clockPosition == ClockPosition.BOTTOM_RIGHT
        show(R.id.widget_clock_top_space, bottom)
        show(R.id.widget_clock_bottom_space, !bottom)
        show(R.id.widget_clock_left_space, right)
        show(R.id.widget_clock_right_space, !right)
        setTextColor(R.id.widget_time, profile.clockColor.color)
        setTextColor(R.id.widget_date, profile.clockColor.dateColor)
        setTextViewTextSize(R.id.widget_time, TypedValue.COMPLEX_UNIT_SP, profile.clockSize.timeSp * size.clockScale)
        setTextViewTextSize(R.id.widget_date, TypedValue.COMPLEX_UNIT_SP, profile.clockSize.dateSp * size.clockScale)
        show(R.id.widget_date, profile.showDate)

        val hud = profile.mode == WidgetMode.SPACESHIP_HUD
        show(R.id.widget_hud_outline, hud)
        if (size.short) return@apply

        val subject = when (profile.mode) {
            WidgetMode.PLANET_FOCUS -> profile.focusedBody().name
            WidgetMode.STELLAR_OBJECTS -> profile.stellarObject.label
            WidgetMode.STAR_MAP -> profile.constellation.label
            else -> null
        }
        show(R.id.widget_focus_name, subject != null)
        if (subject != null) setTextViewText(R.id.widget_focus_name, subject)

        val showBattery = hud && size.canShowBattery && profile.showBattery
        val showMode = hud && size.tall && profile.showMode
        val showSpeed = hud && size.tall && profile.showSpeed
        val showMetrics = showBattery || showMode || showSpeed
        val eventLabel = nextAstronomyEvent.takeIf {
            hud && size.canShowAstronomyEvent && profile.showNextAstronomyEvent
        }
        val showHudPanel = showMetrics || eventLabel != null
        show(R.id.widget_hud, showHudPanel)
        if (showHudPanel) {
            show(R.id.widget_hud_top_space, !bottom)
            show(R.id.widget_hud_bottom_space, bottom)
            show(R.id.widget_hud_metrics, showMetrics)
            show(R.id.widget_battery_panel, showBattery)
            show(R.id.widget_mode_text, showMode)
            show(R.id.widget_speed_text, showSpeed)
            show(R.id.widget_next_astronomy_event, eventLabel != null)
            if (eventLabel != null) {
                setTextViewText(R.id.widget_next_astronomy_event, eventLabel)
            }
            if (showBattery) {
                setTextViewText(
                    R.id.widget_battery_text,
                    if (battery == null) "電池 —" else {
                        val chargeText = when (battery.charge) {
                            WidgetCharge.CHARGING -> " 充電中"
                            WidgetCharge.FULL -> " 満充電"
                            WidgetCharge.OTHER -> ""
                        }
                        val label = if (size.narrow) "" else "電池 "
                        "$label${battery.percent}%$chargeText"
                    }
                )
                show(R.id.widget_battery_gauge, battery != null)
                if (battery != null) setProgressBar(R.id.widget_battery_gauge, 100, battery.percent, false)
            }
            if (showMode) {
                val label = if (size.narrow) "宇宙船HUD" else "モード 宇宙船HUD"
                setTextViewText(R.id.widget_mode_text, label)
            }
            if (showSpeed) {
                val speed = settings?.timeline?.speed
                val label = if (size.narrow) "" else "速度 "
                val value = when {
                    musicActive -> "可変"
                    settings?.timeline?.paused == true -> "停止中"
                    speed != null -> "${speed}倍"
                    else -> "—"
                }
                setTextViewText(R.id.widget_speed_text, "$label$value")
            }
        }
    }

    private fun RemoteViews.show(id: Int, visible: Boolean) {
        setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)
    }

    private fun widgetClick(id: Int): PendingIntent = PendingIntent.getActivity(
        context, id, Intent(context, MainActivity::class.java)
            .setAction("com.pocketcosmos.app.OPEN_WIDGET")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun readBattery(): WidgetBattery? {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return widgetBattery(level, scale, status)
    }

    private fun readNextAstronomyEvent(settings: CosmosSettings, wall: Long): String? {
        val now = Instant.ofEpochMilli(wall)
        val zone = ZoneId.systemDefault()
        val data = AstronomyRepository.load(context)
        val event = data.next(settings.observationRegion, now) ?: return null
        val label = astronomyEventLabel(event.title, event.daysUntil(now, zone))
        return if (data.isStale(now)) "旧データ  $label" else label
    }

    private fun layoutOf(id: Int, profile: WidgetConfig): Layout {
        val options = manager.getAppWidgetOptions(id)
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 100)
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight)
        val fontScale = context.resources.configuration.fontScale
        return Layout(
            widgetViewSize(minWidth, maxHeight, fontScale, profile),
            widgetViewSize(maxWidth, minHeight, fontScale, profile),
            profile
        )
    }
}

internal fun astronomyEventLabel(title: String, daysUntil: Long): String =
    if (daysUntil == 0L) "今日　$title" else "あと${daysUntil}日　$title"

private fun WidgetConfig.focusedBody() = CelestialCatalog.find(focusId) ?: CelestialCatalog.sun

private class WidgetScene(size: SceneSize, private val profile: WidgetConfig, live: Boolean) {
    data class Frame(val bitmap: Bitmap, val unscaled: Bitmap, val changed: Boolean)

    private val focus = if (profile.mode == WidgetMode.PLANET_FOCUS) {
        FocusScene(size, starDensity = profile.starDensity.multiplier)
    } else {
        null
    }
    private val stellar = if (profile.mode == WidgetMode.STELLAR_OBJECTS) {
        StellarScene(size, starDensity = profile.starDensity.multiplier)
    } else {
        null
    }
    private val sky = if (profile.mode == WidgetMode.STAR_MAP) {
        ConstellationScene(size, starDensity = profile.starDensity.multiplier)
    } else {
        null
    }
    private val solar = if (focus == null && stellar == null && sky == null) {
        SolarScene(
            size,
            widget = true,
            starDensity = profile.starDensity.multiplier,
            showPlanets = profile.showPlanets
        )
    } else {
        null
    }
    // The complete scene is opaque. A 16-bit live frame keeps the 2× pixel artwork at half the size.
    private val bitmap = Bitmap.createBitmap(
        size.width * 2, size.height * 2,
        if (live) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
    )
    private val canvas = Canvas(bitmap)
    private val bounds = Rect(0, 0, bitmap.width, bitmap.height)
    private val paint = Paint().apply { isFilterBitmap = false }
    private var lastPositions: List<Pair<Int, Int>>? = null
    private var lastEvent: CosmicEventFrame? = null
    private lateinit var unscaled: Bitmap

    fun frame(time: OrbitTime, wall: Long, event: CosmicEventFrame?): Frame {
        val seconds = wall / 1000.0
        val subject = when {
            focus != null -> focus.render(profile.focusedBody(), seconds, 1f)
            stellar != null -> stellar.render(profile.stellarObject, seconds)
            sky != null -> sky.render(
                profile.constellation, seconds, profile.showConstellationLines, profile.showStarNames
            )
            else -> null
        }
        if (subject != null) {
            unscaled = subject
            canvas.drawBitmap(unscaled, null, bounds, paint)
            return Frame(bitmap, unscaled, changed = true)
        }
        val solar = checkNotNull(solar)
        val positions = solar.positions(time)
        val changed = lastPositions != positions || lastEvent != event
        if (changed) {
            unscaled = solar.render(positions, event = event)
            canvas.drawBitmap(unscaled, null, bounds, paint)
            lastPositions = positions
            lastEvent = event
        }
        return Frame(bitmap, unscaled, changed)
    }
}
