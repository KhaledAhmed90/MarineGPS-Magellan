package com.marinegps.app

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ReportTimeTest {
    private val date = LocalDate.of(2026, 12, 27)
    private val now = Instant.parse("2026-12-27T12:29:00Z").epochSecond
    private val start = adenTripTime(date, 15, 0)
    private val hours = List(73) { i ->
        CoastHour(start+i*3600L, 15.0, 119.0, 18.0, 14.0, 1.50, 44.0, 6.0, 1.49, .2,
            70.0, 9.0, 27.7, 1.2, 230.0, .5, 1017.0, 30000.0, 0.0)
    }

    @Test fun reportStartsAtTheForecastHourNotTheRefreshMinute() {
        val selected = reportTime(now, 0L, hours)
        assertEquals("3:00 PM", selected.epoch.clock())
        assertEquals("3:29 PM", now.clock())
        assertEquals(date, selected.day)
        assertEquals(hours.first().epoch, selected.epoch)
        assertEquals(listOf(ltrValue("3:00 PM"),ltrValue("2026-12-27")), selected.epoch.adenLines().lines())
        assertEquals(1, reportTime(now, selected.next!!, hours).readingIndex)
    }

    @Test fun everyChartHourHasOneMatchingReadingOrOnlyAstronomy() {
        val days = reportTime(now, 0L, hours).days
        assertEquals(4, days.size)
        var matches = 0
        for (day in days) {
            val report = fishingReport(hours,day,null,now,false)
            val plan = tripPlan(day,null,now,report,emptyMap(),null,0,false,0)
            for (slot in plan.slots) {
                val selected = reportTime(now,slot.epoch,hours)
                assertEquals(day,selected.day)
                assertEquals(slot,plan.slots[selected.epoch.localHour()])
                assertEquals(slot.sea?.reading,hours.getOrNull(selected.readingIndex))
                if (selected.readingIndex >= 0) matches++
            }
        }
        assertEquals(73,matches)
        assertEquals(-1,reportTime(now,start-3600,hours).readingIndex)
        assertEquals(-1,reportTime(now,hours.last().epoch+3600,hours).readingIndex)
    }

    @Test fun midnightChangesBothCalendarsAndTheLinkedForecast() {
        val late = reportTime(now, adenTripTime(date,23,0), hours)
        val midnight = reportTime(now,late.next!!,hours)
        assertEquals("12:00 AM",midnight.epoch.clock())
        assertEquals("2026-12-28",midnight.day.toString())
        assertEquals("18 رجب 1448 هـ", late.day.hijriLabel(true))
        assertEquals("19 رجب 1448 هـ", midnight.day.hijriLabel(true))
        assertEquals("19 Rajab 1448 AH", midnight.day.hijriLabel(false))
        assertEquals(late.epoch,midnight.previous!!)
        assertEquals(midnight.epoch,hours[midnight.readingIndex].epoch)
    }

    @Test fun offlineDayAndHourStayInsideTheFourDisplayedDays() {
        val noSea = emptyList<CoastHour>()
        val current = reportTime(now,0L,noSea)
        assertEquals(-1,current.readingIndex)
        assertNull(reportTime(now,adenTripTime(date,0,0),noSea).previous)
        val last = date.plusDays(3)
        assertNull(reportTime(now,adenTripTime(last,23,0),noSea).next)
        assertEquals(adenTripTime(last,15,0),current.onDay(last,now,noSea))
        assertEquals(start,reportTime(now,adenTripTime(date.minusDays(1),22,0),noSea).epoch)
        assertEquals(current.day.hijriLabel(true),reportTime(now,0L,hours).day.hijriLabel(true))
    }

    @Test fun dayPickerUsesAvailableHoursAndResetsToCurrentHour() {
        val short = hours.take(11)
        val today = reportTime(now,0L,short)
        assertEquals(short.last().epoch,today.onDay(date.plusDays(1),now,short))
        val next = reportTime(now,today.onDay(date.plusDays(1),now,hours),hours)
        assertEquals("12:00 PM",next.epoch.clock())
        assertEquals(start,next.onDay(date,now,hours))
    }

    @Test fun weekdayAndBothCalendarsSwitchAtAdenMidnight() {
        val before = reportTime(now, Instant.parse("2026-12-27T20:59:00Z").epochSecond, hours)
        assertEquals("الأحد " + ltrValue("2026-12-27"), before.day.weekdayAndDate(true))
        assertEquals(18, before.day.hijriDay())
        val after = reportTime(now, before.next!!, hours)
        assertEquals("Monday " + ltrValue("2026-12-28"), after.day.weekdayAndDate(false))
        assertEquals("الاثنين " + ltrValue("2026-12-28"), after.day.weekdayAndDate(true))
        assertEquals(19, after.day.hijriDay())
    }

    @Test fun hijriYearBoundaryAndUnsupportedDates() {
        assertEquals("29 ذو الحجة 1447 هـ", LocalDate.of(2026,6,15).hijriLabel(true))
        assertEquals("1 محرم 1448 هـ", LocalDate.of(2026,6,16).hijriLabel(true))
        assertNull(LocalDate.of(1800,1,1).hijriLabel(true))
    }
}
