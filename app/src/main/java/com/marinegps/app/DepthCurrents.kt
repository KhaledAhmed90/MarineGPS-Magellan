package com.marinegps.app

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import javax.net.ssl.HttpsURLConnection
import kotlin.math.*

internal data class WaterVector(val east: Double, val north: Double) {
    val knots get() = hypot(east,north)*3.6/1.852
    val towards get() = if (knots < .01) null else (Math.toDegrees(atan2(east,north))+360)%360
}

internal class CurrentLayer(val depth: Int, val km: Double, val run: Long, private val series: List<WaterVector?>) {
    // Interpolate vector components, never compass angles or through a missing sample.
    fun at(epoch: Long): WaterVector? {
        val seconds=epoch-run
        if (seconds < 0 || seconds > series.lastIndex*10800L) return null
        val i=(seconds/10800L).toInt()
        val left=series[i] ?: return null
        val p=(seconds%10800L)/10800.0
        if (p==0.0) return left
        val right=series[i+1] ?: return null
        return WaterVector(left.east+(right.east-left.east)*p,left.north+(right.north-left.north)*p)
    }
}

internal class DepthForecast(val run: Long, private val sites: List<List<CurrentLayer>>) {
    fun layer(site: Int, target: Int, now: Long): CurrentLayer? {
        if (now-run !in 0L..172800L) return null
        return sites.getOrNull(site)?.lastOrNull { it.depth <= target }
    }
}

// One fixed rectangle for all sites and layers. Neither site selection nor the
// user's target depth, fishing log or position is part of any network request.
internal object Hycom {
    private const val root="https://tds.hycom.org/thredds/"
    private const val collection="FMRC_ESPC-D-V02_uv3z/runs/"
    private const val prefix="FMRC_ESPC-D-V02_uv3z_RUN_"
    private const val slice="[0:40][5:3:17][2313:2337][541:585]"
    private val depths=listOf(10,20,35,50,80)
    private const val times=41
    private const val rows=25
    private const val cols=45
    private const val cells=times*5*rows*cols
    private const val maxBytes=1900000
    private val runPattern=Regex(prefix+"([0-9-]{10}T[0-9:]{8}Z)")

    fun newest(catalog: String, now: Long) = runPattern.findAll(catalog)
        .mapNotNull { runCatching { Instant.parse(it.groupValues[1]).epochSecond }.getOrNull() }
        .filter { now-it in 0L..172800L }.maxOrNull()

    fun checkUnits(metadata: String) {
        for ((key,axis) in listOf("water_u" to "eastward","water_v" to "northward")) {
            val body = metadata.substringAfter("$key {","").substringBefore('}')
            require(body.contains("units \"m/s\"") && body.contains(axis+"_sea_water_velocity"))
        }
        require(metadata.substringAfter("time_offset {","").substringBefore('}').contains("forecast_period"))
    }

