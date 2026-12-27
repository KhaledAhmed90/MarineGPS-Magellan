package com.marinegps.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import kotlin.math.*

internal enum class MoonKind(val major: Boolean, val ar: String, val en: String) {
    UPPER(true,"عبور القمر العلوي","Upper transit"), LOWER(true,"عبور القمر السفلي","Lower transit"),
    RISE(false,"طلوع القمر","Moonrise"), SET(false,"غروب القمر","Moonset")
}
internal data class MoonWindow(val kind: MoonKind, val center: Long) {
    private val radius get() = if (kind.major) 3600 else 1800
    val start get() = center - radius
    val end get() = center + radius
    fun solar(sky: CoastSky) = listOfNotNull(sky.sunrise,sky.sunset).any { it in start..end }
    fun label(ar: Boolean) = if (ar) kind.ar else kind.en
}

internal fun Long.floorHour() = this - Math.floorMod(this,3600L)
internal fun Long.localHour() = Instant.ofEpochSecond(this).atOffset(adenZone).hour

internal fun nearestCoastSite(lat: Double, lon: Double): Int? {
    if (!validCoordinates(lat,lon)) return null
    val (i,meters) = coastSites.mapIndexed { i,p -> i to targetMetrics(lat,lon,p.lat,p.lon).meters }.minBy { it.second }
    return i.takeIf { meters <= 25000 }
}

internal fun JSONObject.optional(key: String) = optDouble(key,Double.NaN).takeIf { it.isFinite() }

// 'time' is the time fished, never the time the form was completed.
internal fun catchConditions(site: Int, time: Long, archive: CoastHistory, sky: CoastSky?, asOf:Long=time): JSONObject {
    val hour = time.floorHour()
    val result = JSONObject().put("site",site).put("hour",hour)
    if (sky != null) {
        result.put("phase",sky.phaseIndex).put("lit",sky.illuminated)
        result.put("sunrise",sky.sunrise).put("sunset",sky.sunset)
        result.put("moonrise",sky.moonrise).put("moonset",sky.moonset)
        val events = JSONArray()
        for (event in sky.events) {
            events.put(JSONObject().put("kind",event.kind.name).put("center",event.center))
            if (time in event.start until event.end) result.put("window",event.kind.name)
        }
        result.put("events",events)
    }
    val saved = archive[hour] ?: return result
    val w = saved.row
    val env = environment(archive,hour,asOf)
    result.put("download",saved.downloaded)
        .put("wind",w.strongerWind).put("from",w.from).put("gust",w.gustKn)
        .put("wave",w.rougherWave).put("waveFrom",w.waveFrom).put("period",w.periodS)
        .put("current",w.currentKmh).put("towards",w.currentTo).put("level",w.levelM)
        .put("temperature",w.tempC).put("pressure",w.pressure).put("tideRate",env.tideRate)
        .put("levelSpan",archive.levelSpan(hour.adenDate()))
        .put("delta3",env.pressure3).put("delta6",env.pressure6).put("anomaly3",env.unusual3)
        .put("anomaly6",env.unusual6).put("temp24",env.tempChange).put("tempAnomaly",env.tempAnomaly)
    return result
}

internal fun attachConditions(entry: JSONObject, site: Int, history: CoastHistory, sky: CoastSky?) {
    val stamp = entry.getLong("time")/1000
    val info = catchConditions(site,stamp,history,sky)
    entry.put("conditions",info)
    entry.put("pressureHpa",info.optional("pressure"))
}

internal fun validateConditions(o: JSONObject, time: Long) {
    require(o.getInt("site") in coastSites.indices && o.getLong("hour") == time.floorHour())
    require(o.toString().length < 2400)
    if (o.has("events")) {
        val events=o.getJSONArray("events")
        require(events.length() <= 8)
        for (i in 0 until events.length()) {
            val event=events.getJSONObject(i)
            MoonKind.valueOf(event.getString("kind"))
            require(event.getLong("center") in time-91000..time+91000)
        }
    }
    if (o.has("window")) MoonKind.valueOf(o.getString("window"))
    if (o.has("lit")) require(o.getInt("lit") in 0..100)
    if (o.has("phase")) require(o.getInt("phase") in 0..7)
    if (o.has("levelSpan")) require(o.getDouble("levelSpan") in 0.0..40.0)
    if (o.has("download")) require(o.getLong("download") > 0)
    for (field in listOf("pressure","temperature","current","towards","level","tideRate","wind","wave",
        "from","gust","period","waveFrom","delta3","delta6","anomaly3","anomaly6","temp24","tempAnomaly"))
        if (o.has(field)) require(o.getDouble(field).isFinite())
}

// A local comparison of effort-normalized catches. Never an inferred probability of feeding.
internal data class FishProfile(val species: String, val method: String, val depthBand: Int) {
    fun title(ar: Boolean) = listOf(species,method,when (depthBand) {
        0 -> if (ar) "حتى 20 م" else "≤20 m"
        1 -> if (ar) "21–50 م" else "21–50 m"
        2 -> if (ar) "أعمق من 50 م" else ">50 m"
        else -> ""
    }).filter { it.isNotBlank() }.joinToString(" · ")
}

internal data class CatchSample(val epoch: Long, val fish: Int, val minutes: Int, val conditions: JSONObject)

