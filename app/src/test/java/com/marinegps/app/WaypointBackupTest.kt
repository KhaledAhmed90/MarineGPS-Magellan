package com.marinegps.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WaypointBackupTest {
    private val coast = Waypoint(89, "رأس صيرة ⛵", 12.771245678912, 45.038456789012,
        "Fishing", "صخر • عمق ٢٠ م\nوادي", 1773200012345, 1.25f)

    @Test fun preservesWaypointsOnlyWithoutLocalIds() {
        val points = listOf(coast, coast.copy(id = 5, name = "المرسى", accuracy = null))
        val file = encodeWaypoints(points, 123)
        val raw = file.decodeToString()
        val saved = decodeWaypoints(file)
        assertEquals(123L, saved.savedAt)
        assertEquals(points.map { it.copy(id = 0) }, saved.points)
        val data = restore(raw)
        assertEquals(2, data.points.size)
        assertTrue(data.tracks.isEmpty() && data.settings.isEmpty())
        val doc = JSONObject(raw)
        assertFalse(doc.has("catchEntries") || doc.has("legacyCatchLog"))
        assertFalse(doc.getJSONArray("waypoints").getJSONObject(0).has("id"))
    }

    @Test fun neverOverwritesEditedNotesOrDuplicatesImportedRows() {
        val edited = coast.copy(notes = "جديدة")
        val other = coast.copy(id = 93, longitude = 45.0385)
        val second = coast.copy(name = "نقطة أخرى")
        val incoming = listOf(coast, other, second, other)
        val add = waypointAdditions(listOf(edited), incoming)
        assertEquals(listOf(other.copy(id = 0), second.copy(id = 0)), add)
        assertTrue(waypointAdditions(listOf(edited) + add, incoming).isEmpty())
    }

    @Test fun rejectsEmptyInvalidAndIncompleteCopies() {
        assertTrue(runCatching { encodeWaypoints(emptyList(), 1) }.isFailure)
        val json = JSONObject(encodeWaypoints(listOf(coast), 2).decodeToString())
        val row = json.getJSONArray("waypoints").getJSONObject(0)
        fun rejected() = assertTrue(runCatching { decodeWaypoints(json.toString().toByteArray()) }.isFailure)
        json.put("count", 2)
        rejected()
        json.put("count", 1).put("type", "not-a-waypoint-backup")
        rejected()
        json.put("type", "MarineGPS.waypoints")
        row.put("lat", 100)
        rejected()
        row.put("lat", 13).put("accuracy", -1)
        rejected()
        assertTrue(runCatching { decodeWaypoints(ByteArray(WAYPOINT_BACKUP_LIMIT + 1)) }.isFailure)
    }
}
