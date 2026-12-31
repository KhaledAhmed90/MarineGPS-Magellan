package com.marinegps.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val adenZone: ZoneOffset = ZoneOffset.ofHours(3)
internal val adenClock: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US).withZone(adenZone)
internal val adenStamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd h:mm a", Locale.US).withZone(adenZone)
internal fun Long.adenDate(): LocalDate = Instant.ofEpochSecond(this).atOffset(adenZone).toLocalDate()
internal fun Long.clock(): String = adenClock.format(Instant.ofEpochSecond(this))
internal fun Long.stamp(): String = adenStamp.format(Instant.ofEpochSecond(this))

internal data class CoastSite(val en: String, val ar: String, val lat: Double, val lon: Double) {
    fun label(arabic: Boolean) = if (arabic) ar else en
}

// Fixed public research cells only. Cache order and request coordinates never depend on GNSS or catches.
internal val coastSites = listOf(
    CoastSite("Sira", "صيرة", 12.74, 45.08),
    CoastSite("Aden entrance", "مدخل عدن", 12.72, 44.98),
    CoastSite("Zinjibar", "زنجبار", 13.0, 45.36),
    CoastSite("Shuqrah", "شقرة", 13.3, 45.71),
    CoastSite("Maqateen", "المقاطين", 13.35, 46.43),
    CoastSite("Ahwar", "أحور", 13.4, 46.75),
    CoastSite("Fuqum", "فقم", 12.7, 44.83),
    CoastSite("Ras Imran", "رأس عمران", 12.7, 44.72),
    CoastSite("Kawa", "كوا", 12.61, 44.42),
    CoastSite("Khor Umaira", "خور عميرة", 12.6, 44.16),
    CoastSite("Ras Al Ara", "رأس العارة", 12.57, 43.92),
    CoastSite("Bab el-Mandeb", "باب المندب", 12.53, 43.43),
    CoastSite("Sira beach", "شاطئ صيرة", 12.778, 45.048),
    CoastSite("Ahwar beach", "شاطئ أحور", 13.454, 46.755),
    CoastSite("Bab el-Mandeb channel", "قناة باب المندب", 12.58, 43.28)
)

internal data class CoastHour(
    val epoch: Long, val windKn: Double?, val from: Double?, val gustKn: Double?,
    val gfsKn: Double?, val waveM: Double?, val waveFrom: Double?, val periodS: Double?,
    val wamM: Double?, val swellM: Double?, val swellFrom: Double?, val swellS: Double?,
    val tempC: Double?, val currentKmh: Double?, val currentTo: Double?, val levelM: Double?,
    val pressure: Double?, val visibilityM: Double?, val rainChance: Double?
)

internal data class CoastSeries(val hours: List<CoastHour>, val windKm: Double, val seaKm: Double) {
    fun remaining(now: Long): List<CoastHour> {
        val index = hours.indexOfFirst { now >= it.epoch && now < it.epoch + 3600 }
        return if (index < 0) emptyList() else hours.drop(index)
    }

    // Hourly modeled extrema only. Do not interpolate a minute or infer a chart datum.
    fun turns(day: LocalDate? = null): List<Pair<CoastHour, Boolean>> = buildList {
        var direction = 0
        var lastChange: CoastHour? = null
        for ((a,b) in hours.zipWithNext()) {
            val left = a.levelM
            val right = b.levelM
            if (left?.isFinite() != true || right?.isFinite() != true || b.epoch - a.epoch != 3600L) {
                direction = 0
                lastChange = null
                continue
            }
            if (left == right) continue
            val next = right.compareTo(left)
            // A flat stretch is only a turn if the trend reverses after it.
            val peak = lastChange
            if (peak != null && next != direction && (day == null || peak.epoch.adenDate() == day))
                add(peak to (direction > 0))
            direction = next
            lastChange = b
        }
    }
}

internal data class CoastSnapshot(val updated: Long, val sites: List<CoastSeries>)
internal data class CoastPayload(val wind: String, val sea: String) {
    fun encode(updated: Long): String = JSONObject().put("version", 1).put("updated", updated)
        .put("wind", wind).put("sea", sea).toString()

    companion object {
        fun restore(raw: String): CoastSnapshot {
            val data = JSONObject(raw)
            require(data.getInt("version") == 1)
            return CoastPayload(data.getString("wind"), data.getString("sea")).parse(data.getLong("updated"))
        }
    }

