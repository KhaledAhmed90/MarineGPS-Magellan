package com.marinegps.app

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate

class FishingPeriodsTest {
    private val date=LocalDate.of(2026,12,30)
    private val midnight=adenTripTime(date,0,0)
    private fun at(h:Int)=midnight+h*3600L
    private val main=MoonWindow(MoonKind.UPPER,at(12))
    private val minor=MoonWindow(MoonKind.SET,at(16)+1800)
    private val clear=CoastHour(midnight,8.0,80.0,9.0,9.0,.5,42.0,7.0,.6,.2,100.0,6.0,
        26.5,1.0,115.0,.5,1014.0,8000.0,5.0)
    private fun report(
        events:List<MoonWindow> = listOf(main,minor), sunrise:Long=at(6), stale:Boolean=false,
        speed:Double?=.2, clock:Long=at(4), warning:Boolean=false,
        edit:(Int,CoastHour)->CoastHour={_,h->h}
    ):TripPlan {
        val all=(-6..25).map { edit(it,clear.copy(epoch=at(it),levelM=it*.03)) }
        val sky=CoastSky(sunrise,at(18),null,null,2,50,events)
        val saved=all.associate { it.epoch to SavedHour(it,clock) }
        val layer=speed?.let { CurrentLayer(20,2.0,midnight,List(10){WaterVector(speed,0.0)}) }
        return tripPlan(date,sky,clock,fishingReport(all,date,sky,clock,false,stale),
            saved,null,0,warning || stale,0,layer,stale)
    }

    @Test fun gradesAndCountsUseBothKindsWithoutChangingAstronomicalClocks() {
        val day=report().daily
        assertEquals(FishingGrade.GOOD,day.grade)
        assertEquals(main,day.group(true).single().moon)
        assertEquals(minor,day.group(false).single().moon)
        assertEquals(FishingGrade.FAIR,day.group(false).single().grade)
        assertTrue(day.periods.all { it.complete && it.catchRatio==null })
        val first=day.periods.first()
        assertEquals(.03,first.tideRate!!,1e-8)
        assertEquals(26.5,first.tempC!!,1e-8)
        assertEquals(.2*3.6/1.852,first.layerKn!!,1e-8)
        assertEquals(1.0/1.852,first.surfaceKn!!,1e-8)
        assertEquals(0.0,first.pressure3!!,1e-8)
        val remaining=report(clock=at(15))
        assertEquals(day,remaining.daily)
        assertEquals(minor,remaining.choices.single().event)
    }

    @Test fun solarOverlapPressureAndMissingReadingsLimitBestGrade() {
        val dawn=MoonWindow(MoonKind.LOWER,at(6))
        assertEquals(FishingGrade.EXCELLENT,report(listOf(dawn)).daily.grade)
        assertEquals(FishingGrade.GOOD,report(listOf(dawn),speed=null).daily.grade)
        val falling=report(listOf(dawn)) { i,h -> if(i==6) h.copy(pressure=1011.0) else h }
        assertEquals(FishingGrade.GOOD,falling.daily.grade)
        assertEquals(-3.0,falling.daily.periods.single().pressure3!!,1e-8)
        val incomplete=report(listOf(dawn)){_,h->h.copy(tempC=null)}
        assertTrue(incomplete.daily.partial)
        assertEquals(FishingGrade.GOOD,incomplete.daily.grade)
        // No invented universal optimum for a target species.
        assertEquals(FishingGrade.EXCELLENT,report(listOf(dawn)){_,h->h.copy(tempC=29.5)}.daily.grade)
    }

    @Test fun currentAndWindCapsNeverBypassBoatScreen() {
        assertEquals(FishingGrade.FAIR,report(speed=1.3).daily.grade)
        val fast=report { _,h->h.copy(currentKmh=4.1) }
        assertEquals(FishingGrade.FAIR,fast.daily.grade)
        assertTrue(fast.choices.all { it.risk==BoatRisk.CAUTION })
        val danger=report { _,h->h.copy(gustKn=26.0) }
        assertEquals(FishingGrade.WEAK,danger.daily.grade)
        assertTrue(danger.choices.isEmpty())
        assertTrue(report(warning=true).choices.isEmpty())
        assertEquals(2,report(warning=true).daily.rated.size)
        val stale=report(stale=true)
        assertNull(stale.daily.grade)
        assertEquals(2,stale.daily.periods.size)
        assertTrue(stale.choices.isEmpty())
    }

    @Test fun crossMidnightIsClippedAndNeverSuggestsNightDeparture() {
        val before=MoonWindow(MoonKind.UPPER,at(0)-1800)
        val after=MoonWindow(MoonKind.LOWER,at(24)+900)
        val result=report(listOf(before,after))
        assertEquals(midnight,result.daily.periods.first().start)
        assertEquals(at(24),result.daily.periods.last().end)
        assertTrue(result.choices.isEmpty())
        assertEquals(FishingGrade.GOOD,result.daily.grade)
    }

    @Test fun missingCurrentIsUnknownAndNotZero() {
        val gap=report { _,h -> h.copy(currentKmh=null) }
        assertTrue(gap.daily.partial)
        assertNull(gap.daily.grade)
        assertTrue(gap.daily.rated.isEmpty())
        assertEquals(FishingGrade.WEAK,personalStrength(.8))
        assertEquals(FishingGrade.FAIR,personalStrength(1.0))
        assertEquals(FishingGrade.GOOD,personalStrength(1.25))
        assertEquals(FishingGrade.EXCELLENT,personalStrength(1.5))
    }
}