internal fun learningGroups(log: JSONArray, site: Int, now: Long): Map<FishProfile,List<CatchSample>> {
    val groups = mutableMapOf<FishProfile,MutableList<CatchSample>>()
    for (i in 0 until log.length()) {
        val e=log.optJSONObject(i) ?: continue
        val info=e.optJSONObject("conditions") ?: continue
        val effort=e.optInt("effortMin")
        val t=e.optLong("time")/1000
        val count=e.optInt("count",-1)
        if (info.optInt("site",-1)!=site || t !in 1 until now || count<0 ||
            effort !in 1..120 || e.optBoolean("approximate") || !info.has("download") ||
            !info.has("lit") || !info.has("current") || !info.has("tideRate") ||
            !info.has("temperature") || !info.has("pressure")) continue
        val species=e.optString("species").trim()
        if (species.isBlank() || species=="—") continue
        val depth=when(e.optInt("depthM",-1)) {
            in 1..20 -> 0
            in 21..50 -> 1
            in 51..1000 -> 2
            else -> -1
        }
        val profile=FishProfile(species,e.optString("method").trim(),depth)
        groups.getOrPut(profile){mutableListOf()}.add(CatchSample(t,count,effort,info))
    }
    return groups.mapValues { it.value.sortedBy { row -> row.epoch } }
}

// Units below are similarity scales, not biological thresholds. Subtract the usual
// same-hour pressure cycle. Missing anomalies never get counted as favorable.
private fun distance(a: JSONObject, b: JSONObject, withRange: Boolean): Double {
    fun diff(key:String, scale:Double): Double {
        val x=a.optional(key) ?: return .5
        val y=b.optional(key) ?: return .5
        return (abs(x-y)/scale).coerceAtMost(1.0)
    }
    val clock=abs(a.getLong("hour").localHour()-b.getLong("hour").localHour())
    val angle=abs((a.optional("towards") ?: 0.0)-(b.optional("towards") ?: 0.0))
    val direction=if (a.has("towards") && b.has("towards")) (1-cos(Math.toRadians(angle)))/2 else .5
    val moon=if(a.optString("window")==b.optString("window")) 0.0 else 1.0
    // Share the existing water-level term. Neither the folk name nor the
    // astronomical label is an additional predictor or a catch bonus.
    val trend = diff("tideRate", .4)
    val tide = if (withRange) {
        val x = a.getDouble("levelSpan")
        val y = b.getDouble("levelSpan")
        val rangeDifference = if (x == y) 0.0 else abs(x-y) / max(x,y)
        (trend + rangeDifference) / 2
    } else trend
    return (min(clock,24-clock)/12.0 + moon + diff("lit",100.0) +
        tide + (diff("current",3.704)+direction)/2 +
        (diff("anomaly3",3.0)+diff("anomaly6",4.0))/2 +
        (diff("temperature",4.0)+diff("tempAnomaly",2.0)+diff("temp24",1.0))/3)/7
}

internal class LocalPattern private constructor(
    private val samples: List<CatchSample>, val days: Int,
    val usesRange: Boolean, private val trendValidated: Boolean
) {
    private val typical = rate(samples)
    fun relative(info: JSONObject): Double? {
        if (!info.has("current") || !info.has("temperature") || !info.has("tideRate") ||
            !info.has("pressure") || !info.has("lit")) return null
        val withRange = usesRange && info.has("levelSpan")
        if (!withRange && !trendValidated) return null
        val local = estimate(samples,info,withRange) ?: return null
        return local / typical
    }
    companion object {
        private fun rate(rows: List<CatchSample>) = rows.sumOf { it.fish.toLong() }*60.0/rows.sumOf { it.minutes.toLong() }
        private fun estimate(rows: List<CatchSample>, info: JSONObject, withRange: Boolean): Double? {
            val near = rows.asSequence().filter { !withRange || it.conditions.has("levelSpan") }
                .map { it to distance(it.conditions,info,withRange) }.filter { it.second <= .42 }
                .sortedBy { it.second }.take(12).map { it.first }
                .toList()
            if (near.map { it.epoch.adenDate() }.distinct().size < 3) return null
            return rate(near)
        }
        fun train(samples: List<CatchSample>): LocalPattern? {
            val dates=samples.map { it.epoch.adenDate() }.distinct().sorted()
            if (dates.size<12 || samples.none { it.fish>0 }) return null
            // Hold back whole recent dates. An unhelpful comparison never alters the chart.
            val cutoff=dates[dates.size-4]
            val train=samples.filter { it.epoch.adenDate()<cutoff }
            if (train.none { it.fish>0 }) return null
            val average=rate(train)
            val recent = samples.filter { it.epoch.adenDate() >= cutoff }
            val baseline = recent.sumOf { abs(it.fish - average * it.minutes / 60) }
            fun error(withRange: Boolean): Double {
                var total = 0.0
                for (item in recent) {
                    val fit = estimate(train,item.conditions,withRange) ?: return Double.POSITIVE_INFINITY
                    total += abs(item.fish - fit * item.minutes / 60)
                }
                return total
            }
            val original = error(false)
            // Compare on identical held-out dates. Require eight earlier range dates
            // and four complete test dates. A tie keeps the simpler model.
            val enough = recent.all { it.conditions.has("levelSpan") } &&
                train.filter { it.conditions.has("levelSpan") }.map { it.epoch.adenDate() }.distinct().size >= 8
            val withRange = enough && original.isFinite() && error(true) < min(original, baseline)
            return if (withRange || original < baseline)
                LocalPattern(samples, dates.size, withRange, original < baseline) else null
        }
    }
}
