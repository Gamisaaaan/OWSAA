package com.pocketcosmos.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CosmicEventsTest {
    private val slotMillis = 2 * 60 * 1_000L

    @Test fun offProducesNoEventInEitherRenderer() {
        for (time in listOf(Long.MIN_VALUE, -1L, 0L, 16 * slotMillis, Long.MAX_VALUE)) {
            assertNull(cosmicEventAt(time, EventFrequency.OFF, animated = false))
            assertNull(cosmicEventAt(time, EventFrequency.OFF, animated = true))
        }
    }

    @Test fun frequenciesAreNestedAndEveryEffectIsScheduled() {
        val kinds = mutableSetOf<CosmicEventKind>()
        var lowCount = 0
        var normalCount = 0
        var highCount = 0
        for (slot in -360..360) {
            val time = slot * slotMillis
            val low = cosmicEventAt(time, EventFrequency.LOW, animated = false)
            val normal = cosmicEventAt(time, EventFrequency.NORMAL, animated = false)
            val high = cosmicEventAt(time, EventFrequency.HIGH, animated = false)
            if (low != null) {
                lowCount++
                assertEquals(low, normal)
            }
            if (normal != null) {
                normalCount++
                assertEquals(normal, high)
            }
            if (high != null) {
                highCount++
                kinds += high.kind
            }
        }
        assertTrue(lowCount in 1 until normalCount)
        assertTrue(normalCount < highCount)
        assertEquals(CosmicEventKind.entries.toSet(), kinds)
    }

    @Test fun widgetSnapshotIsVisibleAndStableForTheWholeUtcSlot() {
        val slot = eligibleSlot()
        val snapshot = requireNotNull(cosmicEventAt(slot, EventFrequency.HIGH, animated = false))
        assertTrue(snapshot.progress in 0.34f..0.66f)
        assertEquals(snapshot, cosmicEventAt(slot + 33_000L, EventFrequency.HIGH, animated = false))
        assertEquals(snapshot, cosmicEventAt(slot + slotMillis - 1, EventFrequency.HIGH, animated = false))
    }

    @Test fun animatedEffectAdvancesAndThenRestsWithinTheSameSlot() {
        val slot = eligibleSlot()
        val first = requireNotNull(cosmicEventAt(slot, EventFrequency.HIGH, animated = true))
        val halfTime = slot + first.kind.durationMillis / 2
        val middle = requireNotNull(cosmicEventAt(halfTime, EventFrequency.HIGH, animated = true))
        val snapshot = requireNotNull(cosmicEventAt(halfTime, EventFrequency.HIGH, animated = false))
        assertEquals(first.kind, middle.kind)
        assertEquals(first.seed, middle.seed)
        assertEquals(snapshot.kind, middle.kind)
        assertEquals(snapshot.seed, middle.seed)
        assertEquals(.5f, middle.progress, 0f)
        assertNotEquals(first.progress, middle.progress)
        assertNull(cosmicEventAt(slot + first.kind.durationMillis, EventFrequency.HIGH, animated = true))
    }

    private fun eligibleSlot() = (1..50).map { it * slotMillis }.first {
        cosmicEventAt(it, EventFrequency.HIGH, animated = false) != null
    }
}
