package com.pocketcosmos.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.PI

class OrbitTest {
    @Test fun quarterOrbitAdvancesByRightAngle() {
        val planet = Planet.EARTH
        assertEquals(PI / 2, angle(planet, planet.periodMillis / 4) - angle(planet, 0.0), 1e-10)
    }

    @Test fun returnsToStartAfterFullOrbit() {
        Planet.entries.forEach { planet ->
            val start = CircularOrbit.position(angle(planet, 0.0))
            val end = CircularOrbit.position(angle(planet, planet.periodMillis))
            assertEquals(planet.name, start.x, end.x, 1e-10)
            assertEquals(planet.name, start.y, end.y, 1e-10)
        }
    }

    @Test fun speedChangePreservesPosition() {
        val original = Timeline(1_000)
        val changed = original.rebase(4_250, speed = 100_000)
        assertEquals(original.at(4_250), changed.at(4_250), 0.0)
        assertEquals(100_000_000.0, changed.at(5_250) - changed.at(4_250), 0.0)
    }

    @Test fun crossesMidnight() {
        val start = Instant.parse("2025-12-31T23:59:30Z").toEpochMilli()
        val end = Instant.parse("2026-01-01T00:00:30Z").toEpochMilli()
        assertEquals(60_000.0, Timeline(start, speed = 1).at(end), 0.0)
    }

    @Test fun pauseAndResumePreservePosition() {
        val running = Timeline(0, speed = 1000)
        val paused = running.rebase(1_000, paused = true)
        val resumed = paused.rebase(50_000, paused = false)
        assertEquals(running.at(1_000), paused.at(50_000), 0.0)
        assertEquals(paused.at(50_000), resumed.at(50_000), 0.0)
        assertEquals(paused.at(50_000) + 1_000_000, resumed.at(51_000), 0.0)
    }

    @Test fun widgetResizesToFitHeight() {
        val compact = SceneSize.widget(280, 124)
        val tall = SceneSize.widget(280, 190)
        assertEquals(compact.width, tall.width)
        assertTrue(tall.height > compact.height)
        assertEquals(SceneSize(240, 106), compact)
        assertEquals(SceneSize(240, 162), tall)
    }

    @Test fun extremeDimensionsAreBounded() {
        assertEquals(SceneSize(240, 240), SceneSize.widget(0, 0))
        assertEquals(SceneSize(240, 36), SceneSize.widget(320, 48))
        assertEquals(SceneSize(240, 32), SceneSize.widget(4000, 36))
        assertEquals(SceneSize(240, 240), SceneSize.widget(20, 4000))
    }
}
