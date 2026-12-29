package com.marinegps.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.*

internal class WaypointSaver(val busy: Boolean, val save: (List<Waypoint>) -> Unit)

private fun Context.openDrive(file: File, title: String) {
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file, title)
    startActivity(Intent(Intent.ACTION_SEND).apply {
        setPackage("com.google.android.apps.docs")
        type = "application/json"
        putExtra(Intent.EXTRA_TITLE, title)
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    })
}

// Register outside the selection toolbar so a picker result still works after rotation.
@Composable internal fun rememberWaypointSaver(): WaypointSaver {
    val context = LocalContext.current
    val ar = LocalArabic.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var staged by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var fallback by rememberSaveable { mutableStateOf(false) }
    val directory = File(context.cacheDir, "exports")
    val failed = if (ar) "لم يكتمل حفظ نسخة المواقع. المواقع الأصلية محفوظة على الهاتف."
        else "Could not save the backup. Your original waypoints are still on this phone."

    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = failed }
            finally { busy = false }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work {
            withContext(Dispatchers.IO) {
                val file = File(directory, staged)
                require(file.isFile && file.parentFile == directory)
                requireNotNull(context.contentResolver.openOutputStream(uri)).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                }
            }
            notice = if (ar) "تم حفظ الملف في الوجهة المختارة. تحقّق من اكتمال المزامنة في Drive."
                else "File saved to the selected destination. Check sync status in Drive."
        }
    }
    if (fallback) AlertDialog(
        onDismissRequest = { fallback = false },
        title = { Text(if (ar) "تعذّر فتح Google Drive" else "Google Drive unavailable") },
        text = { Text(if (ar) "يمكنك اختيار Drive من قائمة الملفات أو حفظ النسخة على الهاتف لرفعها لاحقًا."
            else "Choose Drive in the file picker or save the backup on this phone for later.") },
        confirmButton = { TextButton(onClick = {
            fallback = false
            runCatching { picker.launch(title) }.onFailure { notice = failed }
        }) { Text(if (ar) "اختيار مكان الحفظ" else "Choose destination") } },
        dismissButton = { TextButton(onClick = { fallback = false }) { Text(tr("Cancel")) } }
    )
    if (notice.isNotEmpty()) AlertDialog(onDismissRequest = { notice = "" },
        text = { Text(notice) }, confirmButton = { TextButton(onClick = { notice = "" }) { Text(tr("Close")) } })

    return WaypointSaver(busy) { selected ->
        work {
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.US))
            title = "MarineGPS-Waypoints-$stamp.json"
            val file = withContext(Dispatchers.IO) {
                val now = System.currentTimeMillis()
                val bytes = encodeWaypoints(selected, now)
                directory.mkdirs()
                directory.listFiles()?.filter { it.isFile && now - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
                File.createTempFile("MarineGPS-Waypoints-", ".json", directory).apply { writeBytes(bytes) }
            }
            staged = file.name
            // Only Drive receives the selected snapshot. Drive owns account choice, upload and sync.
            try { context.openDrive(file, title) }
            catch (_: ActivityNotFoundException) { fallback = true }
            catch (_: SecurityException) { fallback = true }
        }
    }
}
