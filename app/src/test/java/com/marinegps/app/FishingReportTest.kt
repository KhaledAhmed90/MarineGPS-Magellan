package com.marinegps.app

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FishingReportTest {
    private val date = LocalDate.of(2026,12,27)
    private val start = date.atStartOfDay(adenZone).toEpochSecond()
    private fun at(h: Int) = start + h * 3600L
    private val sky = CoastSky(at(6)+14*60, at(17)+35*60, null, null, 4, 85)
    private val sample = CoastHour(at(9),13.5,39.0,19.2,13.4,1.04,100.0,5.1,1.22,
        .94,108.0,4.7,27.2,.5556,252.0,.87,1020.0,25100.0,0.0)
    private val mild = sample.copy(gustKn = 13.5, waveM = .45, wamM = .55)
    private val day = List(24) { mild.copy(epoch=at(it)) }

    @Test fun userExampleUsesBothModelsAndDisplaysBothSpeedUnits() {
        assertEquals(BoatRisk.CAUTION,sample.boatRisk())
        assertEquals(1.22,sample.rougherWave!!,0.0)
        assertTrue(windBoth(sample.windKn,true).contains("25.0"))
        assertTrue(windBoth(sample.windKn,false).contains("13.5"))
        assertTrue(windBoth(sample.currentKmh!! / 1.852,true).contains("0.3"))
        assertEquals(PressureBand.HIGH,pressureBand(sample.pressure!!))
        assertEquals(219.0,travelBearing(sample.from!!, true),.001)
        assertEquals(280.0,travelBearing(sample.waveFrom!!, true),.001)
        assertEquals(252.0,travelBearing(sample.currentTo!!, false),.001)
        assertEquals(0,directionIndex(359.0))
        assertEquals(0,directionIndex(360.0))
        assertEquals(5,directionIndex(219.0))
    }

    @Test fun boatScreenNeverLabelsMissingOrChannelConditionsAsLowRisk() {
        assertEquals(BoatRisk.LOWER,mild.boatRisk())
        assertEquals(BoatRisk.UNKNOWN,mild.boatRisk(channel=true))
        assertEquals(BoatRisk.UNKNOWN,mild.copy(wamM=null).boatRisk())
        assertEquals(BoatRisk.UNKNOWN,mild.copy(gustKn=null).boatRisk())
        assertEquals(BoatRisk.UNKNOWN,mild.copy(currentKmh=null).boatRisk())
        assertEquals(BoatRisk.CAUTION,mild.copy(wamM=1.0).boatRisk())
        assertEquals(BoatRisk.HIGH,mild.copy(wamM=1.2,gfsKn=15.0).boatRisk())
        assertEquals(BoatRisk.HIGH,mild.copy(windKn=20.0).boatRisk())
        assertEquals(BoatRisk.HIGH,mild.copy(gustKn=25.0).boatRisk())
        assertEquals(BoatRisk.HIGH,mild.copy(waveM=2.0,wamM=null).boatRisk())
    }

    @Test fun futurePeaksExcludeHazardsPastAndPartialDaylight() {
        val rows=day.map { if (it.epoch == at(11)) it.copy(gustKn=32.0) else it }
        val forecast=fishingReport(rows,date,sky,at(8)+1,false)
        assertEquals(24,forecast.slots.size)
        assertNull(forecast.slots[7])
        assertNotNull(forecast.slots[8])
        assertEquals(BoatRisk.HIGH,forecast.slots[11]?.risk)
        assertEquals(listOf(at(9),at(12)),forecast.peaks.map { it.start })
        assertFalse(forecast.slots[17]!!.daylight)
        assertTrue(forecast.peaks.all { it.start+7200 <= sky.sunset!! })
        assertTrue(fishingReport(rows,date,sky,at(16),false).peaks.isEmpty())
        assertTrue(fishingReport(rows,date,sky,at(8),true).peaks.isEmpty())
    }

    @Test fun windowsRankCurrentButNotWaterLevelMoonOrPressure() {
        val now = at(7)
        val calmCurrentAtNoon = day.mapIndexed { hour, row ->
            row.copy(currentKmh = if (hour in 12..13) 0.1 else 3.0)
        }
        val flat = fishingReport(day,date,sky,now,false)
        val ranked = fishingReport(calmCurrentAtNoon,date,sky,now,false)
        assertEquals(at(7),flat.peaks.first().start)
        assertEquals(at(12),ranked.peaks.first().start)
        val changed = calmCurrentAtNoon.mapIndexed { hour, row ->
            row.copy(levelM = if (hour in 12..13) -1.1 else .8, pressure = 1020.0 - hour)
        }
        val otherMoon = sky.copy(moonrise=at(7), moonset=at(15), phaseIndex=0, illuminated=0)
        assertEquals(ranked.peaks,fishingReport(changed,date,otherMoon,now,false).peaks)
    }

    @Test fun staleForecastPreservesReadingsWithoutRatingBoatConditionsOrOfferingWindows() {
        val cached = fishingReport(day,date,sky,at(7),channel=false,stale=true)
        assertTrue(cached.peaks.isEmpty())
        assertEquals(day[9],cached.slots[9]?.reading)
        assertTrue(cached.slots.filterNotNull().all { it.risk == BoatRisk.UNKNOWN && it.ease == null })
    }

    @Test fun noWindowsFromDangerOrGaps() {
        assertTrue(fishingReport(day.map { it.copy(waveM=2.0) },date,sky,at(7),false).peaks.isEmpty())
        assertTrue(fishingReport(day.map { it.copy(currentKmh=null) },date,sky,at(7),false).peaks.isEmpty())
        assertTrue(fishingReport(day.filterIndexed { i,_ -> i%2==0 },date,sky,at(7),false).peaks.isEmpty())
        assertTrue(fishingReport(day,date,null,at(7),false).peaks.isEmpty())
        assertTrue(fishingReport(day,date.plusDays(1),sky,at(7),false).peaks.isEmpty())
    }

    @Test fun pressureClassesAreDisplayBandsAndTrendUsesActualThreeHourSpacing() {
        assertEquals(PressureBand.LOW,pressureBand(1009.9))
        assertEquals(PressureBand.TYPICAL,pressureBand(1010.0))
        assertEquals(PressureBand.TYPICAL,pressureBand(1016.0))
        assertEquals(-2.5,pressureChange(day,sample.copy(pressure=1017.5))!!,.001)
        assertNull(pressureChange(day.drop(7),sample))
        assertNull(pressureChange(day,sample.copy(pressure=null)))
    }

    @Test fun pressureHistoryCountsBlankTripsAndIgnoresMissingPressure() {
        fun record(id:Int,n:Int,baro:Double?) = JSONObject().put("id","$id").put("time",at(9)*1000)
            .put("lat",12.74).put("lon",45.08).put("species","fish")
            .put("count",n).put("effortMin",60).put("pressureHpa",baro)
        val rows=JSONArray().put(record(1,4,1018.4)).put(record(2,0,1020.0))
            .put(record(3,8,null)).put(record(4,2,1007.0))
        validateCatchEntries(rows)
        assertEquals(CatchHistory(2,4,120),catchHistory(rows,coastSites[0],0,PressureBand.HIGH))
        assertEquals(CatchHistory(4,14,240),catchHistory(rows,coastSites[0],9))
        assertEquals(0,catchHistory(rows,coastSites[5],0,PressureBand.HIGH).trips)
        val merged=JSONArray(mergeCatchEntries("[]",rows.toString()))
        assertEquals(1018.4,merged.getJSONObject(0).getDouble("pressureHpa"),.01)
        assertTrue(runCatching {validateCatchEntries(JSONArray().put(record(5,3,-5.0)))}.isFailure)
    }

    @Test fun pressureComparisonWeightsEffortAndDistinguishesZeroFromNoTrips() {
        fun trip(n: Int, minutes: Int, p: Double) = JSONObject().put("time",at(8)*1000)
            .put("lat",12.74).put("lon",45.08).put("effortMin",minutes)
            .put("pressureHpa",p).put("count",n)
        val log = JSONArray().put(trip(3,30,1019.0)).put(trip(0,90,1020.0)).put(trip(0,60,1008.0))
        val comparison = pressureHistory(log,coastSites.first())
        assertEquals(1.5,comparison.getValue(PressureBand.HIGH).fishPerHour!!,.001)
        assertEquals(0.0,comparison.getValue(PressureBand.LOW).fishPerHour!!,.001)
        assertNull(comparison.getValue(PressureBand.TYPICAL).fishPerHour)
    }

    @Test fun geotaggedCatchUsesNearbyNonStaleForecastOnly() {
        val s=CoastSnapshot(at(8),coastSites.map { CoastSeries(day,0.0,0.0) })
        assertEquals(1020.0,s.pressureAt(12.74,45.08,at(9))!!,.01)
        assertNull(s.pressureAt(12.74,45.08,at(7)))
        assertNull(s.pressureAt(12.74,45.08,at(14)))
        assertNull(s.pressureAt(0.0,0.0,at(9)))
    }

    @Test fun weightRequiresKnownFlowAndAdjustsWithDepthTechniqueAndCurrent() {
        assertEquals(65,jigGrams(20,.5556,false))
        assertEquals(90,jigGrams(20,.5556,true))
        assertEquals(75,jigGrams(20,1.852,false))
        assertEquals(85,jigGrams(20,3.704,false))
        assertTrue(jigGrams(40,1.0,false)!!>jigGrams(20,1.0,false)!!)
        assertNull(jigGrams(0,.5,false))
        assertNull(jigGrams(20,null,false))
        assertNull(jigGrams(20,Double.NaN,true))
    }

    @Test fun adenTimesIncludeMeridiemEvenAtMidnightOrNoon() {
        assertEquals("12:00 AM",at(0).clock())
        assertEquals("12:00 PM",at(12).clock())
        assertEquals("1:00 PM",at(13).clock())
        assertEquals("2026-12-28 12:00 AM",at(24).stamp())
    }
}
