package com.marinegps.app

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import javax.net.ssl.HttpsURLConnection

internal enum class CoastStatus { LOADING, UPDATING, READY, OFFLINE, FAILED, PAUSED }
internal data class CoastState(
    val snapshot: CoastSnapshot? = null,
    val status: CoastStatus = CoastStatus.LOADING,
    val site: Int = 1,
    val auto: Boolean = true,
    val opening: Long = 0,
    val currents: DepthForecast? = null
)

internal fun refreshStatus(connected: Boolean, auto: Boolean, manual: Boolean) = when {
    !connected -> CoastStatus.OFFLINE
    !auto && !manual -> CoastStatus.PAUSED
    else -> CoastStatus.UPDATING
}

// A write is committed only after validating both responses. Failed refreshes cannot advance the timestamp.
internal class CoastCache(private val file: File) {
    fun load(): CoastSnapshot? = runCatching {
        require(file.length() in 1L..2_000_000L)
        CoastPayload.restore(file.readText())
    }.getOrNull()

    fun save(payload: CoastPayload, updated: Long): CoastSnapshot {
        val snapshot = payload.parse(updated)
        val content = payload.encode(updated).toByteArray()
        require(content.size <= 2_000_000)
        val tmp = File.createTempFile("coast", ".tmp", file.parentFile)
        try {
            tmp.outputStream().use { it.write(content); it.fd.sync() }
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
        return snapshot
    }
}

internal fun fetchCoast(url: String): String {
    require(url == CoastRequests.wind || url == CoastRequests.sea)
    val connection = URL(url).openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "MarineGPS/1.1 (https://github.com/KhaledAhmed90/MarineGPS-Magellan)")
        if (connection.responseCode != 200) throw IOException("Forecast unavailable")
        return connection.inputStream.use { readBounded(it).also { b -> require(b.size <= 900_000) }.toString(Charsets.UTF_8) }
    } finally {
        connection.disconnect()
    }
}

internal suspend fun updateCoast(
    cache: CoastCache,
    fetch: (String) -> String = ::fetchCoast,
    clock: () -> Long = { Instant.now().epochSecond }
): CoastSnapshot = withContext(Dispatchers.IO) {
    val payload = withTimeout(30_000L) {
        val wind = async { fetch(CoastRequests.wind) }
        val sea = async { fetch(CoastRequests.sea) }
        CoastPayload(wind.await(), sea.await())
    }
    ensureActive()
    cache.save(payload, clock())
}

internal fun ConnectivityManager?.hasInternet(): Boolean = runCatching {
    val caps = this?.getNetworkCapabilities(activeNetwork)
    caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}.getOrDefault(false)

internal class CoastModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("coast_settings", 0)
    private val fishing = app.getSharedPreferences("marine_fishing",0)
    private val cache = CoastCache(File(app.filesDir, "coast-v1.json"))
    private val archive = CoastArchive(app.filesDir)
    private val depthFile = File(app.filesDir,"coast-layers-v1.bin")
    private var depthJob: Job? = null
    private var lastDepthCheck = 0L
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val current = MutableStateFlow(CoastState(
        site = prefs.getInt("site", 1).takeIf { it in coastSites.indices } ?: 1,
        auto = prefs.getBoolean("auto", true)
    ))
    val state = current.asStateFlow()
    private var visible = false
    private var online = false
    private var loaded = false
    private var registered = false
    private var pending: Job? = null
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = networkChanged()
        override fun onLost(network: Network) = networkChanged()
    }

    init {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                cache.load()?.also { runCatching { archive.record(it) } }
            }
            val layers=withContext(Dispatchers.IO) { Hycom.load(depthFile,Instant.now().epochSecond) }
            current.value = current.value.copy(snapshot = saved,currents=layers)
            loaded = true
            if (visible) refresh()
        }
    }

    private fun connected() = connectivity.hasInternet()

    private fun refreshLayers(manual: Boolean) {
        val now=Instant.now().epochSecond
        val delay=if (current.value.currents==null) 900L else 21600L
        if (depthJob?.isActive==true || (!manual && now-lastDepthCheck in 0L until delay)) return
        lastDepthCheck=now
        val before=current.value.currents
        depthJob=viewModelScope.launch {
            // The optional current service never blocks or invalidates the coastal forecast.
            val updated=withContext(Dispatchers.IO) {
                runCatching { Hycom.update(depthFile,before,now) }.getOrNull()
            }
            if (updated!=null) current.value=current.value.copy(currents=updated)
        }
    }

    private fun networkChanged() {
        viewModelScope.launch {
            if (visible && connected() != online) refresh()
        }
    }

    fun open() {
        visible = true
        current.value = current.value.copy(opening = current.value.opening + 1)
        if (!registered) registered = runCatching {
            requireNotNull(connectivity).registerDefaultNetworkCallback(callback)
        }.isSuccess
        refresh()
    }

    fun close() {
        visible = false
        if (registered) runCatching { connectivity?.unregisterNetworkCallback(callback) }
        registered = false
    }

    override fun onCleared() { close() }

    fun select(index: Int) {
        if (index !in coastSites.indices) return
        prefs.edit().putInt("site", index).apply()
        current.value = current.value.copy(site = index)
    }

    fun setAuto(enabled: Boolean) {
        prefs.edit().putBoolean("auto", enabled).apply()
        current.value = current.value.copy(auto = enabled)
        refresh()
    }

    private suspend fun updatePendingEntries(snapshot: CoastSnapshot) {
        val before = fishing.getString("entries","[]") ?: return
        if (!before.contains("\"conditions\"")) return
        val result = withContext(Dispatchers.Default) {
            runCatching {
                val data = validateCatchEntries(org.json.JSONArray(before))
                if (fillMissing(data,snapshot)) data.toString() else null
            }.getOrNull()
        }
        if (result != null && before == fishing.getString("entries","[]"))
            fishing.edit().putString("entries",result).apply()
    }

    fun refresh(manual: Boolean = false) {
        online = connected()
        if (!loaded) return
        val next = refreshStatus(online, current.value.auto, manual)
        if (next != CoastStatus.UPDATING) {
            pending?.cancel()
            depthJob?.cancel()
            pending = null
            current.value = current.value.copy(status = next)
            return
        }
        if (pending?.isActive == true) return
        current.value = current.value.copy(status = CoastStatus.UPDATING)
        pending = viewModelScope.launch {
            try {
                val saved = updateCoast(cache)
                withContext(Dispatchers.IO) { runCatching { archive.record(saved) } }
                current.value = current.value.copy(snapshot = saved, status = CoastStatus.READY)
                refreshLayers(manual)
                updatePendingEntries(saved)
            } catch (e: Exception) {
                ensureActive()
                online = connected()
                current.value = current.value.copy(status = if (online) CoastStatus.FAILED else CoastStatus.OFFLINE)
            }
        }
    }
}
