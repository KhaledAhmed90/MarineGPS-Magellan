package com.marinegps.app

import java.time.DateTimeException
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

// One selection drives the clock, chart cursor, marine readings and both calendars.
// A full-day astronomy chart can include hours outside the saved marine forecast.
internal data class ReportTime(
    val epoch: Long, val days: List<LocalDate>, val readingIndex: Int
) {
    val day = epoch.adenDate()
    val previous = (epoch - 3600).takeIf { it.adenDate() in days }
    val next = (epoch + 3600).takeIf { it.adenDate() in days }

    fun onDay(date: LocalDate, now: Long, hours: List<CoastHour>): Long {
        if (date == now.adenDate()) return now.floorHour()
        val start = date.atStartOfDay(adenZone).toEpochSecond()
        val noon = start + 12 * 3600
        return hours.filter { it.epoch.adenDate() == date }.minByOrNull { abs(it.epoch - noon) }?.epoch
            ?: start + epoch.localHour() * 3600L
    }
}

internal fun reportTime(now: Long, chosen: Long, hours: List<CoastHour>): ReportTime {
    val today = now.adenDate()
    val days = if (hours.isEmpty()) List(4) { today.plusDays(it.toLong()) }
        else hours.map { it.epoch.adenDate() }.distinct()
    val epoch = if (chosen == 0L || chosen.adenDate() !in days) now.floorHour() else chosen.floorHour()
    return ReportTime(epoch, days, hours.indexOfFirst { it.epoch == epoch })
}

// The chronological axis follows the app language. Compass bearings stay geographic.
internal fun hourFraction(hour: Float, ar: Boolean) = (if (ar) 24f - hour else hour) / 24f
internal fun chartHour(xFraction: Float, ar: Boolean) =
    ((if (ar) 1f - xFraction else xFraction) * 24).toInt().coerceIn(0,23)

// Keep each line isolated so Arabic layout never reverses AM/PM or the ISO date.
internal fun Long.adenLines() = ltrValue(clock()) + "\n" + ltrValue(adenDate().toString())

// Arabic reads the interval from the right while each clock keeps its own AM/PM.
// Isolate the phrase as well, since the device language may differ from the app.
internal fun clockRange(start: Long, end: Long, ar: Boolean): String =
    if (ar) "\u200F\u2067من ${ltrValue(start.clock())} إلى ${ltrValue(end.clock())}\u2069"
    else ltrValue(start.clock() + " – " + end.clock())

internal fun LocalDate.weekdayAndDate(ar: Boolean): String {
    val locale = if (ar) Locale("ar", "YE") else Locale.ENGLISH
    return dayOfWeek.getDisplayName(TextStyle.FULL, locale) + " " + ltrValue(toString())
}

private val hijriArabic = listOf(
    "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
    "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
)
private val hijriEnglish = listOf(
    "Muharram", "Safar", "Rabi I", "Rabi II", "Jumada I", "Jumada II",
    "Rajab", "Sha'ban", "Ramadan", "Shawwal", "Dhu al-Qi'dah", "Dhu al-Hijjah"
)

// Convert the selected civil date in Aden, independent of the device time zone.
private fun LocalDate.ummAlQura(): HijrahDate? = try {
    HijrahDate.from(this)
} catch (_: DateTimeException) {
    // The bundled Umm al-Qura data has a finite range.
    null
}

internal fun LocalDate.hijriDay() = ummAlQura()?.get(ChronoField.DAY_OF_MONTH)

internal fun LocalDate.hijriLabel(ar: Boolean): String? {
    val hijri = ummAlQura() ?: return null
    val day = hijri.get(ChronoField.DAY_OF_MONTH)
    val month = (if (ar) hijriArabic else hijriEnglish)[hijri.get(ChronoField.MONTH_OF_YEAR) - 1]
    val year = hijri.get(ChronoField.YEAR)
    return if (ar) "$day $month $year هـ" else "$day $month $year AH"
}
