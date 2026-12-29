package com.marinegps.app

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class BoatRisk { LOWER, CAUTION, HIGH, UNKNOWN }
internal enum class PressureBand { LOW, TYPICAL, HIGH }

internal fun pressureBand(hPa: Double): PressureBand = when {
    hPa < 1010 -> PressureBand.LOW
    hPa > 1016 -> PressureBand.HIGH
    else -> PressureBand.TYPICAL
}

internal fun pressureChange(hours: List<CoastHour>, selected: CoastHour): Double? {
    val before = hours.firstOrNull { it.epoch == selected.epoch - 10800 }?.pressure ?: return null
    return (selected.pressure ?: return null) - before
}

internal fun CoastSnapshot.pressureAt(lat: Double, lon: Double, time: Long): Double? {
    if (time - updated !in 0L until 21600L || !validCoordinates(lat, lon)) return null
    val nearest = coastSites.indices.map { i ->
        i to targetMetrics(lat, lon, coastSites[i].lat, coastSites[i].lon).meters
    }.minBy { it.second }
    if (nearest.second > 25000) return null
    return sites.getOrNull(nearest.first)?.remaining(time)?.firstOrNull()?.pressure
}

internal val CoastHour.rougherWave get() = listOfNotNull(waveM, wamM).maxOrNull()
internal val CoastHour.strongerWind get() = listOfNotNull(windKn, gfsKn).maxOrNull()
internal val CoastHour.hasBoatInputs get() = waveM != null && wamM != null && windKn != null &&
    gfsKn != null && gustKn != null && periodS != null && periodS > 0 && currentKmh != null

// A conservative screen for a small open boat. Missing data must never imply calm water.
internal fun CoastHour.boatRisk(channel: Boolean = false, stale: Boolean = false): BoatRisk {
    if (stale) return BoatRisk.UNKNOWN
    val sea = rougherWave ?: 0.0
    val wind = strongerWind ?: 0.0
    val gust = gustKn ?: 0.0
    return when {
        sea >= 2 || wind >= 20 || gust >= 25 || (sea > 1 && wind >= 15) ||
            (visibilityM != null && visibilityM < 1000) -> BoatRisk.HIGH
        sea >= 1 || wind >= 15 || gust >= 15 || (currentKmh ?: 0.0) >= 2 * 1.852 ||
            (sea >= .7 && periodS != null && periodS > 0 && periodS <= 4) -> BoatRisk.CAUTION
        channel || !hasBoatInputs -> BoatRisk.UNKNOWN
        else -> BoatRisk.LOWER
    }
}

internal fun directionIndex(bearing: Double) = ((bearing + 22.5) / 45).toInt() % 8

// Wind and wave bearings describe origin. Current bearings already describe travel.
internal fun travelBearing(degrees: Double, from: Boolean) = (degrees + if (from) 180.0 else 0.0) % 360.0

// Trial weights for vertical jigs, not a measured depth or a sinker load rating.
internal fun jigGrams(depthM: Int, currentKmh: Double?, slow: Boolean): Int? {
    if (depthM !in 5..80 || currentKmh == null || !currentKmh.isFinite() || currentKmh < 0) return null
    val feet = depthM / 0.3048
    val knots = currentKmh / 1.852
    val base = feet * if (slow) 1.4 else 1.0
    // Small trial steps only. Surface flow cannot measure drift or line drag at depth.
    val steps = when { knots >= 2.0 -> 2; knots >= 1.0 -> 1; else -> 0 }
    return (base / 5.0).roundToInt() * 5 + steps * 10
}

internal data class DayHour(val reading: CoastHour, val risk: BoatRisk, val daylight: Boolean, val ease: Float?)
internal data class FishingWindow(val start: Long, val risk: BoatRisk)
internal data class FishingReport(val slots: List<DayHour?>, val peaks: List<FishingWindow>)

private data class Conditions(val wind: Double, val wave: Double, val current: Double) {
    fun worst(other: Conditions) = Conditions(maxOf(wind, other.wind), maxOf(wave, other.wave), maxOf(current,other.current))
    fun rank(group: List<Conditions>): Int = group.count { it.wind < wind } +
        group.count { it.wave < wave } + group.count { it.current < current }
}

private fun CoastHour.conditions(): Conditions? {
    if (windKn == null || gfsKn == null || waveM == null || wamM == null || currentKmh == null ||
        gustKn == null || periodS == null || periodS <= 0) return null
    return Conditions(maxOf(windKn, gfsKn), maxOf(waveM, wamM), currentKmh)
}

internal fun fishingReport(
    hours: List<CoastHour>, day: LocalDate, sky: CoastSky?, now: Long, channel: Boolean, stale: Boolean = false
): FishingReport {
    val midnight = day.atStartOfDay(adenZone).toEpochSecond()
    val byTime = hours.associateBy { it.epoch }
    val raw = List(24) { i -> byTime[midnight + i * 3600L]?.takeIf { it.epoch + 3600 > now } }
    fun daylight(h: CoastHour) = sky?.sunrise != null && sky.sunset != null &&
        h.epoch >= sky.sunrise && h.epoch + 3600 <= sky.sunset
    val valid = raw.filterNotNull().filter { daylight(it) }.mapNotNull { it.conditions() }
    val slots = raw.map { row ->
        row?.let { h ->
            val score = if (!stale && !channel && daylight(h) && valid.size > 1) h.conditions()?.let {
                1f - it.rank(valid) / (3f * (valid.size - 1))
            } else null
            DayHour(h, h.boatRisk(channel, stale), daylight(h), score)
        }
    }
    if (channel || stale) return FishingReport(slots, emptyList())
    val pairs = slots.windowed(2).mapNotNull { (left,right) ->
        val a = left ?: return@mapNotNull null
        val b = right ?: return@mapNotNull null
        if (!a.daylight || !b.daylight || a.reading.epoch < now) return@mapNotNull null
        val x = a.reading.conditions() ?: return@mapNotNull null
        val y = b.reading.conditions() ?: return@mapNotNull null
        FishingWindow(a.reading.epoch, maxOf(a.risk, b.risk)) to x.worst(y)
    }
    // Compare with the whole remaining day. Never promote a high-risk or incomplete window.
    if (pairs.size < 2) return FishingReport(slots, emptyList())
    val comparisons = pairs.map { it.second }
    val sorted = pairs.filter { it.first.risk == BoatRisk.LOWER || it.first.risk == BoatRisk.CAUTION }
        .sortedWith(compareBy({ it.first.risk }, { it.second.rank(comparisons) }, { it.first.start }))
    val best = sorted.firstOrNull()?.first ?: return FishingReport(slots, emptyList())
    val next = sorted.firstOrNull { it.first.risk == best.risk && abs(it.first.start - best.start) >= 3*3600 }?.first
    return FishingReport(slots, listOfNotNull(best, next))
}
