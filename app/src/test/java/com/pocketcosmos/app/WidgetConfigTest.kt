package com.pocketcosmos.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WidgetConfigTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun preservesIndependentWidgetConfigsAndSharedSettingsWhenReopened() = runTest {
        val file = folder.root.resolve("cosmos.preferences_pb")
        val firstJob = SupervisorJob()
        val reopenedJob = SupervisorJob()
        val dispatcher = StandardTestDispatcher(testScheduler)
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + firstJob)) { file }
            val widgets = WidgetConfigStore(store)
            val shared = SettingsStore(store) { 1_000L }
            shared.setInterval(360)
            shared.setSpeed(100_000)
            shared.setExternalMusicEnabled(true)
            assertEquals(emptyMap<Int, WidgetConfig>(), widgets.configs.first())

            val focus = WidgetConfig(
                mode = WidgetMode.PLANET_FOCUS,
                focusId = "moon",
                clockPosition = ClockPosition.BOTTOM_RIGHT,
                clockColor = ClockColor.PINK,
                clockSize = ClockSize.LARGE,
                showDate = false,
                showPlanets = false,
                showBattery = false,
                showMode = false,
                showSpeed = false,
                starDensity = StarDensity.HIGH
            )
            val hud = WidgetConfig(
                mode = WidgetMode.SPACESHIP_HUD,
                starDensity = StarDensity.LOW,
                showNextAstronomyEvent = false
            )
            val stellar = WidgetConfig(mode = WidgetMode.STELLAR_OBJECTS, stellarObject = StellarObject.PULSAR)
            val sky = WidgetConfig(
                mode = WidgetMode.STAR_MAP,
                constellation = Constellation.CASSIOPEIA,
                showConstellationLines = false,
                showStarNames = true
            )
            widgets.save(17, focus)
            widgets.save(29, hud)
            widgets.save(38, stellar)
            widgets.save(40, sky)
            firstJob.cancelAndJoin()

            val reopened = PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + reopenedJob)) { file }
            assertEquals(
                mapOf(17 to focus, 29 to hud, 38 to stellar, 40 to sky),
                WidgetConfigStore(reopened).configs.first()
            )
            val settings = SettingsStore(reopened) { 1_000L }.settings.first()
            assertEquals(360, settings.intervalMinutes)
            assertEquals(100_000, settings.timeline.speed)
            assertEquals(true, settings.externalMusicEnabled)
        } finally {
            firstJob.cancelAndJoin()
            reopenedJob.cancelAndJoin()
        }
    }

    @Test fun appliesIndependentEditsToTheLatestConfiguration() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            folder.root.resolve("cosmos.preferences_pb")
        }
        val widgets = WidgetConfigStore(store)
        awaitAll(
            async { widgets.update(5) { it.copy(clockColor = ClockColor.CYAN) } },
            async { widgets.update(5) { it.copy(showDate = false) } }
        )
        assertEquals(
            mapOf(5 to WidgetConfig(clockColor = ClockColor.CYAN, showDate = false)),
            widgets.configs.first()
        )
    }

    @Test fun restoresOverlappingIdsAndRemovesOnlyDeletedWidgets() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            folder.root.resolve("cosmos.preferences_pb")
        }
        val widgets = WidgetConfigStore(store)
        val focus = WidgetConfig(mode = WidgetMode.PLANET_FOCUS, focusId = "mars")
        val hud = WidgetConfig(mode = WidgetMode.SPACESHIP_HUD)
        val solar = WidgetConfig(clockPosition = ClockPosition.TOP_RIGHT)
        widgets.save(7, focus)
        widgets.save(9, hud)
        widgets.save(22, solar)

        repeat(2) {
            widgets.restore(intArrayOf(7, 9, 80), intArrayOf(9, 10, 81), workId = "restore-job")
        }
        assertEquals(mapOf(9 to focus, 10 to hud, 22 to solar), widgets.configs.first())

        widgets.remove(intArrayOf(9, 81))
        assertEquals(mapOf(10 to hud, 22 to solar), widgets.configs.first())
    }

    @Test fun fallsBackToDefaultsForMissingAndUnknownValues() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            folder.root.resolve("cosmos.preferences_pb")
        }
        store.edit {
            it[stringPreferencesKey("widget_config_403_mode")] = "UNRECOGNIZED_MODE"
            it[stringPreferencesKey("widget_config_403_focus")] = ""
            it[stringPreferencesKey("widget_config_404_mode")] = "PLANET_FOCUS"
            it[stringPreferencesKey("widget_config_404_focus")] = "venus"
            it[stringPreferencesKey("widget_config_405_mode")] = "STELLAR_OBJECTS"
            it[stringPreferencesKey("widget_config_405_stellar_object")] = "UNRECOGNIZED_STELLAR_OBJECT"
            it[stringPreferencesKey("widget_config_406_mode")] = "STAR_MAP"
            it[stringPreferencesKey("widget_config_406_constellation")] = "UNRECOGNIZED_CONSTELLATION"
        }
        assertEquals(
            mapOf(
                403 to WidgetConfig(),
                404 to WidgetConfig(mode = WidgetMode.PLANET_FOCUS, focusId = "venus"),
                405 to WidgetConfig(mode = WidgetMode.STELLAR_OBJECTS, stellarObject = StellarObject.BLACK_HOLE),
                406 to WidgetConfig(mode = WidgetMode.STAR_MAP, constellation = Constellation.ORION)
            ),
            WidgetConfigStore(store).configs.first()
        )
    }
}
