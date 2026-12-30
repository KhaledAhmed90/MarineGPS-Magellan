package com.marinegps.app

import java.text.Bidi
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FishingAdviceTest {
    private val t = adenTripTime(LocalDate.of(2026,12,27),12,0)
    private val calm = CoastHour(t,8.0,90.0,10.0,8.2,.5,80.0,7.0,.6,.3,40.0,
        8.0,26.0,1.2,230.0,.2,1014.0,30000.0,0.0)
    private fun boat(h: CoastHour = calm) = boatTip(h,false,false,false,true)
    private val rising = TideMotion(WaterMove.RISING,LegPart.EARLY,LevelEvent.HIGH,t+3600)
    private val falling = TideMotion(WaterMove.FALLING,LegPart.LATE,LevelEvent.LOW,t+3600)

    @Test fun arabicRangesReadFromRightButClocksAndSuffixesReadFromLeft() {
        for ((start,end) in listOf(t+480 to t+4080,t-21600 to t-14400,t+41400 to t+45000)) {
            val range = clockRange(start,end,true)
            assertTrue(range.contains("من " + ltrValue(start.clock()) + " إلى " + ltrValue(end.clock())))
            assertEquals(ltrValue(start.clock()+" – "+end.clock()),clockRange(start,end,false))
            for (base in listOf(Bidi.DIRECTION_RIGHT_TO_LEFT,Bidi.DIRECTION_LEFT_TO_RIGHT)) {
                val bidi = Bidi(range,base)
                val tokens = arrayOf("من",start.clock(),"إلى",end.clock())
                val levels = ByteArray(tokens.size) { bidi.getLevelAt(range.indexOf(tokens[it])).toByte() }
                for (clock in listOf(start.clock(),end.clock())) {
                    val offset = range.indexOf(clock)
                    assertTrue(clock.indices.all { bidi.getLevelAt(offset+it) % 2 == 0 })
                }
                Bidi.reorderVisually(levels,0,tokens,0,tokens.size)
                assertEquals(listOf(end.clock(),"إلى",start.clock(),"من"),tokens.toList())
            }
        }
    }

    @Test fun pressureGradeSeparatesAChangeInPressureFromPersonalCatchRates() {
        assertEquals(Tone.FAVORABLE,pressureGrade(calm.copy(pressure=1020.0),-.49,false,null)?.tone)
        for (sign in listOf(-1.0,1.0)) {
            assertEquals(Tone.NEUTRAL,pressureGrade(calm,sign*.5,false,null)?.tone)
            assertEquals(Tone.CAUTION,pressureGrade(calm,sign*2,false,null)?.tone)
        }
        assertNull(pressureGrade(calm,null,false,null))
        assertNull(pressureGrade(calm,0.0,true,CatchComparison.BETTER))
        assertNull(pressureGrade(calm.copy(pressure=null),0.0,false,CatchComparison.BETTER))
        assertEquals(Tone.FAVORABLE,pressureGrade(calm,3.0,false,CatchComparison.BETTER)?.tone)
        assertEquals(Tone.NEUTRAL,pressureGrade(calm,null,false,CatchComparison.SIMILAR)?.tone)
        assertEquals(Tone.CAUTION,pressureGrade(calm,0.0,false,CatchComparison.WORSE)?.tone)
    }

    @Test fun fishingGradesRespectGustsStrongFlowMissingAndOutdatedReadings() {
        fun cast(h: CoastHour, stale: Boolean=false) = castingGrade(windTip(h,stale).tone)
        fun bait(h: CoastHour, stale: Boolean=false) = baitGrade(currentTip(h,stale).tone)
        assertEquals(Tone.FAVORABLE,cast(calm)?.tone)
        assertEquals(Tone.NEUTRAL,cast(calm.copy(windKn=10.0))?.tone)
        assertEquals(Tone.CAUTION,cast(calm.copy(gustKn=15.0))?.tone)
        assertEquals(Tone.POOR,cast(calm.copy(gustKn=25.0))?.tone)
        assertEquals(Tone.FAVORABLE,bait(calm)?.tone)
        assertEquals(Tone.NEUTRAL,bait(calm.copy(currentKmh=1.852))?.tone)
        assertEquals(Tone.CAUTION,bait(calm.copy(currentKmh=3.704))?.tone)
        assertNull(cast(calm.copy(windKn=null)))
        assertNull(bait(calm.copy(currentKmh=null)))
        assertNull(cast(calm,true))
        assertNull(bait(calm,true))
    }

    @Test fun knotAndKilometreValuesStayWithTheirArabicUnits() {
        val values = windBoth(12.0,true)
        assertEquals(1,values.windowed("عقدة".length).count { it == "عقدة" })
        assertTrue(values.contains(ltrValue("12.0")+"\u00a0عقدة"))
        assertTrue(values.contains(ltrValue("22.2")+"\u00a0كم/س"))
        for (base in listOf(Bidi.DIRECTION_LEFT_TO_RIGHT,Bidi.DIRECTION_RIGHT_TO_LEFT)) {
            val bidi = Bidi(values,base)
            val tokens = arrayOf("12.0","عقدة","22.2","كم/س")
            val levels = ByteArray(tokens.size) { bidi.getLevelAt(values.indexOf(tokens[it])).toByte() }
            Bidi.reorderVisually(levels,0,tokens,0,tokens.size)
            assertEquals(listOf("كم/س","22.2","عقدة","12.0"),tokens.toList())
        }
        assertTrue(windBoth(.5,true).contains("0.9"))
        // Compute both displays from the raw speed, before rounding either one.
        val current = windBoth(1.0 / 1.852,true)
        assertTrue(current.contains("0.5") && current.contains("1.0"))
        assertFalse(windBoth(12.0,false).contains("عقدة"))
        assertEquals("—",windBoth(null,true))
    }

    @Test fun chartTapsAndHourHighlightsMirrorTogether() {
        for (i in 0..23) for (ar in listOf(true,false)) {
            assertEquals(i,chartHour(hourFraction(i+.5f,ar),ar))
        }
        assertEquals(0,chartHour(1f,true))
        assertEquals(23,chartHour(0f,true))
        assertEquals(23,chartHour(1f,false))
        assertEquals(0,chartHour(0f,false))
    }

    @Test fun windUsesBothModelsAndGustsAndCurrentUsesKnots() {
        assertEquals(Tone.FAVORABLE,windTip(calm,false).tone)
        assertEquals(Tone.NEUTRAL,windTip(calm.copy(windKn=12.0),false).tone)
        assertEquals(Tone.CAUTION,windTip(calm.copy(windKn=12.0,gustKn=15.6),false).tone)
        assertEquals(Tone.POOR,windTip(calm.copy(gfsKn=20.0),false).tone)
        assertEquals(Tone.POOR,windTip(calm.copy(gustKn=25.0),false).tone)
        assertEquals(Tone.UNKNOWN,windTip(calm.copy(gfsKn=null),false).tone)
        assertEquals(Tone.FAVORABLE,currentTip(calm,false).tone)
        assertEquals(Tone.NEUTRAL,currentTip(calm.copy(currentKmh=1.852),false).tone)
        assertEquals(Tone.CAUTION,currentTip(calm.copy(currentKmh=3.704),false).tone)
        assertEquals(Tone.UNKNOWN,currentTip(calm.copy(currentKmh=null),false).tone)
    }

    @Test fun shoreAndDeeperEdgeSuggestionsFollowWaterRatherThanCalendarName() {
        for(stage in FolkTide.entries) {
            assertTrue(spotTip(boat(),rising,stage).headline.ar.contains("البر"))
            assertTrue(spotTip(boat(),falling,stage).headline.ar.contains("أعمق"))
            assertNotEquals(spotTip(boat(),rising,stage),spotTip(boat(),falling,stage))
        }
        val gusts = calm.copy(gustKn=15.6)
        val sheltered = spotTip(boat(gusts),rising,FolkTide.GREATER)
        assertEquals(Tone.CAUTION,sheltered.headline.tone)
        assertTrue(sheltered.detail!!.ar.contains("البر"))
        assertFalse(sheltered.detail!!.ar.contains("قارب"))
    }

    @Test fun noShoreOrBoatCueWithBlockedRiskNightOrMissingData() {
        for (blocked in listOf(null,boat(calm.copy(visibilityM=null)),boat(calm.copy(waveM=2.0)),
            boat(calm.copy(currentKmh=null)),boat(calm.copy(gustKn=16.0,currentKmh=null)),
            boatTip(calm,true,false,false,true),
            boatTip(calm,false,true,false,true),boatTip(calm,false,false,true,true),
            boatTip(calm,false,false,false,false))) {
            val advice = spotTip(blocked,rising,FolkTide.LESSER)
            assertNull(advice.detail)
            assertNotEquals(Tone.FAVORABLE,advice.headline.tone)
        }
        assertNull(spotTip(boat(),null,FolkTide.GREATER).detail)
        assertNull(spotTip(boat(),TideMotion(WaterMove.RISING),null).detail)
    }

    @Test fun staleOrMissingWeatherCannotReceiveAFavorableTip() {
        assertEquals(Tone.UNKNOWN,windTip(calm,true).tone)
        assertEquals(Tone.UNKNOWN,currentTip(calm,true).tone)
        assertEquals(Tone.UNKNOWN,pressureTip(calm,.0,true,CatchComparison.BETTER).tone)
        assertEquals(Tone.UNKNOWN,temperatureTip(calm,.0,true,CatchComparison.BETTER).tone)
        assertEquals(Tone.UNKNOWN,temperatureTip(calm.copy(tempC=null),.0,false,null).tone)
        assertEquals(Tone.UNKNOWN,pressureTip(calm.copy(pressure=null),.0,false,null).tone)
        for (delta in listOf(-1.4,0.0,1.4)) assertEquals(Tone.NEUTRAL,pressureTip(calm,delta,false,null).tone)
    }

    @Test fun compareLikeGroupsWithTimedZeroCatchesAndSeveralDates() {
        val logs = List(6) { i ->
            val same = i<3
            CatchSample(t - (i+1)*86400L, if (i==0) 0 else if (same) 3 else 1,
                if (i==0) 120 else 60,
                JSONObject().put("pressure",if (same) 1014.0 else 1020.0).put("temperature",if (same) 27 else 24))
        }
        assertEquals(CatchComparison.BETTER,compareEffort(logs,"pressure",1015.0))
        assertEquals(CatchComparison.WORSE,compareEffort(logs,"temperature",24.0))
        assertEquals(CatchComparison.BETTER,compareEffort(logs,"temperature",26.0))
        assertNull(compareEffort(logs.take(5),"pressure",1015.0))
        assertNull(compareEffort(logs.map { it.copy(epoch=t) },"pressure",1015.0))
        assertNull(compareEffort(logs.map { it.copy(fish=0) },"temperature",24.0))
        val withZeros = logs.mapIndexed { i, row -> if (i == 1) row.copy(fish=0) else row }
        assertEquals(CatchComparison.WORSE,compareEffort(withZeros,"pressure",1015.0))
    }
}
