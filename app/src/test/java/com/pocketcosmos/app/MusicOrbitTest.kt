package com.pocketcosmos.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class MusicOrbitTest {
    @Test fun strongerBeatsIncreaseTheOrbitRate() {
        assertTrue(musicOrbitRate(0f) > SPEEDS.max())
        assertTrue(musicOrbitRate(.8f) > musicOrbitRate(.2f))
        assertEquals(musicOrbitRate(1f), musicOrbitRate(2f), 0.0)
    }

    @Test fun changingRateAndStoppingPreserveThePhase() {
        val start = MusicOrbitSnapshot().withRate(1_000, musicOrbitRate(.2f))
        val faster = start.withRate(1_250, musicOrbitRate(.8f))
        val stopped = faster.stopped(1_500)

        assertEquals(start.offsetAt(1_250), faster.offsetAt(1_250), 0.0)
        assertTrue(faster.offsetAt(1_500) > start.offsetAt(1_500))
        assertFalse(stopped.active)
        assertEquals(faster.offsetAt(1_500), stopped.offsetAt(5_000), 0.0)
    }

    @Test fun savedOffsetAndLiveOffsetAreNeverAddedTogether() {
        val paused = Timeline(1_000, simulatedMillis = 100.0, paused = true)
        val settings = CosmosSettings(paused, musicMillis = 20.0)

        assertEquals(OrbitTime(100.0, 20.0), settings.orbitTime(2_000, 10.0))
        assertEquals(OrbitTime(100.0, 30.0), settings.orbitTime(2_000, 30.0))
        assertEquals(OrbitTime(100.0, 30.0), settings.copy(musicMillis = 30.0).orbitTime(3_000, 30.0))
    }

    @Test fun outerPlanetsAlsoMoveVisiblyDuringMusic() {
        val planet = Planet.NEPTUNE
        val start = OrbitTime(0.0, 0.0).angleFor(planet)
        val afterSecond = OrbitTime(0.0, musicOrbitRate(0f) * 1_000).angleFor(planet)
        val degrees = (afterSecond - start) * 180 / PI
        assertTrue(degrees > 10)
    }
}
