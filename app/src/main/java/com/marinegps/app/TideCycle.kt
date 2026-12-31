package com.marinegps.app

import java.time.LocalDate

// One documented Gulf calendar. These names are never numerical inputs to boat or fish scores.
internal enum class FolkTide(private val ar: String, private val en: String) {
    GREATER("الحمل الأكبر", "Greater haml"),
    FIRST_NEAP("الفساد الصغير", "Lesser fasad"),
    LESSER("الحمل الأصغر", "Lesser haml"),
    LAST_NEAP("الفساد الكبير", "Greater fasad"),
    RETURN("بداية الحمل", "Returning haml");

    fun label(arabic: Boolean) = if (arabic) ar else en
}

internal fun folkTide(day: Int?): FolkTide? = when (day) {
    in 1..4 -> FolkTide.GREATER
    in 5..11 -> FolkTide.FIRST_NEAP
    in 12..18 -> FolkTide.LESSER
    in 19..26 -> FolkTide.LAST_NEAP
    in 27..30 -> FolkTide.RETURN
    else -> null
}

// Use exactly the same noon phase sectors as the sky panel and saved catch records.
// The astronomical tendency is distinct from both the calendar and the modeled sea.
internal enum class LunarTide(private val ar: String, private val en: String) {
    NEW("قرب المحاق • يميل المدى للاتساع", "Near new moon • wider range likely"),
    FULL("قرب البدر • يميل المدى للاتساع", "Near full moon • wider range likely"),
    FIRST("التربيع الأول • يميل المدى للضيق", "First quarter • narrower range likely"),
    LAST("التربيع الأخير • يميل المدى للضيق", "Last quarter • narrower range likely"),
    EASING("نحو التربيع • يميل المدى للتناقص", "Approaching quarter • range may decrease"),
    BUILDING("نحو البدر أو المحاق • يميل المدى للزيادة", "Approaching full or new moon • range may increase");

    fun label(arabic: Boolean) = if (arabic) ar else en
}

internal fun lunarTide(phase: Int?): LunarTide? = when (phase) {
    0 -> LunarTide.NEW
    4 -> LunarTide.FULL
    2 -> LunarTide.FIRST
    6 -> LunarTide.LAST
    1, 5 -> LunarTide.EASING
    3, 7 -> LunarTide.BUILDING
    else -> null
}

private fun List<Double?>.fullSpan(): Double? {
    val values = filterNotNull()
    return if (values.size == 24) values.max() - values.min() else null
}

private fun LocalDate.hourlyLevels(level: (Long) -> Double?): List<Double?> {
    val midnight = atStartOfDay(adenZone).toEpochSecond()
    return List(24) { level(midnight + it * 3600L)?.takeIf(Double::isFinite) }
}

internal fun CoastHistory.levelSpan(day: LocalDate): Double? =
    day.hourlyLevels { get(it)?.row?.levelM }.fullSpan()

internal data class LevelLeg(val start: Long, val end: Long, val change: Double)

internal data class TideDay(
    val levels: List<Double?>, val span: Double?, val reference: Double?,
    val referenceDays: Int, val legs: List<LevelLeg>, val scale: ClosedFloatingPointRange<Double>?,
    val turns: List<Pair<CoastHour, Boolean>>
)

// Use the displayed model run for this day and only elapsed dates for the reference.
// Each leg joins two observed hourly extrema. Never draw a leg through a data gap.
internal fun tideDay(day: LocalDate, series: CoastSeries, history: CoastHistory, now: Long): TideDay {
    val byHour = series.hours.associateBy { it.epoch }
    val levels = day.hourlyLevels { byHour[it]?.levelM }
    val span = levels.fullSpan()
    val prior = if (span == null) emptyList() else (1L..14L).mapNotNull {
        history.levelSpan(minOf(day, now.adenDate()).minusDays(it))
    }
    val reference = if (prior.size >= 7) medianOrNull(prior) else null
    val turns = series.turns(day)
    val legs = turns.zipWithNext().mapNotNull { (a,b) ->
        val first = a.first
        val last = b.first
        if (a.second == b.second ||
            (first.epoch..last.epoch step 3600L).any { byHour[it]?.levelM?.isFinite() != true }) null
        else LevelLeg(first.epoch, last.epoch, last.levelM!! - first.levelM!!)
    }
    // Keep the same vertical scale when switching dates within one forecast.
    val values = series.hours.mapNotNull { it.levelM?.takeIf(Double::isFinite) }
    val scale = if (values.isEmpty()) null else values.min()..values.max()
    return TideDay(levels, span, reference, prior.size, legs, scale, turns)
}

internal data class TideCatch(val days: Int, val effort: CatchHistory)

// Samples are already restricted to the chosen area, species, method and depth band.
// Require multiple previous dates. Keep timed zero catches in the denominator.
internal fun tideCatch(samples: List<CatchSample>, phase: Int?, day: LocalDate): TideCatch? {
    val kind = lunarTide(phase) ?: return null
    val similar = samples.filter {
        it.epoch.adenDate() < day && lunarTide(it.conditions.optInt("phase", -1)) == kind
    }
    val days = similar.map { it.epoch.adenDate() }.distinct().size
    if (days < 3) return null
    return TideCatch(days, CatchHistory(similar.size, similar.sumOf { it.fish.toLong() },
        similar.sumOf { it.minutes.toLong() }))
}
