package com.pocketcosmos.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun liveSettingsObservationRecoversAfterTemporaryReadError() = runTest {
        var attempts = 0
        val settings = CosmosSettings(Timeline(0), externalMusicEnabled = true)
        val observed = flow {
            if (++attempts == 1) throw IOException("temporary read failure")
            emit(settings)
        }.retrySettingsRead().first()

        assertEquals(2, attempts)
        assertEquals(settings, observed)
    }

    @Test fun persistsSettingsAndKeepsTimeWhileClosed() = runTest {
        val file = folder.root.resolve("cosmos.preferences_pb")
        val dispatcher = StandardTestDispatcher(testScheduler)
        val firstJob = SupervisorJob()
        val nextJob = SupervisorJob()
        var now = 10_000L
        try {
            val original = SettingsStore(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + firstJob)) { file }
            ) { now }
            original.initialize()
            assertEquals(10_000, original.settings.first().timeline.speed)
            assertEquals(30, original.settings.first().intervalMinutes)
            assertEquals(EventFrequency.OFF, original.settings.first().eventFrequency)
            assertEquals(ObservationRegion.JAPAN, original.settings.first().observationRegion)
            assertEquals(false, original.settings.first().astronomyNotificationsEnabled)
            assertEquals(false, original.settings.first().externalMusicEnabled)
            now += 2_000L
            original.setSpeed(1_000)
            original.setInterval(360)
            original.setExternalMusicEnabled(true)
            original.setEventFrequency(EventFrequency.HIGH)
            original.setObservationRegion(ObservationRegion.EUROPE)
            original.setAstronomyNotifications(true)
            original.recordAstronomyAlerts(setOf("past", "current"), setOf("current"))
            original.saveMusicOffset(5_000_000.0)
            original.saveMusicOffset(4_000_000.0)
            val saved = original.settings.first()
            firstJob.cancelAndJoin()

            now += 60_000L
            val reopened = SettingsStore(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + nextJob)) { file }
            ) { now }
            reopened.initialize()
            val restored = reopened.settings.first()
            assertEquals(saved, restored)
            assertEquals(360, restored.intervalMinutes)
            assertEquals(true, restored.externalMusicEnabled)
            assertEquals(EventFrequency.HIGH, restored.eventFrequency)
            assertEquals(ObservationRegion.EUROPE, restored.observationRegion)
            assertEquals(true, restored.astronomyNotificationsEnabled)
            assertEquals(setOf("current"), reopened.notifiedAstronomyIds())
            assertEquals(1000, restored.timeline.speed)
            assertEquals(80_000_000.0, restored.timeline.at(now), 0.0)
            assertEquals(OrbitTime(80_000_000.0, 5_000_000.0), restored.orbitTime(now, 5_000_000.0))
        } finally {
            firstJob.cancelAndJoin()
            nextJob.cancelAndJoin()
        }
    }
}
