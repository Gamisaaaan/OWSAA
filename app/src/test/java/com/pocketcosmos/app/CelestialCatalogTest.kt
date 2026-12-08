package com.pocketcosmos.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CelestialCatalogTest {
    @Test fun focusCatalogResolvesTheSunEightPlanetsAndTwelveMoons() {
        val expectedMoons = mapOf(
            Planet.EARTH to setOf("moon"),
            Planet.MARS to setOf("phobos", "deimos"),
            Planet.JUPITER to setOf("io", "europa", "ganymede", "callisto"),
            Planet.SATURN to setOf("titan", "enceladus"),
            Planet.URANUS to setOf("titania", "oberon"),
            Planet.NEPTUNE to setOf("triton")
        )
        val bodies = CelestialCatalog.bodies
        assertEquals(21, bodies.size)
        assertEquals(21, bodies.map { it.id }.toSet().size)
        assertEquals(CelestialCatalog.sun, CelestialCatalog.find("sun"))
        Planet.entries.forEach { planet ->
            val body = CelestialCatalog.forPlanet(planet)
            assertEquals(planet, body.planet)
            assertEquals(expectedMoons[planet].orEmpty(), CelestialCatalog.moonsOf(body).map { it.id }.toSet())
        }
        bodies.forEach {
            assertEquals(it, CelestialCatalog.find(it.id))
            if (it.isMoon) assertNotNull(it.parentId?.let(CelestialCatalog::find))
            assertTrue(listOf(it.diameterKm, it.mass, it.orbitalPeriod, it.rotationPeriod).all(String::isNotBlank))
        }
    }
}
