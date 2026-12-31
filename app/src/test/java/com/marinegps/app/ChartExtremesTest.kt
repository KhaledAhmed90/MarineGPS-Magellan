package com.marinegps.app

import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class ChartExtremesTest {
    @Test fun gapsTiesAndNegativeLevelsKeepTheirOriginalHours() {
        val values=listOf(null, .5, -.72, -.72, Double.NaN, .82, .82, Double.POSITIVE_INFINITY)
        for(ar in listOf(true,false)) {
            val marks=chartMarks(values){hourFraction(it+.5f,ar)}
            assertEquals(listOf(2,5),marks.map { it.index })
            assertEquals(listOf(MarkKind.LOW,MarkKind.HIGH),marks.map { it.kind })
            marks.forEach { assertEquals(it.index,chartHour(it.x,ar)) }
            assertEquals(ar,marks[0].x>marks[1].x)
        }
    }

    @Test fun emptySingleAndFlatSeriesNeverInventOppositePeaks() {
        assertTrue(chartMarks(listOf(null,Float.NaN,Double.NEGATIVE_INFINITY)){0f}.isEmpty())
        val single=chartMarks(listOf(null,null,0.0,null)){it/4f}.single()
        assertEquals(ChartMark(2,MarkKind.SINGLE,.5f),single)
        val flat=chartMarks(listOf(0f,null,0f,0f)){it/3f}.single()
        assertEquals(MarkKind.CONSTANT,flat.kind)
        assertEquals(.5f,flat.x)
        val zero=chartMarks(listOf(.1,0.0,1.0)){it/2f}
        assertEquals(1,zero.first().index)
        assertEquals(2,zero.last().index)
    }

    @Test fun labelsStayInsideThePlotAndDoNotCollideInEitherLanguage() {
        for (size in listOf(24,73)) for (width in listOf(.23f,.41f,.5f)) {
            for (a in 0 until size) for (b in 0 until size) {
                if (a==b) continue
                val xs=listOf(a,b).map { it.toFloat()/(size-1) }
                val (left,right)=captionCenters(xs,width)
                assertEquals(a<b,left<right)
                assertTrue(abs(left-right)>=width-1e-6f)
                for(x in listOf(left,right)) {
                    assertTrue(x>=width/2-1e-6f && x<=1-width/2+1e-6f)
                }
            }
        }
        assertEquals(listOf(.25f,.75f),captionCenters(listOf(.25f,.75f),.3f))
        assertEquals(listOf(.75f),captionCenters(listOf(1f),.5f))
    }

    @Test fun timesUseAdenDateAcrossMidnightAndKeepClockFieldsIsolated() {
        val t=adenTripTime(LocalDate.of(2026,12,31),23,0)
        assertEquals(ltrValue("11:00 PM"),markTime(t,false,true))
        assertEquals(ltrValue("11:00 PM")+" · "+ltrValue("31/12"),markTime(t,true,true))
        assertEquals(ltrValue("12:00 AM")+" · "+ltrValue("1/1"),markTime(t+3600,true,true))
        assertEquals(ltrValue("12:00 AM")+" · "+ltrValue("1 Jan"),markTime(t+3600,true,false))
    }

    @Test fun timeStripsExcludeUnratedBarsAndUseTheDrawnHeight() {
        val time=adenTripTime(LocalDate.of(2026,12,31),11,0)
        val row=CoastHour(time,8.0,119.0,11.0,9.0,.6,44.0,6.0,.7,.2,70.0,
            9.0,28.0,1.2,230.0,.03,1014.0,30000.0,0.0)
        fun slot(risk:BoatRisk,ease:Float?,signal:Float?,match:Float?) =
            ActivitySlot(time,null,false,signal,null,DayHour(row,risk,true,ease),match,risk)
        val slots=listOf(
            slot(BoatRisk.UNKNOWN,null,null,null),
            slot(BoatRisk.CAUTION,.9f,.7f,.2f),
            slot(BoatRisk.LOWER,.2f,.3f,.6f),
            slot(BoatRisk.HIGH,.9f,.8f,null),
            slot(BoatRisk.LOWER,.6f,.5f,.4f)
        )
        fun extrema(strip:Int)=chartMarks(slots.map { it.barValue(strip) }) { it/4f }.map { it.index }
        assertEquals(listOf(2,3),extrema(0))
        assertEquals(listOf(3,4),extrema(1))
        assertEquals(listOf(1,2),extrema(2))
    }
}
