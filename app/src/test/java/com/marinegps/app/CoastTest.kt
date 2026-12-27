package com.marinegps.app

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

class CoastTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = Instant.parse("2026-12-24T20:17:00Z").epochSecond
    private val start = now / 3600 * 3600 - 10800
    private val wind = "wind_speed_10m_ecmwf_ifs"
    private val wave = "wave_height_meteofrance_wave"

    private fun batch(marine: Boolean, shift: Int = 0, edit: (JSONObject) -> Unit = {}): String {
        val key = if (marine) wave else wind
        val raw = JSONArray()
        coastSites.forEachIndexed { i, loc ->
            val units = JSONObject().put("time", "unixtime").put(key, if (marine) "m" else "kn")
            val data = JSONObject().put("time", JSONArray(List(76) { start + (it + shift) * 3600 }))
                .put(key, JSONArray(List(76) { if (marine) 0.5 else 10.0 + i }))
            val obj = JSONObject().put("utc_offset_seconds", 0).put("latitude", loc.lat)
                .put("longitude", loc.lon).put("hourly_units", units).put("hourly", data)
            if (i > 0) obj.put("location_id", i)
            if (i == 1) edit(obj)
            raw.put(obj)
        }
        return raw.toString()
    }

    private fun good() = CoastPayload(batch(false), batch(true))
    private fun file() = File(folder.root, "coast.json")

    @Test fun foregroundRefreshRequiresConnectivityAndHonorsSettings() {
        assertEquals(CoastStatus.UPDATING, refreshStatus(connected = true, auto = true, manual = false))
        assertEquals(CoastStatus.PAUSED, refreshStatus(connected = true, auto = false, manual = false))
        assertEquals(CoastStatus.UPDATING, refreshStatus(connected = true, auto = false, manual = true))
        for (auto in listOf(true, false)) for (manual in listOf(true, false))
            assertEquals(CoastStatus.OFFLINE, refreshStatus(connected = false, auto = auto, manual = manual))
    }

    @Test fun currentHourSurvivesRestartAndExpires() {
        val saved = CoastCache(file()).save(good(), now)
        val loaded = CoastCache(file()).load()!!
        assertEquals(saved, loaded)
        assertEquals(15, loaded.sites.size)
        val series = loaded.sites[1]
        val rows = series.remaining(now)
        assertEquals(73, rows.size)
        assertEquals("2026-12-24 11:00 PM", rows.first().epoch.stamp())
        assertEquals("2026-12-25 12:00 AM", rows[1].epoch.stamp())
        assertNull(rows.first().gustKn)
        assertEquals(11.0, rows.first().windKn!!, 0.0)
        assertTrue(series.remaining(rows.last().epoch + 3600).isEmpty())
        assertTrue(series.remaining(start - 1).isEmpty())
    }

    @Test fun warningUsesOnlyLastSuccessfulTimestampInBothLanguages() {
        val state = CoastState(status = CoastStatus.OFFLINE)
        assertTrue(coastWarning(state, true)!!.contains("لا يوجد تحديث"))
        assertTrue(coastWarning(state, false)!!.contains("No forecast saved"))
        assertNull(coastWarning(state.copy(status = CoastStatus.READY), false))
        val saved = state.copy(snapshot = good().parse(now))
        assertTrue(coastWarning(saved, true)!!.contains("أنت غير متصل"))
        assertTrue(coastWarning(saved, true)!!.endsWith(ltrValue("11:17 PM")+"\n"+ltrValue("2026-12-24")))
        val fail = coastWarning(saved.copy(status = CoastStatus.FAILED), false)!!
        assertTrue(fail.contains("failed") && !fail.contains("offline"))
        assertTrue(fail.endsWith(ltrValue("11:17 PM")+"\n"+ltrValue("2026-12-24")))
    }

    @Test fun emptyOrDamagedCacheNeverBlocksStartup() {
        assertNull(CoastCache(file()).load())
        file().writeText("{bad")
        assertNull(CoastCache(file()).load())
        assertNotNull(CoastCache(file()).save(good(), now))
    }

    @Test fun transportFailureDoesNotReplaceLastSuccess() {
        val cache = CoastCache(file())
        val before = cache.save(good(), now)
        val failed = runCatching {
            runBlocking {
                updateCoast(cache, { if (it == CoastRequests.wind) batch(false) else throw IOException() }, { now + 50 })
            }
        }
        assertTrue(failed.isFailure)
        assertEquals(before, CoastCache(file()).load())
    }

    @Test fun refreshFetchesOnlyFixedRequestsAndAdvancesTime() {
        val seen = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val cache = CoastCache(file())
        cache.save(good(), now)
        val snapshot = runBlocking {
            updateCoast(cache, { url ->
                seen.add(url)
                batch(url == CoastRequests.sea)
            }, { now + 5 })
        }
        assertEquals(setOf(CoastRequests.wind, CoastRequests.sea), seen.toSet())
        assertEquals(2, seen.size)
        assertEquals(now + 5, snapshot.updated)
        assertEquals(snapshot, cache.load())
    }

    @Test fun malformedBatchesDoNotOverwriteValidCache() {
        val cache = CoastCache(file())
        val before = cache.save(good(), now)
        val badResponses = listOf("[]", "{}", batch(true) { it.put("location_id", 12) },
            batch(true) { it.put("utc_offset_seconds", 10800) },
            batch(true) { it.put("latitude", 0) },
            batch(true) { it.getJSONObject("hourly_units").put(wave, "ft") },
            batch(true) { it.getJSONObject("hourly").getJSONArray("time").put(9, 0) },
            batch(true) { it.getJSONObject("hourly").put(wave, JSONArray(List(76) { 0 })) },
            batch(true) { it.getJSONObject("hourly").getJSONArray(wave).put(4, JSONObject.NULL) })
        for (bad in badResponses) {
            assertTrue(runCatching { cache.save(CoastPayload(batch(false), bad), now + 10) }.isFailure)
        }
        assertEquals(before, cache.load())
    }

    @Test fun crossingAnHourBoundaryAlignsUtc() {
        val result = CoastPayload(batch(false), batch(true, shift = 1)).parse(now)
        assertEquals(start + 3600, result.sites[0].hours.first().epoch)
        assertEquals(73, result.sites[0].remaining(now).size)
    }

    @Test fun peaksDoNotBridgeMissingHours() {
        val base = good().parse(now).sites[0]
        val levels = listOf(0.0, 1.0, 0.0, null, -1.0, 0.0)
        val series = base.copy(hours = levels.mapIndexed { i,v -> base.hours[i].copy(levelM = v) })
        assertEquals(listOf(series.hours[1] to true), series.turns(now.adenDate()))
    }

    @Test fun offlineAstronomyHandlesADayWithoutMoonset() {
        val day = coastSky(coastSites[0], LocalDate.of(2026,12,17))
        assertEquals("11:59 AM", day.moonrise!!.clock())
        assertNull(day.moonset)
        val full = coastSky(coastSites[0], LocalDate.of(2026,12,24))
        assertEquals("6:11 PM", full.moonrise!!.clock())
        assertEquals("6:30 AM", full.moonset!!.clock())
        assertTrue(full.illuminated >= 99)
        assertTrue(full.sunset!! > full.sunrise!!)
    }

    @Test fun fishingComparisonNeedsCompleteFutureDaylightHours() {
        val rows = good().parse(now).sites[0].hours.mapIndexed { i, h ->
            h.copy(currentKmh = 0.4, wamM = 0.8, periodS = 6.0, gustKn = 12.0, gfsKn = if (i in 5..6) 8.0 else 22.0)
        }
        val sky = CoastSky(rows[0].epoch, rows[9].epoch, null, null, 0, 0)
        fun calmerWindow(data: List<CoastHour>, daylight: CoastSky, t: Long) =
            fishingReport(data, rows[5].epoch.adenDate(), daylight, t, false).peaks.firstOrNull()?.start
        assertEquals(rows[5].epoch, calmerWindow(rows, sky, now))
        assertNull(calmerWindow(rows, sky, rows[7].epoch))
        assertNull(calmerWindow(rows.map { it.copy(gfsKn = null) }, sky, now))
    }

    @Test fun catchRateIncludesZeroCatchEffortAndFiltersOtherSites() {
        fun entry(id: Int, n: Int, lon: Double) = JSONObject().put("id", id.toString())
            .put("species","fish").put("time",now*1000).put("count",n).put("method","line")
            .put("effortMin", 60).put("lat",12.74).put("lon",lon)
        val list = JSONArray().put(entry(1,4,45.08)).put(entry(2,0,45.08)).put(entry(3,8,46.75))
            .put(entry(4,1,45.08).apply { remove("effortMin") })
        assertEquals(CatchHistory(2,4,120), catchHistory(validateCatchEntries(list), coastSites[0],23))
        assertEquals(0, catchHistory(list,coastSites[0],1).trips)
        assertTrue(runCatching { validateCatchEntries(JSONArray().put(entry(5,0,45.0).put("effortMin",0))) }.isFailure)
    }
}
