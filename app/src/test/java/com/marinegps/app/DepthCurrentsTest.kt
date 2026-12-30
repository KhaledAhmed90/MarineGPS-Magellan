package com.marinegps.app

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.time.Instant
import org.junit.Test
import org.junit.Assert.*

class DepthCurrentsTest {
    private val run=Instant.parse("2026-12-29T12:00:00Z").epochSecond
    private val name="FMRC_ESPC-D-V02_uv3z_RUN_"
    private val levels=listOf(10,20,35,50,80)

    @Test fun interpolatesComponentsAcrossNorthAndPreservesHoles() {
        val layer=CurrentLayer(20,2.0,run,listOf(WaterVector(-.2,1.0),WaterVector(.2,1.0),null))
        val middle=layer.at(run+5400)!!
        assertEquals(0.0,middle.towards!!,1e-6)
        assertEquals(3.6/1.852,middle.knots,1e-6)
        assertNull(layer.at(run-1))
        assertNotNull(layer.at(run+10800))
        assertNull(layer.at(run+10801))
        assertNull(layer.at(run+21600))
        assertNull(WaterVector(0.0,0.0).towards)
    }

    @Test fun runAndForecastMustNotBeFromTheFutureOrExpired() {
        val catalog=listOf(-86400L,0L,86400L).joinToString { name+Instant.ofEpochSecond(run+it) }
        assertEquals(run,Hycom.newest(catalog,run+20))
        assertNull(Hycom.newest(catalog,run+4*86400L))
        assertNull(Hycom.newest(catalog,run-2*86400L))
        val layer=CurrentLayer(10,1.0,run,listOf(WaterVector(.3,.1)))
        val grid=DepthForecast(run,listOf(listOf(layer)))
        assertEquals(layer,grid.layer(0,20,run))
        assertNull(grid.layer(0,5,run))
        assertNull(grid.layer(0,20,run-1))
        assertNull(grid.layer(0,20,run+172801L))
    }

    // Synthetic DAP2 response. Only one column near Aden entrance contains water.
    private fun response(origin:Double, badOffset:Boolean=false):ByteArray {
        val b=ByteArrayOutputStream()
        DataOutputStream(b).use { out ->
            val dims="[time = 41][depth = 5][lat = 25][lon = 45]"
            out.writeBytes("Dataset { Float32 water_u$dims; Float32 water_v$dims; Float64 time_offset[time = 41]; } "+
                name+"2026-12-29T12%3a00%3a00Z;\nData:\n")
            fun count(n:Int){out.writeInt(n);out.writeInt(n)}
            fun axis(n:Int,value:(Int)->Double) {
                count(n)
                repeat(n){out.writeDouble(value(it))}
            }
            for (speed in listOf(.3f,.4f)) {
                count(41*5*25*45)
                repeat(41*5*25*45) { index ->
                    out.writeFloat(if (index%1125==5*45+21 && index/1125%5<2) speed else Float.NaN)
                }
                axis(41){origin+it*3}
                axis(5){levels[it].toDouble()}
                axis(25){12.52+it*.04}
                axis(45){43.28+it*.08}
            }
            axis(41){it*3.0+if(badOffset)3.0 else 0.0}
        }
        return b.toByteArray()
    }
    @Test fun runRelativeClockSurvivesChangingOriginAndRejectsBadAxes() {
        for(origin in listOf(192.0,216.0)) {
            val grid=Hycom.decode(run,response(origin))
            val layer=grid.layer(1,50,run)!!
            assertEquals(20,layer.depth)
            assertTrue(layer.km<6)
            assertEquals(.5*3.6/1.852,layer.at(run+3600)!!.knots,1e-6)
            assertNull(grid.layer(11,20,run))
        }
        assertThrows(IllegalArgumentException::class.java){Hycom.decode(run,response(192.0,true))}
        assertThrows(IllegalArgumentException::class.java){Hycom.decode(run+86400,response(192.0))}
        assertThrows(IllegalArgumentException::class.java){Hycom.decode(run,ByteArray(128))}
    }
}
