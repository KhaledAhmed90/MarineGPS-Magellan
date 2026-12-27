package com.marinegps.app

import io.github.cosinekitty.astronomy.Body
import io.github.cosinekitty.astronomy.Direction
import io.github.cosinekitty.astronomy.Observer
import io.github.cosinekitty.astronomy.Time
import io.github.cosinekitty.astronomy.illumination
import io.github.cosinekitty.astronomy.moonPhase
import io.github.cosinekitty.astronomy.searchRiseSet
import org.json.JSONArray
import java.time.LocalDate
import kotlin.math.roundToInt

internal data class CoastSky(
    val sunrise: Long?, val sunset: Long?, val moonrise: Long?, val moonset: Long?,
    val phaseIndex: Int, val illuminated: Int
)

internal fun coastSky(site: CoastSite, day: LocalDate): CoastSky {
    val start = day.atStartOfDay(adenZone).toEpochSecond()
    val midnight = Time.fromMillisecondsSince1970(start * 1000)
    val noon = Time.fromMillisecondsSince1970((start + 43200) * 1000)
    val observer = Observer(site.lat, site.lon, 0.0)
    fun event(body: Body, direction: Direction) =
        searchRiseSet(body, observer, direction, midnight, 1.0)?.toMillisecondsSince1970()
            ?.div(1000)?.takeIf { it in start until start + 86400 }
    return CoastSky(
        event(Body.Sun, Direction.Rise), event(Body.Sun, Direction.Set),
        event(Body.Moon, Direction.Rise), event(Body.Moon, Direction.Set),
        (moonPhase(noon) / 45).roundToInt() % 8,
        (illumination(Body.Moon, noon).phaseFraction * 100).roundToInt()
    )
}

// Compare two-hour daytime windows within one day. No safety thresholds or bite probabilities.
internal fun calmerWindow(hours: List<CoastHour>, sky: CoastSky, now: Long): Long? {
    val dawn = sky.sunrise ?: return null
    val dusk = sky.sunset ?: return null
    val windows = hours.windowed(2).mapNotNull { (a,b) ->
        if (a.epoch < maxOf(dawn, now) || b.epoch + 3600 > dusk || b.epoch - a.epoch != 3600L)
            return@mapNotNull null
        val wind = maxOf(a.windKn ?: return@mapNotNull null, b.windKn ?: return@mapNotNull null,
            a.gfsKn ?: return@mapNotNull null, b.gfsKn ?: return@mapNotNull null)
        val wave = maxOf(a.waveM ?: return@mapNotNull null, b.waveM ?: return@mapNotNull null,
            a.wamM ?: return@mapNotNull null, b.wamM ?: return@mapNotNull null)
        val flow = maxOf(a.currentKmh ?: return@mapNotNull null, b.currentKmh ?: return@mapNotNull null)
        a.epoch to listOf(wind, wave, flow)
    }
    if (windows.size < 2) return null
    return windows.minByOrNull { (_, values) ->
        values.indices.sumOf { i -> windows.count { it.second[i] < values[i] } }
    }?.first
}

internal data class CatchHistory(val trips: Int, val count: Long, val minutes: Long)

// Use only geotagged effort records within 25 km and the same local three-hour time band.
internal fun catchHistory(records: JSONArray, site: CoastSite, hour: Int): CatchHistory {
    var trips = 0
    var count = 0L
    var minutes = 0L
    for (i in 0 until records.length()) {
        val record = records.optJSONObject(i) ?: continue
        val effort = record.optInt("effortMin")
        val lat = record.optDouble("lat")
        val lon = record.optDouble("lon")
        val n = record.optInt("count", -1)
        val ms = record.optLong("time", -1)
        if (effort !in 1..1440 || !validCoordinates(lat, lon) || n < 0 || ms < 0) continue
        val localHour = ((ms / 3600000L + 3) % 24).toInt()
        if (localHour / 3 != hour / 3 || targetMetrics(lat, lon, site.lat, site.lon).meters > 25000) continue
        trips++
        count += n
        minutes += effort
    }
    return CatchHistory(trips, count, minutes)
}
