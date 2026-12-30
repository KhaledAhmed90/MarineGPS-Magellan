package com.marinegps.app

import java.nio.file.Files
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TripPlanTest {
    private val date=LocalDate.of(2026,12,27)
    private val zero=adenTripTime(date,0,0)
    private fun at(h:Int)=zero+h*3600L
    private val moon=MoonWindow(MoonKind.UPPER,at(12))
    private val minor=MoonWindow(MoonKind.SET,at(8)+1800)
    private val sky=CoastSky(at(6),at(18),at(20),minor.center,5,85,listOf(minor,moon))
    private fun row(i:Int)=CoastHour(at(i),8.0,119.0,11.0,9.0,.6,44.0,6.0,.7,.2,70.0,
        9.0,28.0,1.2,230.0,i*.01,1014.0,30000.0,0.0)
    private val day=List(24,::row)
    private val saved=day.associate { it.epoch to SavedHour(it,at(5)) }
    private fun plan(rows:List<CoastHour> = day, disabled:Boolean=false, travel:Int=0, area:Int=0):TripPlan {
        val report=fishingReport(rows,date,sky,at(5),area==14,disabled)
        return tripPlan(date,sky,at(5),report,saved,null,travel,disabled,area)
    }

    @Test fun calculatesBothTransitsAndMinorIntervalsInAden() {
        val real=coastSky(coastSites[1],date)
        val today=real.events.filter { it.center.adenDate()==date }
        assertEquals(4,today.size)
        assertEquals(4,today.map { it.kind }.distinct().size)
        assertTrue(kotlin.math.abs(today.single { it.kind==MoonKind.UPPER }.center-adenTripTime(date,2,55))<90)
        assertTrue(kotlin.math.abs(today.single { it.kind==MoonKind.LOWER }.center-adenTripTime(date,15,21))<90)
        assertTrue(today.all { it.end-it.start == if (it.kind.major) 7200L else 3600L })
        assertEquals(real.moonset,today.single { it.kind==MoonKind.SET }.center)
    }

    @Test fun chartShowsWindFromTheSelectedHourAndOnlyOneOfEachRange() {
        val rows=day.mapIndexed { i,h -> h.copy(windKn=i.toDouble(),gfsKn=9.0) }
        val chart=plan(rows)
        assertEquals(quantity("9.0","kn",true),chart.slots[8].windLabel(true))
        assertEquals(quantity("12.0","kn",false),chart.slots[12].windLabel(false))
        assertEquals("—",chart.slots[2].windLabel(true))
        val match=plan().copy(calmer=FishingWindow(moon.start,BoatRisk.LOWER))
        assertTrue(match.choices.any { it.event==moon })
        assertEquals(1,match.daily.periods.count { it.moon==moon })
        assertNull(match.extraCalmer)
        val different=match.copy(choices=emptyList(),calmer=FishingWindow(at(9),BoatRisk.LOWER))
        assertEquals(moon,different.daily.group(true).single().moon)
        assertEquals(at(9),different.extraCalmer?.start)
        val offline=plan(rows,disabled=true)
        assertEquals(minor,offline.daily.group(false).single().moon)
    }

    @Test fun countsUseRemainingFullDaylightAndIndependentCoverageForEachReading() {
        val rows=day.mapIndexed { i,h -> when(i) {
            12 -> h.copy(currentKmh=null,gustKn=26.0)
            13 -> h.copy(windKn=null,currentKmh=4.0,pressure=1016.5)
            14 -> h.copy(pressure=null)
            else -> h
        } }
        val forecast=fishingReport(rows,date,sky,at(12),false)
        val series=CoastSeries(rows,1.0,1.0)
        val summary=dayFactors(forecast,series,false)!!
        assertEquals(DayCount(4,5),summary.wind)
        assertEquals(DayCount(4,5),summary.current)
        assertEquals(DayCount(2,4),summary.pressure)
        assertNull(dayFactors(forecast,series,true))
        assertNull(dayFactors(null,series,false))
    }

    @Test fun moonWindowAcrossMidnightDoesNotVanishOrDuplicate() {
        val days=(0..7).map { date.plusDays(it.toLong()) }
        val series=days.map { coastSky(coastSites[0],it) }
        assertTrue(series.all { d -> d.events.distinct()==d.events })
        assertTrue(series.zipWithNext().any { (a,b) -> a.events.any { x-> b.events.any { it.kind==x.kind &&
            kotlin.math.abs(it.center-x.center)<2 } } })
    }

    @Test fun astronomyAloneWorksWithEmptyStorage() {
        val trip=tripPlan(date,sky,at(5),null,emptyMap(),null,0,false,0)
        assertTrue(trip.choices.isEmpty())
        assertTrue(trip.slots.all { it.combined==null && it.sea==null })
        assertTrue(trip.slots[11].signal!!>trip.slots[9].signal!!)
    }

    @Test fun lunarPriorityNeverOverridesBoatLimits() {
        val normal=plan()
        assertEquals(moon,normal.choices.first().event)
        val danger=plan(day.map { if(it.epoch==at(12))it.copy(gustKn=28.0) else it })
        assertEquals(minor,danger.choices.single().event)
        assertNull(danger.slots[12].combined)
        assertTrue(danger.slots[12].signal!!>.8f)
        val caution=plan(day.map { if(it.epoch==at(11))it.copy(waveM=1.1) else it })
        assertEquals(minor,caution.choices.single().event)
        assertTrue(plan(day.map { it.copy(windKn=22.0) }).choices.isEmpty())
    }

    @Test fun outboundAndReturnHoursCanBlockAWindow() {
        for (bad in listOf(10,13)) {
            val rows=day.map { if(it.epoch==at(bad)) it.copy(gustKn=30.0) else it }
            assertEquals(moon,plan(rows).choices.first().event)
            assertEquals(minor,plan(rows,travel=30).choices.single().event)
        }
    }

    @Test fun fogStrongFlowAndShortWavesOverrideCalmWind() {
        assertTrue(plan(day.map { it.copy(visibilityM=800.0) }).choices.isEmpty())
        assertTrue(plan(day.map { it.copy(visibilityM=null) }).choices.isEmpty())
        assertTrue(plan(day.map { it.copy(currentKmh=4.0) }).choices.all { it.risk==BoatRisk.CAUTION })
        assertEquals(BoatRisk.CAUTION,row(7).copy(periodS=3.4,waveM=.85).boatRisk())
    }

    @Test fun localWarningsChannelStaleAndGapsSuppressBoatSuggestions() {
        for(p in listOf(plan(disabled=true),plan(area=14),plan(day.map { it.copy(currentKmh=null) }))) {
            assertTrue(p.choices.isEmpty())
            assertNull(p.calmer)
            assertTrue(p.slots.all { it.combined==null })
        }
        val paused=tripPlan(date,sky,at(5),fishingReport(day,date,sky,at(5),false),saved,null,0,true,0)
        assertNull(paused.calmer)
        assertTrue(paused.choices.isEmpty())
    }

    @Test fun delayedTripDoesNotBorrowTheHomeGpsOrTheSaveDate() {
        val entry=JSONObject()
        assertEquals(5,resolveTripPlace(entry,null,5,true,12.74,45.08))
        assertEquals(coastSites[5].lon,entry.getDouble("lon"),.00001)
        assertTrue(entry.getBoolean("areaOnly"))
        val no=JSONObject()
        assertNull(resolveTripPlace(no,null,USE_GPS,true,12.74,45.08))
        assertFalse(no.has("lat"))
        val stamp=preserveDateChange(at(0)+1800,date.minusDays(1))
        assertEquals(date.minusDays(1),stamp.adenDate())
        assertEquals("12:30 AM",stamp.clock())
        assertEquals(5,resolveTripPlace(JSONObject(),entry,KEEP_PLACE,true,1.0,2.0))
    }

    @Test fun preservesPrivateHistoryAfterRefreshAndDropsOldHours() {
        val folder=Files.createTempDirectory("coasttest").toFile()
        try {
            fun snapshot(t: Long, rows: List<CoastHour>)=CoastSnapshot(t,listOf(CoastSeries(rows,0.0,0.0)))
            val archive=CoastArchive(folder)
            archive.record(snapshot(at(6),day))
            val next=List(24){row(it+22).copy(tempC=31.0)}
            archive.record(snapshot(at(26),next))
            val reloaded=CoastArchive(folder).history(0,null)
            assertEquals(day[7],reloaded[at(7)]?.row)
            assertEquals(31.0,reloaded[at(23)]!!.row.tempC!!,0.0)
            assertEquals(at(6),reloaded[at(7)]!!.downloaded)
            assertTrue(archive.history(1,null).isEmpty())
            archive.record(snapshot(at(900),listOf(row(900))))
            assertNull(archive.history(0,null)[at(7)])
            folder.listFiles()!!.single().writeText("broken")
            assertTrue(archive.history(0,null).isEmpty())
        } finally { folder.listFiles()?.forEach {it.delete()}; folder.delete() }
    }

    @Test fun contextComesFromTheFishedHourAndSurvivesBackup() {
        val e=entry(1)
        attachConditions(e,0,saved,sky)
        val data=e.getJSONObject("conditions")
        assertEquals(12,data.getLong("hour").localHour())
        assertEquals("UPPER",data.getString("window"))
        assertEquals(85,data.getInt("lit"))
        assertEquals(28.0,data.getDouble("temperature"),.01)
        assertEquals(.01,data.getDouble("tideRate"),.001)
        val backup=mergeCatchEntries("[]",JSONArray().put(e).toString())
        assertEquals(2,JSONArray(backup).getJSONObject(0).getJSONObject("conditions").getJSONArray("events").length())
        data.put("site",120)
        assertTrue(runCatching {validateCatchEntries(JSONArray().put(e))}.isFailure)
    }

    private fun entry(id:Int)=JSONObject().put("id","$id").put("time",at(12)*1000L)
        .put("count",1).put("species","tuna").put("effortMin",30)

    @Test fun missingMarineValuesBackfillOnlyForCorrectHourAndOnlyOnce() {
        val e=entry(1)
        attachConditions(e,0,emptyMap(),sky)
        val log=JSONArray().put(e)
        assertFalse(e.has("pressureHpa"))
        val later=CoastSnapshot(at(26),listOf(CoastSeries(day.drop(13),1.0,1.0)))
        assertFalse(fillMissing(log,later))
        val full=CoastSnapshot(at(27),listOf(CoastSeries(day,1.0,1.0)))
        assertTrue(fillMissing(log,full))
        assertEquals(1014.0,e.getDouble("pressureHpa"),.01)
        assertEquals("UPPER",e.getJSONObject("conditions").getString("window"))
        assertFalse(fillMissing(log,full))
    }

    @Test fun usualPressureDropCancelsAndShortHistoryHasNoAnomaly() {
        val rows=(-14*24..23).map { h ->
            row(h).copy(pressure=if(at(h).localHour()==15)1011.0 else 1014.0)
        }.associate { it.epoch to SavedHour(it,at(16)) }
        val env=environment(rows,at(15),at(16))
        assertEquals(-3.0,env.pressure3!!,0.0)
        assertEquals(0.0,env.unusual3!!,0.0)
        assertEquals(0.0,env.tempAnomaly!!,0.0)
        assertNull(environment(saved,at(15),at(16)).unusual3)
        assertNull(environment(saved,at(15),at(16)).tempChange)
    }

    @Test fun unmeasuredApproximateAndLongTripsDoNotTrain() {
        val log=JSONArray()
        for(i in 1..5) {
            val e=entry(i)
            attachConditions(e,0,saved,sky)
            when(i) {
                1->e.put("approximate",true)
                2->e.put("effortMin",200)
                3->{e.remove("effortMin");e.put("count",0).put("unmeasured",true)}
                4->e.put("count",0)
            }
            log.put(e)
        }
        validateCatchEntries(log)
        val rows=learningGroups(log,0,at(24)).values.single()
        assertEquals(2,rows.size)
        assertTrue(rows.any { it.fish==0 })
        assertNull(LocalPattern.train(rows))
        assertTrue(learningGroups(log,1,at(24)).isEmpty())
    }

    @Test fun personalPatternHasToBeatRecentHeldOutDays() {
        val data=List(16){ n->
            val am=n%2==0
            val t=at((if(am)8 else 17)-n*24)
            val row=JSONObject().put("hour",t).put("window",if(am)"RISE" else "SET")
                .put("lit",if(am)90 else 10).put("current",if(am)0.1 else 3.8)
                .put("tideRate",if(am).4 else -.4).put("temperature",if(am)30 else 25).put("pressure",1010)
            CatchSample(t,if(am)3 else 0,60,row)
        }.sortedBy { it.epoch }
        val fit=LocalPattern.train(data)!!
        assertTrue(fit.relative(data.last().conditions)!!>1)
        assertNull(LocalPattern.train(data.take(11)))
        assertNull(LocalPattern.train(data.map {it.copy(fish=1)}))
        assertNull(LocalPattern.train(data.map {it.copy(epoch=at(12))}))
    }
}