    // The run-specific DAP2 response contains two XDR grids. Reject any
    // changes to dimensions, component order, level, coordinates or time axis.
    fun decode(run: Long, bytes: ByteArray): DepthForecast {
        require(bytes.size in (8*cells)..maxBytes)
        val marker="\nData:\n"
        val header=String(bytes,0,1024,Charsets.US_ASCII)
        val end=header.indexOf(marker)
        require(end>0)
        val descriptor=header.take(end)
        val format="[time = 41][depth = 5][lat = 25][lon = 45]"
        val u=descriptor.indexOf("Float32 water_u$format")
        require(u>=0 && descriptor.indexOf("Float32 water_v$format")>u)
        require(descriptor.indexOf("Float64 time_offset[time = 41]")>descriptor.indexOf("Float32 water_v$format"))
        require(descriptor.contains(prefix+Instant.ofEpochSecond(run).toString().replace(":","%3a"),ignoreCase=true))
        val offset=end+marker.length
        val input=DataInputStream(ByteArrayInputStream(bytes,offset,bytes.size-offset))
        fun count(n: Int) = require(input.readInt()==n && input.readInt()==n)
        fun axis(n: Int, expected: (Int)->Double) {
            count(n)
            repeat(n) { require(abs(input.readDouble()-expected(it)) < .0002) }
        }
        var firstTime: Double? = null
        fun grid(): FloatArray {
            count(cells)
            val values=FloatArray(cells){input.readFloat()}
            // FMRC's absolute origin can shift across replicas. Require
            // aligned grids and use the in-file run offsets for UTC times.
            count(times)
            repeat(times) { i ->
                val value=input.readDouble()
                val base=firstTime ?: value.also { firstTime=it }
                require(abs(value-base-3*i)<.0002)
            }
            axis(depths.size){depths[it].toDouble()}
            axis(rows){12.52 + it*.04}
            axis(cols){43.28 + it*.08}
            return values
        }
        val east=grid()
        val north=grid()
        axis(times) { it*3.0 }
        require(input.read()==-1)
        fun vector(t: Int, z: Int, cell: Int): WaterVector? {
            val i=(t*depths.size+z)*rows*cols+cell
            val x=east[i].toDouble()
            val y=north[i].toDouble()
            return if (hypot(x,y)<=10.0) WaterVector(x,y) else null
        }
        val sites=coastSites.map { site ->
            // Select one wet column by distance at 10 m. Never move farther
            // offshore to find a deeper layer or fill a hole in the time series.
            val point=(0 until rows*cols).mapNotNull { cell ->
                val lat=12.52+(cell/cols)*.04
                val lon=43.28+(cell%cols)*.08
                if (abs(lat-site.lat)>.06 || abs(lon-site.lon)>.06) return@mapNotNull null
                val km=targetMetrics(site.lat,site.lon,lat,lon).meters/1000.0
                if (km<=6.0 && vector(0,0,cell)!=null) cell to km else null
            }.minByOrNull { it.second }
            if (point==null) emptyList() else depths.mapIndexedNotNull { z,depth ->
                val series=List(times){vector(it,z,point.first)}
                if (series.all { it==null }) null else CurrentLayer(depth,point.second,run,series)
            }
        }
        require(sites.any { it.isNotEmpty() })
        return DepthForecast(run,sites)
    }

    private fun fetch(path: String, limit: Int): ByteArray {
        val c=URL(root+path).openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects=false
            c.connectTimeout=9000
            c.readTimeout=25000
            c.useCaches=false
            c.setRequestProperty("User-Agent","MarineGPS/1.1 (https://github.com/KhaledAhmed90/MarineGPS-Magellan)")
            require(c.responseCode==200 && c.contentLengthLong<=limit)
            return c.inputStream.use { source ->
                val out=java.io.ByteArrayOutputStream()
                val buffer=ByteArray(16384)
                while(true) {
                    val n=source.read(buffer)
                    if(n<0)break
                    require(out.size()+n<=limit)
                    out.write(buffer,0,n)
                }
                out.toByteArray()
            }
        } finally { c.disconnect() }
    }

    fun load(file: File, now: Long): DepthForecast? = runCatching {
        require(file.length() in 9L..(maxBytes+8L))
        DataInputStream(file.inputStream().buffered()).use {
            val run=it.readLong()
            require(now-run in 0L..172800L)
            decode(run,it.readBytes())
        }
    }.getOrNull()

    // One request at a time. A new model run is downloaded at most once.
    @Synchronized fun update(file: File, current: DepthForecast?, now: Long): DepthForecast? {
        val catalog=fetch("catalog/"+collection+"catalog.xml",160000).toString(Charsets.UTF_8)
        val run=newest(catalog,now) ?: return current
        if (current!=null && current.run>=run) return current
        val path="dodsC/"+collection+prefix+Instant.ofEpochSecond(run)
        checkUnits(fetch("$path.das",80000).toString(Charsets.UTF_8))
        val bytes=fetch("$path.dods?water_u$slice,water_v$slice,time_offset[0:40]",maxBytes)
        val result=decode(run,bytes)
        val tmp=File.createTempFile("depth",".tmp",file.parentFile)
        try {
            DataOutputStream(tmp.outputStream().buffered()).use {
                it.writeLong(run)
                it.write(bytes)
            }
            Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
        return result
    }
}
