package com.marinegps.app

import android.app.Application
import android.net.ConnectivityManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal enum class UpdatePhase {
    IDLE, CHECKING, OFFLINE, CURRENT, CHECK_FAILED, UNSUPPORTED, AVAILABLE,
    DOWNLOADING, DOWNLOAD_FAILED, READY, INSTALL_FAILED
}

internal data class UpdateState(
    val auto: Boolean,
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val release: PreviewRelease? = null,
    val percent: Int = 0,
    val file: File? = null,
    val hidden: Boolean = false,
    val launchInstaller: Boolean = false
)

internal class UpdateModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("preview_updates", 0)
    private val network = app.getSystemService(ConnectivityManager::class.java)
    private val current = MutableStateFlow(UpdateState(prefs.getBoolean("auto", true)))
    val state = current.asStateFlow()
    private var task: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            File(app.cacheDir, "preview-updates").listFiles()?.filter { file ->
                val code = file.name.removePrefix("preview-").removeSuffix(".apk").toIntOrNull()
                code != null && code <= BuildConfig.VERSION_CODE
            }?.forEach { it.delete() }
        }
    }

    fun automatic(value: Boolean) {
        prefs.edit().putBoolean("auto", value).apply()
        current.update { it.copy(auto = value) }
        if (value) checkForUpdate()
        else if (current.value.phase == UpdatePhase.CHECKING) {
            task?.cancel()
            current.value = UpdateState(false)
        }
    }

    fun checkForUpdate(manual: Boolean = false) {
        val old = current.value
        if (task?.isActive == true || (!manual && !old.auto)) return
        // Keep a verified download usable across a trip to Android settings and network loss.
        val ready = old.takeIf { it.file?.isFile == true }?.copy(hidden = false)
        if (!network.hasInternet()) {
            current.value = ready ?: UpdateState(old.auto, UpdatePhase.OFFLINE)
            return
        }
        current.value = ready ?: UpdateState(old.auto, UpdatePhase.CHECKING)
        task = viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val result = withContext(Dispatchers.IO) {
                    if (!app.hasPreviewIdentity()) UpdateState(old.auto, UpdatePhase.UNSUPPORTED)
                    else {
                        val latest = checkReleases()
                        when {
                            latest == null -> UpdateState(old.auto, UpdatePhase.CURRENT)
                            latest == ready?.release -> null // Keep the current installer state.
                            else -> UpdateState(old.auto, UpdatePhase.AVAILABLE, latest)
                        }
                    }
                }
                if (result != null) {
                    current.update { result.copy(auto = it.auto, hidden = it.hidden && !manual) }
                }
            } catch (_: Exception) {
                ensureActive()
                if (ready == null) current.update { it.copy(phase = UpdatePhase.CHECK_FAILED) }
            }
        }
    }

    fun later() = current.update { it.copy(hidden = true, launchInstaller = false) }

    fun download() {
        val release = current.value.release ?: return
        if (task?.isActive == true) return
        current.update { it.copy(phase = UpdatePhase.DOWNLOADING, file = null, percent = 0, hidden = false) }
        task = viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val file = withContext(Dispatchers.IO) {
                    app.downloadPreview(release) { percent ->
                        current.update { if (it.phase == UpdatePhase.DOWNLOADING) it.copy(percent = percent) else it }
                    }
                }
                current.update { it.copy(phase = UpdatePhase.READY, file = file, launchInstaller = true) }
            } catch (_: Exception) {
                ensureActive()
                current.update { it.copy(phase = UpdatePhase.DOWNLOAD_FAILED) }
            }
        }
    }

    fun cancelDownload() {
        task?.cancel()
        current.update { it.copy(phase = UpdatePhase.AVAILABLE, percent = 0) }
    }

    fun installerHandled(failed: Boolean = false) {
        current.update {
            it.copy(phase = if (failed) UpdatePhase.INSTALL_FAILED else UpdatePhase.READY, launchInstaller = false)
        }
    }
}
