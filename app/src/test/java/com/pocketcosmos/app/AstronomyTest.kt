package com.pocketcosmos.app

import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AstronomyTest {
    @Test fun bundledCatalogLoadsOfflineWithDatesAndSourcesForEveryCategory() {
        val json = File("src/main/assets/astronomy_events.json").readText()
        val data = AstronomyRepository.parse(json)
        assertEquals(JSONObject(json).getJSONArray("events").length(), data.events.size)
        assertEquals(AstroEventType.entries.toSet(), data.events.map { it.type }.toSet())
        assertTrue(data.events.all { it.visibility.isNotBlank() && it.sourceUrl.startsWith("https://") })
        assertTrue(data.upcoming(ObservationRegion.JAPAN, Instant.parse("2026-12-09T00:00:00Z")).isNotEmpty())
    }

    @Test fun exactUtcEventUsesDeviceCalendarAcrossMidnightAndStopsAtTheActualInstant() {
        val event = event(time = LocalTime.of(16, 30))
        val tokyo = ZoneId.of("Asia/Tokyo")
        val now = Instant.parse("2027-01-02T14:00:00Z")
        assertEquals("2027/01/03 01:30（端末時刻）", event.dateLabel(tokyo))
        assertEquals(1L, event.daysUntil(now, tokyo))
        assertEquals(0L, event.daysUntil(now, ZoneOffset.UTC))
        assertTrue(event.isUpcoming(Instant.parse("2027-01-02T16:30:00Z")))
        assertFalse(event.isUpcoming(Instant.parse("2027-01-02T16:30:01Z")))
    }

    @Test fun dateOnlyEntryKeepsItsUtcDateAndAnObservationWindowRemainsVisibleThroughItsEnd() {
        val event = event(endDate = LocalDate.of(2027, 1, 4))
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertEquals("2027-01-02 〜 2027-01-04（UTC・時刻未収録）", event.dateLabel(tokyo))
        assertEquals(1L, event.daysUntil(Instant.parse("2027-01-01T22:00:00Z"), tokyo))
        assertTrue(event.isUpcoming(Instant.parse("2027-01-04T23:59:59Z")))
        assertFalse(event.isUpcoming(Instant.parse("2027-01-05T00:00:00Z")))
    }

    @Test fun manualRegionFiltersLocalEventsAndCatalogAgeUsesActualTime() {
        val updated = Instant.parse("2026-12-09T00:00:00Z")
        val japan = event()
        val europe = japan.copy(id = "europe", regions = setOf(ObservationRegion.EUROPE))
        val global = japan.copy(id = "global", date = japan.date.plusDays(1), regions = setOf(ObservationRegion.WORLD))
        val data = AstronomyData(updated, listOf(europe, global, japan))
        assertEquals(japan, data.next(ObservationRegion.JAPAN, updated))
        assertEquals(listOf(europe, global), data.upcoming(ObservationRegion.EUROPE, updated))
        assertEquals(3, data.upcoming(ObservationRegion.WORLD, updated).size)
        assertFalse(data.isStale(updated.plus(Duration.ofDays(89))))
        assertTrue(data.isStale(updated.plus(Duration.ofDays(90))))
        assertNull(data.next(ObservationRegion.JAPAN, Instant.parse("2027-01-04T00:00:00Z")))
    }

    @Test fun invalidDataDoesNotGenerateEvents() {
        assertEquals(AstronomyData(null, emptyList()), AstronomyRepository.parse("not JSON"))
        val json = """{"updatedAt":"2026-12-09T00:00:00Z","events":[{"date":"2027-02-31"}]}"""
        assertTrue(AstronomyRepository.parse(json).events.isEmpty())
    }

    private fun event(time: LocalTime? = null, endDate: LocalDate? = null) = AstronomyEvent(
        "example", "テスト用イベント", AstroEventType.LUNAR_ECLIPSE, LocalDate.of(2027, 1, 2),
        time, endDate, setOf(ObservationRegion.JAPAN), "日本", "晴天", "テストデータ",
        "例", "https://example.com"
    )
}
