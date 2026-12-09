package com.pocketcosmos.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen

internal const val SETTINGS_RETRY_MS = 1_000L

internal fun <T> Flow<T>.retrySettingsRead(): Flow<T> = retryWhen { error, _ ->
    if (error !is IOException) return@retryWhen false
    delay(SETTINGS_RETRY_MS)
    true
}

internal val Context.cosmosDataStore by preferencesDataStore("pocket_cosmos")
internal fun Context.cosmosSettings() = SettingsStore(applicationContext.cosmosDataStore)
internal data class CosmosSettings(
    val timeline: Timeline,
    val intervalMinutes: Int = 30,
    val musicMillis: Double = 0.0,
    val externalMusicEnabled: Boolean = false,
    val eventFrequency: EventFrequency = EventFrequency.OFF,
    val observationRegion: ObservationRegion = ObservationRegion.JAPAN,
    val astronomyNotificationsEnabled: Boolean = false
) {
    fun orbitTime(wallMillis: Long, liveMusicOffset: Double): OrbitTime =
        OrbitTime(timeline.at(wallMillis), maxOf(musicMillis, liveMusicOffset))
}

internal class SettingsStore(
    private val store: DataStore<Preferences>,
    private val now: () -> Long = System::currentTimeMillis
) {
    private object Keys {
        val wall = longPreferencesKey("wall_ms")
        val simulated = doublePreferencesKey("simulation_ms")
        val speed = intPreferencesKey("speed")
        val paused = booleanPreferencesKey("paused")
        val interval = intPreferencesKey("interval_minutes")
        val music = doublePreferencesKey("music_ms")
        val externalMusic = booleanPreferencesKey("external_music")
        val eventFrequency = stringPreferencesKey("fictional_event_frequency")
        val observationRegion = stringPreferencesKey("astronomy_observation_region")
        val astronomyNotifications = booleanPreferencesKey("astronomy_notifications_enabled")
        val notifiedEvents = stringSetPreferencesKey("astronomy_notified_events")
    }

    val settings = store.data.map(::decode)

    suspend fun initialize() {
        store.edit { if (it[Keys.wall] == null) it[Keys.wall] = now() }
    }

    suspend fun setSpeed(speed: Int) {
        require(speed in SPEEDS)
        changeTimeline { it.rebase(now(), speed = speed) }
    }

    suspend fun togglePaused() = changeTimeline { it.rebase(now(), paused = !it.paused) }

    suspend fun setInterval(minutes: Int) {
        require(minutes in INTERVALS)
        store.edit {
            if (it[Keys.wall] == null) it[Keys.wall] = now()
            it[Keys.interval] = minutes
        }
    }

    suspend fun saveMusicOffset(millis: Double) {
        store.edit {
            if (millis > (it[Keys.music] ?: 0.0)) it[Keys.music] = millis
        }
    }

    suspend fun setExternalMusicEnabled(enabled: Boolean) {
        store.edit { it[Keys.externalMusic] = enabled }
    }

    suspend fun setEventFrequency(frequency: EventFrequency) {
        store.edit { it[Keys.eventFrequency] = frequency.name }
    }

    suspend fun setObservationRegion(region: ObservationRegion) {
        store.edit { it[Keys.observationRegion] = region.name }
    }

    suspend fun setAstronomyNotifications(enabled: Boolean) {
        store.edit { it[Keys.astronomyNotifications] = enabled }
    }

    suspend fun notifiedAstronomyIds(): Set<String> = store.data.first()[Keys.notifiedEvents].orEmpty()

    suspend fun recordAstronomyAlerts(events: Set<String>, knownIds: Set<String>) {
        store.edit {
            it[Keys.notifiedEvents] = (it[Keys.notifiedEvents].orEmpty() + events).intersect(knownIds)
        }
    }

    private suspend fun changeTimeline(change: (Timeline) -> Timeline) {
        store.edit {
            val timeline = change(decode(it).timeline)
            it[Keys.wall] = timeline.wallMillis
            it[Keys.simulated] = timeline.simulatedMillis
            it[Keys.speed] = timeline.speed
            it[Keys.paused] = timeline.paused
        }
    }

    private fun decode(prefs: Preferences) = CosmosSettings(
        Timeline(
            prefs[Keys.wall] ?: now(),
            prefs[Keys.simulated] ?: 0.0,
            prefs[Keys.speed]?.takeIf { it in SPEEDS } ?: 10_000,
            prefs[Keys.paused] ?: false
        ),
        prefs[Keys.interval]?.takeIf { it in INTERVALS } ?: 30,
        prefs[Keys.music] ?: 0.0,
        prefs[Keys.externalMusic] ?: false,
        EventFrequency.entries.firstOrNull { it.name == prefs[Keys.eventFrequency] } ?: EventFrequency.OFF,
        ObservationRegion.entries.firstOrNull { it.name == prefs[Keys.observationRegion] } ?: ObservationRegion.JAPAN,
        prefs[Keys.astronomyNotifications] ?: false
    )
}
