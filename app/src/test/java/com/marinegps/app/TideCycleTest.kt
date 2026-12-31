package com.marinegps.app

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TideCycleTest {
    private val day = LocalDate.of(2026,12,27)
    private val zero = adenTripTime(day,0,0)
    private fun at(hour: Int) = zero + hour * 3600L
    private fun row(i: Int, level: Double?) = CoastHour(at(i),8.0,119.0,11.0,9.0,.6,44.0,6.0,.7,
        .2,70.0,9.0,28.0,1.2,230.0,level,1014.0,30000.0,0.0)
    private fun series(vararg values: Double?) = CoastSeries(values.mapIndexed(::row),0.0,0.0)
    private fun history(rows: List<CoastHour>) = rows.associate { it.epoch to SavedHour(it, at(5)) }

    @Test fun regionalNamesAreCalendarOnlyAndSupportShortMonths() {
        assertNull(folkTide(null))
        assertNull(folkTide(0))
        assertNull(folkTide(31))
        assertEquals(listOf(4,7,7,8,4), FolkTide.entries.map { kind ->
            (1..30).count { folkTide(it) == kind }
        })
        assertEquals(FolkTide.LESSER,folkTide(day.hijriDay()))
        assertEquals(FolkTide.LAST_NEAP,folkTide(day.plusDays(1).hijriDay()))
        assertEquals(FolkTide.RETURN,folkTide(LocalDate.of(2026,6,15).hijriDay()))
        assertEquals(FolkTide.GREATER,folkTide(LocalDate.of(2026,6,16).hijriDay()))
        assertNull(folkTide(LocalDate.of(1800,1,1).hijriDay()))
    }

    @Test fun allAstronomySectorsWorkWithoutMarineRows() {
        assertEquals(listOf(LunarTide.NEW,LunarTide.EASING,LunarTide.FIRST,LunarTide.BUILDING,
            LunarTide.FULL,LunarTide.EASING,LunarTide.LAST,LunarTide.BUILDING), (0..7).map(::lunarTide))
        assertNull(lunarTide(null))
        assertNull(lunarTide(-1))
        assertEquals(LunarTide.FULL,lunarTide(coastSky(coastSites.first(), LocalDate.of(2026,12,24)).phaseIndex))
        assertEquals(LunarTide.NEW,lunarTide(coastSky(coastSites.last(), LocalDate.of(2026,12,9)).phaseIndex))
    }

    @Test fun twoUnequalRisesAreReportedSeparatelyEvenInAPartialDay() {
        val input = series(1.6,1.3,1.8,2.1,1.0,.2,.5,2.3,2.0)
        val result = tideDay(day,input,emptyMap(),zero)
        assertEquals(24,result.levels.size)
        assertNull(result.span)
        assertEquals(listOf(at(1),at(3),at(5)),result.legs.map { it.start })
        assertEquals(listOf(at(3),at(5),at(7)),result.legs.map { it.end })
        assertArrayEquals(doubleArrayOf(.8,-1.9,2.1),result.legs.map { it.change }.toDoubleArray(),1e-9)
        val marks = result.turnMarks(true)
        assertEquals(listOf(1,3,5,7),marks.map { it.index })
        assertEquals(listOf(1.3,2.1,.2,2.3),marks.map { result.levels[it.index] })
    }

    @Test fun equalHighsAndLowsRemainDistinctAndOnlyCoordinatesAreMirrored() {
        val rows = (-1..24).map { row(it, when (Math.floorMod(it,12)) {
            0 -> 1.2
            6 -> -.4
            else -> .0
        }) }
        val result = tideDay(day,CoastSeries(rows,0.0,0.0),emptyMap(),at(16))
        val en = result.turnMarks(false)
        val ar = result.turnMarks(true)
        assertEquals(listOf(0,6,12,18),ar.map { it.index })
        assertEquals(listOf(MarkKind.HIGH,MarkKind.LOW,MarkKind.HIGH,MarkKind.LOW),ar.map { it.kind })
        assertEquals(listOf("12:00 AM","6:00 AM","12:00 PM","6:00 PM"),result.turns.map { it.first.epoch.clock() })
        for ((a,b) in ar.zip(en)) {
            assertEquals(a.index,chartHour(a.x,true))
            assertEquals(a.index,chartHour(b.x,false))
            assertEquals(a.kind,b.kind)
            assertEquals(1f,a.x+b.x,.00001f)
        }
    }

    @Test fun midnightPlateauBelongsToItsFirstHourAndNeedsBothSides() {
        val run = CoastSeries(listOf(row(22,.5),row(23,.9),row(24,.9),row(25,.4),row(26,.6)),.0,.0)
        val today = tideDay(day,run,emptyMap(),zero)
        val tomorrow = tideDay(day.plusDays(1),run,emptyMap(),zero)
        assertEquals(listOf(23),today.turnMarks(true).map { it.index })
        assertEquals(listOf(1),tomorrow.turnMarks(true).map { it.index })
        assertEquals(MarkKind.LOW,tomorrow.turnMarks(true).single().kind)
        assertTrue(tideDay(day,run.copy(hours=run.hours.take(3)),emptyMap(),zero).turnMarks(true).isEmpty())
    }

    @Test fun masksGapsAndNeverManufacturesTurnsFromDayLimits() {
        for (gap in listOf(null,Double.NaN,Double.NEGATIVE_INFINITY)) {
            val run = series(.1,.5,.2,gap,.0,-.3,.2)
            val result = tideDay(day,run,emptyMap(),zero)
            assertEquals(listOf(1,5),result.turnMarks(false).map { it.index })
            assertTrue(result.legs.isEmpty())
        }
        for (run in listOf(series(.1),series(.1,.1,.1),series(.2,.5,.9),series(.9,.6,.2))) {
            assertTrue(tideDay(day,run,emptyMap(),zero).turnMarks(false).isEmpty())
        }
    }

    @Test fun noFixedLimitOnDailyTurns() {
        val run = CoastSeries((-1..24).map { row(it,if(it%2==0) .2 else .4) },.0,.0)
        val marks = tideDay(day,run,emptyMap(),zero).turnMarks(true)
        assertEquals((0..23).toList(),marks.map { it.index })
        assertEquals(12,marks.count { it.kind == MarkKind.HIGH })
    }

    @Test fun flatStretchNeedsAReversalAndBothSidesOfATurn() {
        val data = series(.1,.2,.2,.3,.3,.3,.2,.1,.1)
        assertEquals(listOf(data.hours[3] to true),data.turns(day))
        assertTrue(series(.1,.1,.1).turns(day).isEmpty())
        assertTrue(series(.0,1.0,.0).copy(hours=listOf(row(0,.0),row(1,1.0),row(3,.0))).turns(day).isEmpty())
    }

    @Test fun missingHourNeverBecomesAContinuousRiseOrAnInferredTrend() {
        val data = series(1.0,.0,1.0,null,2.0,3.0,2.0)
        assertEquals(2,data.turns(day).size)
        assertTrue(tideDay(day,data,emptyMap(),at(5)).legs.isEmpty())
        assertNull(environment(history(data.hours),at(3),at(5)).tideRate)
        assertNull(history(data.hours).levelSpan(day))
    }

    @Test fun rangeUsesAdenMidnightAndNeverBorrowsAdjacentDates() {
        val rows = (-1..24).map { row(it, if (it in 0..23) it*.1 - 1.0 else 5.0) }
        val levels = history(rows)
        val result = tideDay(day,CoastSeries(rows,0.0,0.0),levels,at(5))
        assertEquals(2.3,result.span!!,1e-9)
        assertEquals(levels.levelSpan(day),result.span)
        assertEquals(-1.0,result.levels.first()!!,0.0)
        assertNull((levels - at(12)).levelSpan(day))
        assertEquals(0.0,history(List(24){row(it,.4)}).levelSpan(day)!!,0.0)
    }

    @Test fun baselineExcludesTodayForecastAndIncompleteDates() {
        val rows = (-8*24..71).map { row(it,when {
            it >= 0 -> it*.4
            it % 24 == 0 -> 1.0
            else -> .0
        }) }
        val data = CoastSeries(rows,.0,.0)
        val prior = history(rows) - at(-1)
        val result = tideDay(day.plusDays(2),data,prior,at(8))
        assertEquals(7,result.referenceDays)
        assertEquals(1.0,result.reference!!,0.0)
        assertEquals(tideDay(day,data,prior,at(8)).scale,result.scale)
        assertNull(tideDay(day,data,prior-at(-25),at(8)).reference)
    }

    @Test fun catchSpanRoundTripsWhenCompleteAndLegacyRowsRemainValid() {
        val data = history(List(24){row(it,it*.1)})
        val info = catchConditions(0,at(9),data,null)
        assertEquals(2.3,info.getDouble("levelSpan"),1e-9)
        validateConditions(JSONObject(info.toString()),at(9))
        val old = catchConditions(0,at(9),data-at(23),null)
        assertFalse(old.has("levelSpan"))
        validateConditions(old,at(9))
        assertTrue(runCatching { validateConditions(info.put("levelSpan",-1.0),at(9)) }.isFailure)
    }

    @Test fun comparisonCountsZeroCatchEffortAndRequiresThreePriorDates() {
        fun sample(i: Int, phase: Int, fish: Int, minutes: Int) =
            CatchSample(at(i),fish,minutes,JSONObject().put("phase",phase))
        val log = listOf(sample(-48,4,4,60),sample(-47,4,1,60),sample(-24,4,0,120),
            sample(-72,0,100,60),sample(1,4,10,60))
        assertNull(tideCatch(log,4,day))
        assertNull(tideCatch(log,null,day))
        val comparison = tideCatch(log + sample(-72,4,0,60),4,day)!!
        assertEquals(3,comparison.days)
        assertEquals(4,comparison.effort.trips)
        assertEquals(1.0,comparison.effort.fishPerHour!!,0.0)
    }

    @Test fun rangeOnlyChangesPersonalScoresAfterBeatingBothAlternatives() {
        val samples = List(32) { i ->
            val time = at(9 - (32-i)*24)
            val info = JSONObject().put("hour",time).put("lit",50).put("temperature",26)
                .put("current",1).put("pressure",1010).put("tideRate",.1)
                .put("levelSpan",if (i%2 == 0) 1.8 else .5)
            CatchSample(time,if (i%2 == 0) 3 else 0,60,info)
        }
        val model = LocalPattern.train(samples)!!
        assertTrue(model.usesRange)
        assertEquals(2.0,model.relative(samples.first().conditions)!!,0.0)
        assertEquals(0.0,model.relative(samples.last().conditions)!!,0.0)
        assertNull(LocalPattern.train(samples.map { it.copy(fish=1) }))
        val incomplete = JSONObject(samples.last().conditions.toString()).apply { remove("levelSpan") }
        assertNull(model.relative(incomplete))
        assertNull(LocalPattern.train(samples.dropLast(1) + samples.last().copy(conditions=incomplete)))
    }

    @Test fun equalPerformanceKeepsTheExistingModelAndOlderRecordsWork() {
        val samples = List(32) { i ->
            val time = at(9 - (32-i)*24)
            val info = JSONObject().put("hour",time).put("lit",50).put("temperature",26)
                .put("current",1).put("pressure",1010).put("levelSpan",1.0)
                .put("tideRate",if (i%2 == 0) .3 else -.3)
            CatchSample(time,if (i%2 == 0) 3 else 0,60,info)
        }
        val model = LocalPattern.train(samples)!!
        assertFalse(model.usesRange)
        val old = JSONObject(samples.first().conditions.toString()).apply { remove("levelSpan") }
        assertEquals(2.0,model.relative(old)!!,0.0)
    }
}
