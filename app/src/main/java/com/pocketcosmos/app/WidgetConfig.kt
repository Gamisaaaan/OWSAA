package com.pocketcosmos.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal enum class WidgetMode(val label: String) {
    SOLAR_SYSTEM("太陽系"),
    PLANET_FOCUS("惑星フォーカス"),
    SPACESHIP_HUD("宇宙船HUD"),
    STELLAR_OBJECTS("恒星・ブラックホール"),
    STAR_MAP("星座マップ")
}

internal enum class ClockPosition(val label: String) {
    TOP_LEFT("左上"),
    TOP_RIGHT("右上"),
    BOTTOM_LEFT("左下"),
    BOTTOM_RIGHT("右下")
}

internal enum class ClockColor(val label: String, val color: Int, val dateColor: Int) {
    WARM_WHITE("クリーム", 0xFFFFF3C7.toInt(), 0xFFC4D4FF.toInt()),
    WHITE("ホワイト", 0xFFF0F5FF.toInt(), 0xFFDCE6FF.toInt()),
    CYAN("シアン", 0xFF9FF6FF.toInt(), 0xFFB8EAFF.toInt()),
    GREEN("グリーン", 0xFF9AF8B7.toInt(), 0xFFBEECCB.toInt()),
    PINK("ピンク", 0xFFFFB3DD.toInt(), 0xFFF7D1F2.toInt())
}

internal enum class ClockSize(val label: String, val timeSp: Float, val dateSp: Float) {
    SMALL("小", 18f, 10f),
    MEDIUM("標準", 22f, 12f),
    LARGE("大", 30f, 15f)
}

internal enum class StarDensity(val label: String, val multiplier: Float) {
    LOW("少なめ", 0.45f),
    NORMAL("標準", 1f),
    HIGH("多め", 1.8f)
}

internal data class WidgetConfig(
    val mode: WidgetMode = WidgetMode.SOLAR_SYSTEM,
    val focusId: String = "earth",
    val clockPosition: ClockPosition = ClockPosition.TOP_LEFT,
    val clockColor: ClockColor = ClockColor.WARM_WHITE,
    val clockSize: ClockSize = ClockSize.MEDIUM,
    val showDate: Boolean = true,
    val showPlanets: Boolean = true,
    val showBattery: Boolean = true,
    val showMode: Boolean = true,
    val showSpeed: Boolean = true,
    val starDensity: StarDensity = StarDensity.NORMAL,
    val stellarObject: StellarObject = StellarObject.BLACK_HOLE,
    val constellation: Constellation = Constellation.ORION,
    val showConstellationLines: Boolean = true,
    val showStarNames: Boolean = false,
    val showNextAstronomyEvent: Boolean = true
)

internal fun Context.widgetConfigs() = WidgetConfigStore(applicationContext.cosmosDataStore)

internal class WidgetConfigStore(private val store: DataStore<Preferences>) {
    val configs: Flow<Map<Int, WidgetConfig>> = store.data.map { preferences ->
        preferences.widgetIds().associateWith { WidgetFields(it).read(preferences) }
    }.distinctUntilChanged()

    suspend fun save(id: Int, config: WidgetConfig) = update(id) { config }

    suspend fun update(id: Int, transform: (WidgetConfig) -> WidgetConfig) {
        require(id > 0)
        store.edit { preferences ->
            val fields = WidgetFields(id)
            fields.write(preferences, transform(fields.read(preferences)))
        }
    }

    suspend fun remove(ids: IntArray) {
        if (ids.isEmpty()) return
        store.edit { it.removeWidgets(ids.toSet()) }
    }

    suspend fun restore(oldIds: IntArray, newIds: IntArray, workId: String? = null) {
        val destinations = oldIds.zip(newIds)
            .filter { (oldId, newId) -> oldId > 0 && newId > 0 && oldId != newId }
            .toMap()
        if (destinations.isEmpty()) return
        store.edit { preferences ->
            if (workId != null && preferences[restoreReceipt] == workId) return@edit
            val existing = preferences.widgetIds()
            // Snapshot every source before changing any keys. A restored ID can also be a source ID.
            val sources = destinations.keys.filter { it in existing }
                .associateWith { WidgetFields(it).read(preferences) }
            preferences.removeWidgets(sources.keys)
            for ((oldId, config) in sources) {
                WidgetFields(destinations.getValue(oldId)).write(preferences, config)
            }
            if (workId != null) preferences[restoreReceipt] = workId
        }
    }
}

