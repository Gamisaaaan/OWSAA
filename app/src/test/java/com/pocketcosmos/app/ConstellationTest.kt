package com.pocketcosmos.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConstellationTest {
    @Test fun catalogHasTheEightRequestedConstellationsAndJapaneseSeasons() {
        val seasons = mapOf(
            Constellation.ORION to SkySeason.WINTER,
            Constellation.URSA_MAJOR to SkySeason.SPRING,
            Constellation.URSA_MINOR to SkySeason.YEAR_ROUND,
            Constellation.CASSIOPEIA to SkySeason.AUTUMN,
            Constellation.CYGNUS to SkySeason.SUMMER,
            Constellation.LYRA to SkySeason.SUMMER,
            Constellation.SCORPIUS to SkySeason.SUMMER,
            Constellation.LEO to SkySeason.SPRING
        )
        assertEquals(seasons, Constellation.entries.associateWith { it.season })
        assertEquals(8, Constellation.entries.map { it.label }.toSet().size)
        assertTrue(Constellation.entries.all { it.label.isNotBlank() && it.description.isNotBlank() })
    }

    @Test fun everyDiagramHasUniqueNamedStarsAndNormalizedPositions() {
        for (constellation in Constellation.entries) {
            val stars = constellation.stars
            assertTrue(constellation.name, stars.size >= 5)
            assertEquals(constellation.name, stars.size, stars.map { it.id }.toSet().size)
            assertEquals(constellation.name, stars.size, stars.map { it.name }.toSet().size)
            assertEquals(constellation.name, stars.size, stars.map { it.x to it.y }.toSet().size)
            assertTrue(constellation.name, stars.all {
                it.id.isNotBlank() && it.name.isNotBlank() && it.x in 0f..1f && it.y in 0f..1f
            })
        }
    }

    @Test fun linesReferenceKnownStarsAndFormAConnectedNonDuplicatedDiagram() {
        for (constellation in Constellation.entries) {
            val known = constellation.stars.map { it.id }.toSet()
            val edges = mutableSetOf<Set<String>>()
            for ((from, to) in constellation.lines) {
                assertTrue("${constellation.name}: unknown endpoint", from in known && to in known)
                assertFalse("${constellation.name}: line connects star to itself", from == to)
                assertTrue("${constellation.name}: duplicate line", edges.add(setOf(from, to)))
            }
            val visited = mutableSetOf<String>()
            val pending = ArrayDeque(listOf(constellation.stars.first().id))
            while (pending.isNotEmpty()) {
                val star = pending.removeFirst()
                if (visited.add(star)) {
                    for ((from, to) in constellation.lines) {
                        if (from == star) pending.addLast(to)
                        else if (to == star) pending.addLast(from)
                    }
                }
            }
            assertEquals("${constellation.name}: disconnected star", known, visited)
        }
    }

    @Test fun wellKnownPatternsRetainTheirCharacteristicStarsAndLines() {
        val orion = Constellation.ORION.lines
        assertTrue(ConstellationLine("alnitak", "alnilam") in orion)
        assertTrue(ConstellationLine("alnilam", "mintaka") in orion)
        assertEquals(7, Constellation.URSA_MAJOR.stars.size)
        assertEquals("北極星", Constellation.URSA_MINOR.stars.first().name)
        assertEquals(4, Constellation.CASSIOPEIA.lines.size)
        assertEquals(4, Constellation.CYGNUS.lines.count { "sadr" == it.from || "sadr" == it.to })
    }
}
