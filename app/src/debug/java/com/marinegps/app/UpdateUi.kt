package com.marinegps.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

@Composable private fun updateModel(): UpdateModel {
    val activity = LocalActivity.current as ComponentActivity
    return remember(activity) { ViewModelProvider(activity)[UpdateModel::class.java] }
}

@Composable private fun UpdateIcon() {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(25.dp)) {
        val u = size.width / 24
        fun line(x: Int, y: Int, a: Int, b: Int) =
            drawLine(color, Offset(x * u, y * u), Offset(a * u, b * u), 2 * u, StrokeCap.Round)
        line(12, 3, 12, 15)
        line(7, 10, 12, 15)
        line(17, 10, 12, 15)
        line(4, 16, 4, 20)
        line(4, 20, 20, 20)
        line(20, 16, 20, 20)
    }
}

@Composable internal fun PreviewUpdateBanner(page: AppPage) {
    val activity = LocalActivity.current as ComponentActivity
    val model = updateModel()
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(model) {
        model.checkForUpdate()
        onStopOrDispose { }
    }
    val release = state.release ?: return
    if (state.hidden) return
    val ar = LocalArabic.current
    val recording by TrackHealth.state.collectAsStateWithLifecycle()
    val anchor by AnchorMonitor.state.collectAsStateWithLifecycle()
    val busy = recording.running || anchor.active
    val ready = state.file != null
    val downloading = state.phase == UpdatePhase.DOWNLOADING
    fun permitted() = activity.packageManager.canRequestPackageInstalls()
    fun install() {
        model.installerHandled()
        if (TrackHealth.state.value.running || AnchorMonitor.state.value.active || !permitted()) return
        val file = state.file ?: return
        if (!file.isFile) {
            model.download()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".files", file)
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        }.onFailure { model.installerHandled(failed = true) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (permitted()) install() else model.installerHandled()
    }
    // Never interrupt the compass, a chart, or active marine monitoring with an installer.
    val show = page in AppPage.tabs
    LaunchedEffect(state.launchInstaller) {
        if (state.launchInstaller) {
            model.installerHandled()
            if (show && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) install()
        }
    }
    if (!show) return
    val size = ltrValue(String.format(Locale.US, "%.1f MB", release.size / 1048576.0))
    val title = if (ar) "تحديث متاح • النسخة التجريبية ${release.number}" else "Update available • Preview ${release.number}"
    val message = when {
        downloading -> if (ar) "جارٍ تنزيل التحديث والتحقق منه" else "Downloading and verifying"
        state.phase == UpdatePhase.DOWNLOAD_FAILED ->
            if (ar) "تعذّر تنزيل التحديث أو التحقق منه. حاول مجددًا." else "Download or verification failed. Try again."
        busy -> if (ar) "أجّل التحديث حتى ينتهي تسجيل المسار أو تنبيه الرسو." else "Wait until recording or anchor monitoring ends."
        state.phase == UpdatePhase.INSTALL_FAILED ->
            if (ar) "تعذّر فتح شاشة التثبيت." else "Could not open the installer."
        ready && !permitted() ->
            if (ar) "تم التحقق من الملف. اسمح لهذا التطبيق بتثبيت التحديث من إعدادات أندرويد."
            else "Verified. Allow installs from this app in Android settings."
        ready -> if (ar) "تم التحقق من الملف وهو جاهز للتثبيت." else "Verified and ready to install."
        else -> if (ar) "حجم التنزيل $size" else "Download size $size"
    }
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                UpdateIcon()
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Text(message, style = MaterialTheme.typography.bodyMedium)
            if (downloading) {
                LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = model::cancelDownload) {
                    Text((if (ar) "إلغاء" else "Cancel") + " · " + ltrValue("${state.percent}%"))
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                if (!busy) {
                    Button(onClick = {
                        when {
                            !ready -> model.download()
                            permitted() -> install()
                            else -> runCatching {
                                permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.packageName)))
                            }.onFailure { model.installerHandled(failed = true) }
                        }
                    }) {
                        Text(when {
                            !ready -> if (ar) "تحديث الآن" else "Update now"
                            !permitted() -> if (ar) "السماح بالتثبيت" else "Allow installation"
                            else -> if (ar) "تثبيت التحديث" else "Install update"
                        })
                    }
                }
                TextButton(onClick = model::later) { Text(if (ar) "لاحقًا" else "Later") }
            }
        }
    }
}

@Composable internal fun PreviewUpdateSettings() {
    val model = updateModel()
    val state by model.state.collectAsStateWithLifecycle()
    val ar = LocalArabic.current
    val status = when (state.phase) {
        UpdatePhase.CHECKING -> if (ar) "جارٍ البحث عن تحديث…" else "Checking for updates…"
        UpdatePhase.CURRENT -> if (ar) "لديك أحدث نسخة تجريبية." else "Your preview is up to date."
        UpdatePhase.OFFLINE -> if (ar) "أنت غير متصل بالإنترنت." else "You are offline."
        UpdatePhase.CHECK_FAILED -> if (ar) "تعذّر البحث عن تحديث. حاول لاحقًا." else "Could not check. Try again later."
        UpdatePhase.UNSUPPORTED -> if (ar) "توقيع النسخة لا يطابق قناة التحديث." else "Different preview signing certificate."
        else -> null
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (ar) "البحث عن تحديث للتطبيق عند الفتح" else "Check for app updates on open", Modifier.weight(1f))
            Switch(checked = state.auto, onCheckedChange = model::automatic)
        }
        if (status != null) Text(status, style = MaterialTheme.typography.bodySmall)
        if (state.hidden || state.release == null) {
            OutlinedButton(onClick = { model.checkForUpdate(manual = true) }, enabled = state.phase != UpdatePhase.CHECKING) {
                Text(if (ar) "التحقق من تحديث التطبيق" else "Check for app updates")
            }
        }
    }
}
