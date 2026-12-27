package com.marinegps.app

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class SavedHour(val row: CoastHour, val downloaded: Long)
internal typealias CoastHistory = Map<Long, SavedHour>

// One compact private file per public forecast site. No coordinates from catch logs or GPS.
internal class CoastArchive(private val folder: File) {
    private fun file(i: Int) = File(folder, "coast-history-v1-$i.gz")
    private fun read(i: Int): CoastHistory = runCatching {
        val f = file(i)
        require(f.length() in 1..500000L)
        DataInputStream(GZIPInputStream(f.inputStream().buffered())).use { input ->
            require(input.readInt() == i)
            val count = input.readInt()
            require(count in 1..940)
            buildMap {
                repeat(count) {
                    val time = input.readLong()
                    val saved = input.readLong()
                    require(time > 0 && time % 3600 == 0L && saved > 0)
                    fun d() = input.readDouble().takeIf { it.isFinite() }
                    put(time, SavedHour(CoastHour(time,d(),d(),d(),d(),d(),d(),d(),d(),d(),
                        d(),d(),d(),d(),d(),d(),d(),d(),d()), saved))
                }
            }
        }
    }.getOrDefault(emptyMap())

    fun history(i: Int, snapshot: CoastSnapshot?): CoastHistory {
        require(i in coastSites.indices)
        val previous = read(i)
        val series = snapshot?.sites?.getOrNull(i) ?: return previous
        val first = snapshot.updated - 35L * 86400
        val merged = previous.filterKeys { it >= first && it <= series.hours.last().epoch }.toMutableMap()
        for (hour in series.hours) {
            if ((merged[hour.epoch]?.downloaded ?: 0L) <= snapshot.updated)
                merged[hour.epoch] = SavedHour(hour, snapshot.updated)
        }
        return merged
    }

    // A replay of an old snapshot must not replace a newer download.
    fun record(snapshot: CoastSnapshot) = synchronized(lock) {
        snapshot.sites.indices.forEach { i ->
            val entries = history(i,snapshot)
            if (entries.values.any { it.downloaded > snapshot.updated }) return@forEach
            val tmp = File.createTempFile("hourly", ".tmp", folder)
            try {
                DataOutputStream(GZIPOutputStream(tmp.outputStream().buffered())).use { out ->
                    out.writeInt(i)
                    out.writeInt(entries.size)
                    for ((time,saved) in entries) {
                        out.writeLong(time)
                        out.writeLong(saved.downloaded)
                        with(saved.row) {
                            listOf(windKn,from,gustKn,gfsKn,waveM,waveFrom,periodS,wamM,swellM,swellFrom,
                                swellS,tempC,currentKmh,currentTo,levelM,pressure,visibilityM,rainChance)
                                .forEach { out.writeDouble(it ?: Double.NaN) }
                        }
                    }
                }
                Files.move(tmp.toPath(), file(i).toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING)
            } finally { tmp.delete() }
        }
    }

    private companion object { val lock = Any() }
}

internal fun medianOrNull(values: List<Double>): Double? {
    if (values.isEmpty()) return null
    val sorted = values.sorted()
    return (sorted[(sorted.size-1)/2] + sorted[sorted.size/2])/2
}

internal data class Environment(
    val tideRate: Double?, val pressure3: Double?, val pressure6: Double?,
    val unusual3: Double?, val unusual6: Double?, val tempChange: Double?, val tempAnomaly: Double?
)

// Baselines are computed only from prior days at the same local hour.
// Exclude future forecast rows from the reference history.
internal fun environment(history: CoastHistory, hour: Long, knownUntil: Long): Environment {
    fun at(t: Long) = history[t]?.row
    val h = at(hour)
    fun difference(a: Double?, b: Double?) = if (a != null && b != null) a-b else null
    val days = (1..14).map { hour-it*86400L }.filter { it < knownUntil }
    fun reference(values: List<Double>) = if (values.size >= 7) medianOrNull(values) else null
    fun change(t: Long, step: Int) = difference(at(t)?.pressure, at(t-step*3600L)?.pressure)
    fun anomaly(step: Int) = difference(change(hour,step),reference(days.mapNotNull { change(it,step) }))
    return Environment(
        h?.levelM?.let { difference(at(hour+3600)?.levelM,at(hour-3600)?.levelM)?.div(2) },
        change(hour,3), change(hour,6), anomaly(3), anomaly(6),
        difference(h?.tempC,at(hour-86400)?.tempC),
        difference(h?.tempC,reference(days.mapNotNull { at(it)?.tempC }))
    )
}
