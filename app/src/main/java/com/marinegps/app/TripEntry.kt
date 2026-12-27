package com.marinegps.app

import java.time.Instant
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

internal fun adenTripTime(date: LocalDate, hour: Int, minute: Int) =
    date.atTime(hour,minute).toEpochSecond(adenZone)

internal fun preserveDateChange(epoch: Long,date: LocalDate): Long {
    val local=Instant.ofEpochSecond(epoch).atOffset(adenZone)
    return adenTripTime(date,local.hour,local.minute)
}

internal const val KEEP_PLACE = -2
internal const val USE_GPS = -1

// A delayed entry must never silently use the coordinates where the form is filled out.
internal fun resolveTripPlace(entry: JSONObject, old: JSONObject?, selection: Int,
                              delayed: Boolean, lat: Double?, lon: Double?): Int? {
    if (selection == KEEP_PLACE && old!=null) {
        for (field in listOf("lat","lon","areaOnly")) if(old.has(field)) entry.put(field,old.get(field))
        return old.optJSONObject("conditions")?.optInt("site")?.takeIf { it in coastSites.indices }
            ?: nearestCoastSite(old.optDouble("lat"),old.optDouble("lon"))
    }
    if (selection in coastSites.indices) {
        entry.put("areaOnly",true).put("lat",coastSites[selection].lat).put("lon",coastSites[selection].lon)
        return selection
    }
    if (!delayed && selection==USE_GPS && lat!=null && lon!=null && validCoordinates(lat,lon)) {
        entry.put("lat",lat).put("lon",lon)
        return nearestCoastSite(lat,lon)
    }
    return null
}

// Backfill only entries explicitly waiting for historical estimates. Never rewrite
// a saved set of conditions when a newer forecast is downloaded.
internal fun fillMissing(log: JSONArray, snapshot: CoastSnapshot): Boolean {
    var changed=false
    val histories=mutableMapOf<Int,CoastHistory>()
    for (i in 0 until log.length()) {
        val entry=log.getJSONObject(i)
        val info=entry.optJSONObject("conditions") ?: continue
        if (info.has("download")) continue
        val site=info.getInt("site")
        val time=entry.getLong("time")/1000
        val rows=histories.getOrPut(site) {
            snapshot.sites[site].hours.associate { it.epoch to SavedHour(it,snapshot.updated) }
        }
        if (rows[time.floorHour()]==null) continue
        val fields=catchConditions(site,time,rows,null)
        for (key in fields.keys()) info.put(key,fields.get(key))
        entry.put("pressureHpa",info.optional("pressure"))
        changed=true
    }
    return changed
}
