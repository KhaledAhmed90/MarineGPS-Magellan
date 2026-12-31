package com.marinegps.app

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class TideMotionTest {
    private val start = adenTripTime(LocalDate.of(2026,12,27),21,0)
    private fun at(i:Int) = start + i*3600L
    private fun series(vararg levels: Double?) = CoastSeries(levels.mapIndexed { i, height ->
        CoastHour(at(i),8.0,90.0,10.0,8.2,.5,80.0,7.0,.6,.3,40.0,
            8.0,26.0,1.2,230.0,height,1014.0,30000.0,0.0)
    },0.0,0.0)
    private val cycle = series(.2,.0,.1,.4,.6,.7,.9,1.0,.9,.7,.6,.4,.2,.0,.2)

    @Test fun risingAndFallingUseElapsedTimeAcrossMidnight() {
        val expected = listOf(LegPart.EARLY,LegPart.EARLY,LegPart.MIDDLE,LegPart.LATE,LegPart.LATE)
        assertEquals(expected,(2..6).map { cycle.motionAt(at(it))!!.part })
        assertEquals(expected,(8..12).map { cycle.motionAt(at(it))!!.part })
        for (i in 2..6) {
            val phase = cycle.motionAt(at(i))!!
            assertEquals(WaterMove.RISING,phase.move)
            assertEquals(LevelEvent.HIGH,phase.next)
            assertEquals(at(7),phase.nextTime)
        }
        for (i in 8..12) {
            val phase = cycle.motionAt(at(i))!!
            assertEquals(WaterMove.FALLING,phase.move)
            assertEquals(LevelEvent.LOW,phase.next)
            assertEquals(at(13),phase.nextTime)
        }
    }

    @Test fun liveMinutesAndFutureSelectionsUseTheirOwnReferenceTimes() {
        val live = at(2) + 29*60
        val info = cycle.motionAt(live)!!
        val arabic = info.countdown(live,true)!!
        assertTrue(arabic.contains("4 ساعات و31 دقيقة"))
        assertTrue(arabic.contains("اليوم التالي"))
        assertTrue(arabic.contains("4:00\u00A0AM"))
        assertTrue(info.countdown(at(2),false)!!.contains("5h"))
        assertNull(info.countdown(at(7),true))
        assertEquals("دقيقة",relativeDuration(15,true))
        assertEquals("ساعتين",relativeDuration(7200,true))
    }

    @Test fun highOrLowIsNotAClaimOfSlackCurrent() {
        val high = cycle.motionAt(at(7))!!
        assertEquals(TideMotion(WaterMove.HIGH,next=LevelEvent.FIRST_FALL,nextTime=at(8)),high)
        assertTrue(high.countdown(at(7)+1800,true)!!.contains("30 دقيقة"))
        assertTrue(cycle.hours[7].currentKmh!! > 0)
        val low = cycle.motionAt(at(13))!!
        assertEquals(TideMotion(WaterMove.LOW,next=LevelEvent.FIRST_RISE,nextTime=at(14)),low)
        assertNull(low.part)
    }

    @Test fun repeatedLevelsWaitForFirstChangeAndDoNotInventTurns() {
        val peaks = series(.0,.4,.4,.4,.2,.0,.0,.1)
        for(i in 1..3) {
            val motion = peaks.motionAt(at(i))!!
            assertEquals(WaterMove.HIGH,motion.move)
            assertEquals(at(4),motion.nextTime)
        }
        assertEquals(at(7),peaks.motionAt(at(5))!!.nextTime)
        assertEquals(WaterMove.LOW,peaks.motionAt(at(6))!!.move)
        val flat = series(.0,.1,.1,.2,.3)
        assertEquals(WaterMove.STEADY,flat.motionAt(at(1))!!.move)
        assertEquals(LevelEvent.FIRST_RISE,flat.motionAt(at(1))!!.next)
        assertEquals(TideMotion(WaterMove.STEADY),series(.1,.1,.1).motionAt(at(1)))
    }

    @Test fun partialCoverageNeverSuppliesAnInventedBeginningOrEnd() {
        val data = series(.3,.6,.8,.9,.6,.1)
        val half = data.motionAt(at(2))!!
        assertNull(half.part)
        assertEquals(at(3),half.nextTime)
        assertEquals(TideMotion(WaterMove.FALLING),data.motionAt(at(4)))
        assertNull(data.motionAt(at(-1)))
        assertNull(data.motionAt(at(6)))
    }

    @Test fun cannotCountAcrossMissingTimestampsOrNulls() {
        val missing = cycle.copy(hours = cycle.hours.filterNot { it.epoch == at(5) })
        assertNull(missing.motionAt(at(4))!!.nextTime)
        assertNull(missing.motionAt(at(5)))
        assertNull(missing.motionAt(at(6))!!.part)
        val data = series(.2,.3,null,.8,null,1.0,.8)
        assertNull(data.motionAt(at(1))!!.nextTime)
        assertNull(data.motionAt(at(2)))
        assertNull(data.motionAt(at(3)))
        assertNull(data.motionAt(at(5))!!.part)
    }
}