private const val WIDGET_KEY_PREFIX = "widget_config_"
private val restoreReceipt = stringPreferencesKey("widget_last_restore_work")
private val defaultWidget = WidgetConfig()

private fun Preferences.Key<*>.widgetId(): Int? =
    name.takeIf { it.startsWith(WIDGET_KEY_PREFIX) }
        ?.removePrefix(WIDGET_KEY_PREFIX)
        ?.substringBefore('_')
        ?.toIntOrNull()
        ?.takeIf { it > 0 }

private fun Preferences.widgetIds(): Set<Int> = asMap().keys.mapNotNull { it.widgetId() }.toSet()

private fun MutablePreferences.removeWidgets(ids: Set<Int>) {
    asMap().keys.filter { key -> key.widgetId()?.let(ids::contains) == true }
        .forEach { remove(it) }
}

private class WidgetFields(id: Int) {
    private val prefix = "$WIDGET_KEY_PREFIX${id}_"
    private val mode = stringPreferencesKey("${prefix}mode")
    private val focus = stringPreferencesKey("${prefix}focus")
    private val position = stringPreferencesKey("${prefix}clock_position")
    private val color = stringPreferencesKey("${prefix}clock_color")
    private val size = stringPreferencesKey("${prefix}clock_size")
    private val date = booleanPreferencesKey("${prefix}show_date")
    private val planets = booleanPreferencesKey("${prefix}show_planets")
    private val battery = booleanPreferencesKey("${prefix}show_battery")
    private val showMode = booleanPreferencesKey("${prefix}show_mode")
    private val speed = booleanPreferencesKey("${prefix}show_speed")
    private val stars = stringPreferencesKey("${prefix}star_density")
    private val stellar = stringPreferencesKey("${prefix}stellar_object")
    private val constellation = stringPreferencesKey("${prefix}constellation")
    private val lines = booleanPreferencesKey("${prefix}show_constellation_lines")
    private val names = booleanPreferencesKey("${prefix}show_star_names")
    private val nextEvent = booleanPreferencesKey("${prefix}show_next_astronomy_event")

    fun read(preferences: Preferences): WidgetConfig = WidgetConfig(
        mode = enumOrDefault(preferences[mode], defaultWidget.mode),
        focusId = preferences[focus]?.takeIf(String::isNotBlank) ?: defaultWidget.focusId,
        clockPosition = enumOrDefault(preferences[position], defaultWidget.clockPosition),
        clockColor = enumOrDefault(preferences[color], defaultWidget.clockColor),
        clockSize = enumOrDefault(preferences[size], defaultWidget.clockSize),
        showDate = preferences[date] ?: defaultWidget.showDate,
        showPlanets = preferences[planets] ?: defaultWidget.showPlanets,
        showBattery = preferences[battery] ?: defaultWidget.showBattery,
        showMode = preferences[showMode] ?: defaultWidget.showMode,
        showSpeed = preferences[speed] ?: defaultWidget.showSpeed,
        starDensity = enumOrDefault(preferences[stars], defaultWidget.starDensity),
        stellarObject = enumOrDefault(preferences[stellar], defaultWidget.stellarObject),
        constellation = enumOrDefault(preferences[constellation], defaultWidget.constellation),
        showConstellationLines = preferences[lines] ?: defaultWidget.showConstellationLines,
        showStarNames = preferences[names] ?: defaultWidget.showStarNames,
        showNextAstronomyEvent = preferences[nextEvent] ?: defaultWidget.showNextAstronomyEvent
    )

    fun write(preferences: MutablePreferences, config: WidgetConfig) {
        preferences[mode] = config.mode.name
        preferences[focus] = config.focusId
        preferences[position] = config.clockPosition.name
        preferences[color] = config.clockColor.name
        preferences[size] = config.clockSize.name
        preferences[date] = config.showDate
        preferences[planets] = config.showPlanets
        preferences[battery] = config.showBattery
        preferences[showMode] = config.showMode
        preferences[speed] = config.showSpeed
        preferences[stars] = config.starDensity.name
        preferences[stellar] = config.stellarObject.name
        preferences[constellation] = config.constellation.name
        preferences[lines] = config.showConstellationLines
        preferences[names] = config.showStarNames
        preferences[nextEvent] = config.showNextAstronomyEvent
    }
}

private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: default
