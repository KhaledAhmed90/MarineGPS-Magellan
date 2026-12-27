package com.marinegps.app

import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.Direction
import io.github.cosinekitty.astronomy.Observer
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.illumination
import io.github.cosinekitty.astronomy.moonPhase
import io.github.cosinekitty.astronomy.searchRiseSet
import io.github.cosinekitty.astronomy.searchHourAngle
import org.json.JSONArray
import java.time.LocalDate
import kotlin.math.roundToInt

internal data class CoastSky(
    val sunrise: Long?, val sunset: Long?, val moonrise: Long?, val moonset: Long?,
    val phaseIndex: Int, val illuminated: Int,
    val events: List<MoonWindow> = emptyList()
)

internal fun coastSky(site: CoastSite, day: LocalDate): CoastSky {
    val start = day.atStartOfDay(adenZone).toEpochSecond()
    val midnight = Time.fromMillisecondsSince1970(start * 1000)
    val noon = Time.fromMillisecondsSince1970((start + 43200) * 1000)
    val observer = Observer(site.lat, site.lon, 0.0)
    fun event(body: Body, direction: Direction) =
        searchRiseSet(body, observer, direction, midnight, 1.0)?.toMillisecondsSince1970()
            ?.div(1000)?.takeIf { it in start until start + 86400 }
    // Search across midnight instead of assuming every civil date has all four events.
    val windows = MoonKind.entries.flatMap { kind ->
        val result = mutableListOf<MoonWindow>()
        var from = start - 3600
        while (from < start + 90000) {
            val t = Time.fromMillisecondsSince1970(from * 1000)
            val center = when (kind) {
                MoonKind.UPPER, MoonKind.LOWER ->
                    searchHourAngle(Body.Moon, observer, if (kind == MoonKind.UPPER) 0.0 else 12.0, t).time
                MoonKind.RISE, MoonKind.SET -> searchRiseSet(Body.Moon, observer,
                    if (kind == MoonKind.RISE) Direction.Rise else Direction.Set, t, 1.2)
            }?.toMillisecondsSince1970()?.div(1000) ?: break
            if (center < from || center >= start + 90000) break
            val window = MoonWindow(kind, center)
            if (window.end > start && window.start < start + 86400) result.add(window)
            from = center + 60
        }
        result
    }.sortedBy { it.center }
    return CoastSky(
        event(Body.Sun, Direction.Rise), event(Body.Sun, Direction.Set),
        event(Body.Moon, Direction.Rise), event(Body.Moon, Direction.Set),
        (moonPhase(noon) / 45).roundToInt() % 8,
        (illumination(Body.Moon, noon).phaseFraction * 100).roundToInt(), windows
    )
}

internal data class CatchHistory(val trips: Int, val count: Long, val minutes: Long) {
    val fishPerHour: Double? get() = if (minutes > 0) count * 60.0 / minutes else null
}

internal fun pressureHistory(records: JSONArray, site: CoastSite): Map<PressureBand, CatchHistory> =
    PressureBand.entries.associateWith { band -> catchHistory(records, site, 0, band) }

// Compare either the local time band or the pressure group. Records without pressure
// remain available in the ordinary time-band summary.
internal fun catchHistory(records: JSONArray, site: CoastSite, hour: Int, band: PressureBand? = null): CatchHistory {
    var trips = 0
    var count = 0L
    var minutes = 0L
    for (i in 0 until records.length()) {
        val record = records.optJSONObject(i) ?: continue
        if (record.optBoolean("approximate") || (record.has("conditions") && record.optInt("effortMin")>120)) continue
        if (record.optBoolean("areaOnly") && record.optJSONObject("conditions")?.optInt("site") != coastSites.indexOf(site)) continue
        val effort = record.optInt("effortMin")
        val lat = record.optDouble("lat")
        val lon = record.optDouble("lon")
        val n = record.optInt("count", -1)
        val ms = record.optLong("time", -1)
        if (effort !in 1..1440 || !validCoordinates(lat, lon) || n < 0 || ms < 0) continue
        val localHour = ((ms / 3600000L + 3) % 24).toInt()
        if (band != null) {
            val pressure = record.optDouble("pressureHpa")
            if (!pressure.isFinite() || pressureBand(pressure) != band) continue
        } else if (localHour / 3 != hour / 3) continue
        if (targetMetrics(lat, lon, site.lat, site.lon).meters > 25000) continue
        trips++
        count += n
        minutes += effort
    }
    return CatchHistory(trips, count, minutes)
}
