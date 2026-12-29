package com.marinegps.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun DriveBackupButton(enabled: Boolean, save: () -> Unit) {
    FilledTonalButton(onClick = save, enabled = enabled, contentPadding = PaddingValues(horizontal = 12.dp)) {
        val ink = LocalContentColor.current
        Canvas(Modifier.size(18.dp)) {
            val u = size.width / 24f
            fun line(x: Int, y: Int, a: Int, b: Int) =
                drawLine(ink, Offset(x * u, y * u), Offset(a * u, b * u), 2 * u, StrokeCap.Round)
            line(12, 3, 12, 15)
            line(6, 9, 12, 3)
            line(18, 9, 12, 3)
            line(4, 15, 4, 20)
            line(20, 15, 20, 20)
            line(4, 20, 20, 20)
        }
        Spacer(Modifier.width(6.dp))
        Text(if (LocalArabic.current) "حفظ في Google Drive" else "Save to Google Drive",
            style = MaterialTheme.typography.labelLarge)
    }
}

@Composable internal fun WaypointBackupCard(db: WaypointDb, points: List<Waypoint>, blocked: Boolean) {
    val ar = LocalArabic.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<WaypointSnapshot?>(null) }
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val enabled = !working && !blocked && pending == null

    fun runOperation(failure: String, operation: suspend () -> Unit) {
        if (working) return
        message = ""
        working = true
        scope.launch {
            try { operation() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = failure }
            finally { working = false }
        }
    }

    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runOperation(if (ar) "تعذّر قراءة نسخة المواقع. لم يتغير شيء." else "Could not read this backup. Nothing changed.") {
            pending = withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openInputStream(uri)).use { decodeWaypoints(readBounded(it)) }
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (ar) "مواقعي على Google Drive" else "Waypoints on Google Drive",
                style = MaterialTheme.typography.titleMedium)
            Text(if (ar) "للحفظ، حدّد المواقع من «إدارة المواقع». للاستعادة، اختر حسابك في Drive ثم ملف MarineGPS. يتضمن الملف إحداثيات المواقع المحددة وملاحظاتها."
                else "Select waypoints in Manage locations to back up their coordinates and notes. To restore, choose your Drive account and the MarineGPS file.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { read.launch(arrayOf("*/*")) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Text(if (ar) "استعادة المواقع من ملف" else "Restore waypoints from file")
            }
            if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
    pending?.let { snapshot ->
        val additions = remember(points, snapshot) { waypointAdditions(points, snapshot.points).size }
        val skipped = snapshot.points.size - additions
        val time = ltrValue((snapshot.savedAt / 1000).stamp())
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (ar) "استعادة مواقعي" else "Restore waypoints") },
            text = { Text(if (ar) "نسخة $time بتوقيت عدن\n\nمواقع جديدة • $additions\nمكررة • $skipped\n\nستُضاف المواقع الجديدة فقط. تبقى المواقع الحالية وملاحظاتها كما هي."
                else "Backup from $time (Aden)\n\nNew • $additions\nDuplicates • $skipped\n\nOnly new waypoints will be added. Existing waypoints and notes stay unchanged.") },
            confirmButton = {
                if (additions > 0) TextButton(enabled = !working && !blocked, onClick = {
                    pending = null
                    runOperation(if (ar) "تعذّرت الاستعادة. لم تتغيّر المواقع." else "Restore failed. No changes made.") {
                        val count = db.mergeWaypoints(snapshot)
                        message = if (ar) "تمت إضافة $count من المواقع." else "Added $count waypoints."
                    }
                }) { Text(if (ar) "استعادة" else "Restore") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(tr(if (additions == 0) "Close" else "Cancel")) } }
        )
    }
}