    fun parse(updated: Long): CoastSnapshot {
        val w = JSONArray(wind)
        val s = JSONArray(sea)
        require(w.length() == coastSites.size && s.length() == coastSites.size)
        val series = coastSites.mapIndexed { i, site ->
            val air = Grid(w.getJSONObject(i), i, site)
            val seaGrid = Grid(s.getJSONObject(i), i, site)
            val wind = air.column("wind_speed_10m_ecmwf_ifs", "kn", 0.0, 250.0)
            val direction = air.angle("wind_direction_10m_ecmwf_ifs")
            val gust = air.column("wind_gusts_10m_ecmwf_ifs", "kn", 0.0, 300.0)
            val pressure = air.column("pressure_msl_ecmwf_ifs", "hPa", 800.0, 1100.0)
            val visibility = air.column("visibility_ecmwf_ifs", "m", 0.0, 500000.0)
            val rain = air.column("precipitation_probability_ecmwf_ifs", "%", 0.0, 100.0)
            val other = air.column("wind_speed_10m_gfs_global", "kn", 0.0, 250.0)
            val wave = seaGrid.height("wave_height_meteofrance_wave")
            val waveAngle = seaGrid.angle("wave_direction_meteofrance_wave")
            val period = seaGrid.seconds("wave_period_meteofrance_wave")
            val wam = seaGrid.height("wave_height_ecmwf_wam")
            val swell = seaGrid.column("swell_wave_height_meteofrance_wave", "m", 0.0, 50.0)
            val swellAngle = seaGrid.angle("swell_wave_direction_meteofrance_wave")
            val swellPeriod = seaGrid.seconds("swell_wave_period_meteofrance_wave")
            val temp = seaGrid.column("sea_surface_temperature_marine_best_match", "°C", -5.0, 50.0)
            val flow = seaGrid.column("ocean_current_velocity_marine_best_match", "km/h", 0.0, 60.0)
            val flowAngle = seaGrid.angle("ocean_current_direction_marine_best_match")
            val level = seaGrid.column("sea_level_height_msl_marine_best_match", "m", -20.0, 20.0)
            // Requests may straddle an hour boundary. Bind by UTC timestamp, not by array position.
            val seaByTime = seaGrid.times.withIndex().associate { it.value to it.index }
            val hours = air.times.mapIndexedNotNull { a, t ->
                val b = seaByTime[t] ?: return@mapIndexedNotNull null
                CoastHour(t, wind[a], direction[a], gust[a], other[a], wave[b], waveAngle[b],
                    period[b], wam[b], swell[b], swellAngle[b], swellPeriod[b], temp[b],
                    flow[b], flowAngle[b], level[b], pressure[a], visibility[a], rain[a])
            }
            val result = CoastSeries(hours, air.km, seaGrid.km)
            val future = result.remaining(updated)
            require(future.size >= 72 && future.take(72).all { it.windKn != null && it.waveM != null })
            result
        }
        return CoastSnapshot(updated, series)
    }

    private class Grid(root: JSONObject, index: Int, site: CoastSite) {
        private val hourly = root.getJSONObject("hourly")
        private val units = root.getJSONObject("hourly_units")
        val times: List<Long>
        val km: Double
        init {
            require(root.optInt("location_id", 0) == index && root.getInt("utc_offset_seconds") == 0)
            val lat = root.getDouble("latitude")
            val lon = root.getDouble("longitude")
            require(validCoordinates(lat, lon))
            km = targetMetrics(site.lat, site.lon, lat, lon).meters / 1000
            require(km <= 30 && units.getString("time") == "unixtime")
            val t = hourly.getJSONArray("time")
            // Version 3 snapshots included only three past hours.
            require(t.length() == 76 || t.length() == 121)
            times = List(t.length()) { t.getLong(it) }
            require(times.first() > 0 && times.first() % 3600L == 0L &&
                times.zipWithNext().all { (a,b) -> b - a == 3600L })
        }
        fun angle(key: String) = column(key, "°", 0.0, 360.0)
        fun seconds(key: String) = column(key, "s", 0.0, 90.0)
        fun height(key: String): List<Double?> {
            val heights = column(key, "m", 0.0, 50.0)
            return if (heights.any { it != null && it > 0 }) heights else List(times.size) { null }
        }
        fun column(key: String, unit: String, min: Double, max: Double): List<Double?> {
            val col = hourly.optJSONArray(key)
            if (col == null || units.optString(key) != unit || col.length() != times.size)
                return List(times.size) { null }
            return List(times.size) { (col.opt(it) as? Number)?.toDouble()?.takeIf { v -> v in min..max } }
        }
    }
}

internal object CoastRequests {
    private val query = "latitude=" + coastSites.joinToString(",") { it.lat.toString() } +
        "&longitude=" + coastSites.joinToString(",") { it.lon.toString() } +
        "&timeformat=unixtime&cell_selection=sea&forecast_hours=73&past_hours=48"
    val wind = "https://api.open-meteo.com/v1/forecast?" + query +
        "&hourly=wind_speed_10m,wind_direction_10m,wind_gusts_10m,pressure_msl,visibility,precipitation_probability" +
        "&models=ecmwf_ifs,gfs_global&wind_speed_unit=kn"
    val sea = "https://marine-api.open-meteo.com/v1/marine?" + query +
        "&hourly=wave_height,wave_direction,wave_period,swell_wave_height,swell_wave_period," +
        "swell_wave_direction,sea_level_height_msl,ocean_current_velocity,ocean_current_direction," +
        "sea_surface_temperature&models=best_match,ecmwf_wam,meteofrance_wave"
}
