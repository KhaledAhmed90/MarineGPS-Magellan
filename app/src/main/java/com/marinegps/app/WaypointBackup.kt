package com.marinegps.app

import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import org.json.JSONObject

// Keep the waypoint wire format compatible with the existing offline JSON importer.
internal const val WAYPOINT_BACKUP_LIMIT = 8_000_000
internal data class WaypointSnapshot(val savedAt: Long, val points: List<Waypoint>)

internal fun encodeWaypoints(points: List<Waypoint>, savedAt: Long): ByteArray {
    require(points.isNotEmpty() && savedAt > 0)
    val data = TransferData(points.map {
        TransferPoint(it.name, it.latitude, it.longitude, it.notes, it.createdAt, it.category, it.accuracy)
    }, emptyList())
    val bytes = JSONObject(backup(data)).put("type", "MarineGPS.waypoints")
        .put("savedAt", savedAt).put("count", points.size).toString().toByteArray()
    require(bytes.size <= WAYPOINT_BACKUP_LIMIT)
    // Verify a lossless round trip before offering this snapshot for upload.
    require(decodeWaypoints(bytes).points == points.map { it.copy(id = 0) })
    return bytes
}

internal fun decodeWaypoints(bytes: ByteArray): WaypointSnapshot {
    require(bytes.size in 1..WAYPOINT_BACKUP_LIMIT)
    val raw = bytes.decodeToString(throwOnInvalidSequence = true)
    val obj = JSONObject(raw)
    require(obj.getString("type") == "MarineGPS.waypoints" && obj.getInt("version") == 1)
    val savedAt = obj.getLong("savedAt").also { require(it > 0) }
    val array = obj.getJSONArray("waypoints")
    require(array.length() > 0 && array.length() == obj.getInt("count"))
    val points = List(array.length()) { index ->
        val row = array.getJSONObject(index)
        val lat = (row.get("lat") as Number).toDouble()
        val lon = (row.get("lon") as Number).toDouble()
        require(validCoordinates(lat, lon))
        val name = (row.get("name") as String).also { require(it.isNotBlank()) }
        val created = row.getLong("time").also { require(it >= 0) }
        val accuracy = if (row.isNull("accuracy")) null else row.getDouble("accuracy").toFloat().also {
            require(it.isFinite() && it >= 0f)
        }
        Waypoint(name = name, latitude = lat, longitude = lon, notes = row.get("notes") as String,
            category = row.get("category") as String, createdAt = created, accuracy = accuracy)
    }
    return WaypointSnapshot(savedAt, points)
}

internal fun waypointAdditions(existing: List<Waypoint>, incoming: List<Waypoint>): List<Waypoint> {
    fun key(point: Waypoint) = Triple(point.name, point.latitude, point.longitude)
    val known = existing.mapTo(HashSet(), ::key)
    return incoming.filter { known.add(key(it)) }.map { it.copy(id = 0) }
}

internal suspend fun WaypointDb.mergeWaypoints(snapshot: WaypointSnapshot): Int = withTransaction {
    // Recheck in the transaction in case the user saved a point after the preview.
    val dao = points()
    val additions = waypointAdditions(dao.observe().first(), snapshot.points)
    additions.forEach { dao.insert(it) }
    additions.size
}
