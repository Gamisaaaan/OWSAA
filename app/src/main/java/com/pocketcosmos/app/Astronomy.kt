package com.pocketcosmos.app

import android.content.Context
import java.io.IOException
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import org.json.JSONException
import org.json.JSONObject

internal enum class AstroEventType(val label: String) {
    SOLAR_ECLIPSE("日食"), LUNAR_ECLIPSE("月食"), METEOR_PEAK("流星群"),
    PLANET_APPROACH("惑星の接近"), OPPOSITION("惑星の衝"), CONJUNCTION("惑星の合"), COMET("彗星")
}

internal enum class ObservationRegion(val label: String) {
    WORLD("すべての地域"), JAPAN("日本"), EAST_ASIA("東アジア"), EUROPE("ヨーロッパ"),
    AFRICA("アフリカ"), NORTH_AMERICA("北米"), SOUTH_AMERICA("南米"),
    OCEANIA("オセアニア"), OTHER("その他の地域")
}

internal data class AstronomyEvent(
    val id: String,
    val title: String,
    val type: AstroEventType,
    val date: LocalDate,
    val time: LocalTime?,
    val endDate: LocalDate?,
    val regions: Set<ObservationRegion>,
    val visibility: String,
    val conditions: String,
    val description: String,
    val sourceName: String,
    val sourceUrl: String
) {
    private val instant: Instant? get() = time?.let { date.atTime(it).toInstant(ZoneOffset.UTC) }

    fun sortsAt(): Instant = instant ?: date.atStartOfDay(ZoneOffset.UTC).toInstant()

    fun dateLabel(zone: ZoneId): String {
        val local = instant?.atZone(zone)?.let(formatter::format)
        return when {
            endDate != null && local != null -> "$local（端末時刻）〜 $endDate（UTC）"
            endDate != null -> "$date 〜 $endDate（UTC・時刻未収録）"
            local != null -> "$local（端末時刻）"
            else -> "${date}（UTCの日付・時刻未収録）"
        }
    }

    fun daysUntil(now: Instant, zone: ZoneId): Long {
        // A date-only entry has no instant to convert to the device time zone.
        val exact = instant
        val calendarZone = if (exact == null) ZoneOffset.UTC else zone
        val eventDay = exact?.atZone(zone)?.toLocalDate() ?: date
        return ChronoUnit.DAYS.between(now.atZone(calendarZone).toLocalDate(), eventDay).coerceAtLeast(0)
    }

    fun isUpcoming(now: Instant): Boolean {
        val eventEnd = endDate
        if (eventEnd != null) return !now.atZone(ZoneOffset.UTC).toLocalDate().isAfter(eventEnd)
        return instant?.let { !it.isBefore(now) } ?: !now.atZone(ZoneOffset.UTC).toLocalDate().isAfter(date)
    }

    fun isFor(region: ObservationRegion) =
        region == ObservationRegion.WORLD || ObservationRegion.WORLD in regions || region in regions

    private companion object {
        val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm", Locale.JAPAN)
    }
}

internal data class AstronomyData(val updatedAt: Instant?, val events: List<AstronomyEvent>) {
    fun isStale(now: Instant) = updatedAt?.let { !now.isBefore(it.plus(Duration.ofDays(90))) } ?: true

    fun upcoming(region: ObservationRegion, now: Instant): List<AstronomyEvent> =
        events.filter { it.isFor(region) && it.isUpcoming(now) }.sortedBy(AstronomyEvent::sortsAt)

    fun next(region: ObservationRegion, now: Instant): AstronomyEvent? =
        events.asSequence().filter { it.isFor(region) && it.isUpcoming(now) }
            .minByOrNull(AstronomyEvent::sortsAt)
}

internal object AstronomyRepository {
    private val unavailable = AstronomyData(null, emptyList())
    private var bundled: AstronomyData? = null

    @Synchronized
    fun load(context: Context): AstronomyData {
        bundled?.let { return it }
        return try {
            context.assets.open("astronomy_events.json").bufferedReader().use { parse(it.readText()) }
                .also { bundled = it }
        } catch (_: IOException) {
            unavailable
        }
    }

    fun parse(json: String): AstronomyData {
        val root = try {
            JSONObject(json)
        } catch (_: JSONException) {
            return unavailable
        }
        val updatedAt = runCatching { Instant.parse(root.getString("updatedAt")) }.getOrNull()
            ?: return unavailable
        val entries = root.optJSONArray("events") ?: return unavailable
        val events = (0 until entries.length()).mapNotNull { index ->
            entries.optJSONObject(index)?.let { runCatching { parseEvent(it) }.getOrNull() }
        }.distinctBy(AstronomyEvent::id).sortedBy(AstronomyEvent::sortsAt)
        return AstronomyData(updatedAt, events)
    }

    private fun parseEvent(entry: JSONObject): AstronomyEvent {
        val date = LocalDate.parse(entry.getString("date"))
        val time = entry.optionalText("time")?.let(LocalTime::parse)
        val end = entry.optionalText("endDate")?.let(LocalDate::parse)
        require(end == null || !end.isBefore(date))
        val regionEntries = entry.getJSONArray("regions")
        val regions = (0 until regionEntries.length()).map { index ->
            ObservationRegion.valueOf(regionEntries.getString(index).uppercase(Locale.ROOT))
        }.toSet()
        require(regions.isNotEmpty())
        val url = entry.requiredText("sourceUrl")
        val uri = URI(url)
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null)
        return AstronomyEvent(
            id = entry.requiredText("id"),
            title = entry.requiredText("title"),
            type = AstroEventType.valueOf(entry.getString("type")),
            date = date,
            time = time,
            endDate = end,
            regions = regions,
            visibility = entry.requiredText("visibility"),
            conditions = entry.requiredText("conditions"),
            description = entry.requiredText("description"),
            sourceName = entry.requiredText("sourceName"),
            sourceUrl = url
        )
    }

    private fun JSONObject.optionalText(key: String): String? =
        if (isNull(key)) null else getString(key).trim().takeIf(String::isNotEmpty)

    private fun JSONObject.requiredText(key: String): String = requireNotNull(optionalText(key))
}
