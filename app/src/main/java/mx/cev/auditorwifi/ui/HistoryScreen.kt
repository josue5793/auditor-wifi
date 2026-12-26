package mx.cev.auditorwifi

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.OutlinedTextField
import mx.cev.auditorwifi.core.DeviceAliasStorage
import mx.cev.auditorwifi.core.TrafficSample
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import mx.cev.auditorwifi.core.AuditComparisonLogic
import mx.cev.auditorwifi.core.AuditSnapshot
import mx.cev.auditorwifi.core.AuditStorage
import mx.cev.auditorwifi.core.ChangeDirection
import mx.cev.auditorwifi.core.ConnectionInfo
import mx.cev.auditorwifi.core.CoverageLevel
import mx.cev.auditorwifi.core.CoverageLogic
import mx.cev.auditorwifi.core.CoverageSample
import mx.cev.auditorwifi.core.CoverageStorage
import mx.cev.auditorwifi.core.CoverageWalk
import mx.cev.auditorwifi.core.CoverageZone
import mx.cev.auditorwifi.core.RoamingEvent
import mx.cev.auditorwifi.core.Diagnosis
import mx.cev.auditorwifi.core.Finding
import mx.cev.auditorwifi.core.LanDevice
import mx.cev.auditorwifi.core.MeasurementNotes
import mx.cev.auditorwifi.core.NetworkEngine
import mx.cev.auditorwifi.core.PingState
import mx.cev.auditorwifi.core.PingStats
import mx.cev.auditorwifi.core.ProbeResult
import mx.cev.auditorwifi.core.ReportPdf
import mx.cev.auditorwifi.core.Severity
import mx.cev.auditorwifi.core.AppThemes
import mx.cev.auditorwifi.core.ThemePrefs
import mx.cev.auditorwifi.core.WifiNetwork
import mx.cev.auditorwifi.core.channelScores
import mx.cev.auditorwifi.update.UpdateManager
import mx.cev.auditorwifi.update.UpdateState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


@Composable
fun HistoryScreen(
    history: List<AuditSnapshot>,
    walks: List<CoverageWalk>,
    onClear: () -> Unit,
    onClearWalks: () -> Unit,
    onShareWalk: (CoverageWalk) -> Unit,
    onSaveChangeNote: (Long, String) -> Unit = { _, _ -> },
    onShareComparison: (AuditSnapshot, AuditSnapshot, String) -> Unit = { _, _, _ -> },
) {
    val format = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX")) }
    var expandedWalkId by remember { mutableStateOf<Long?>(null) }
    // Comparación antes/después (#15): tocar dos auditorías abre la vista
    // comparativa de inmediato (2 toques); la más antigua es el «antes».
    var selectedIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var showComparison by remember { mutableStateOf(false) }
    val selected = history.filter { it.id in selectedIds }
    if (showComparison && selected.size == 2) {
        val (before, after) = AuditComparisonLogic.chronological(selected[0], selected[1])
        ComparisonView(
            before = before,
            after = after,
            format = format,
            onBack = { showComparison = false },
            onClearSelection = {
                selectedIds = emptyList()
                showComparison = false
            },
            onSaveChangeNote = onSaveChangeNote,
            onShareComparison = onShareComparison,
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ScreenHeader(Icons.Filled.Route, "Recorridos de cobertura", "Zonas, roaming y PDF por recorrido") }
                if (walks.isNotEmpty()) TextButton(onClick = onClearWalks, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.size(4.dp)); Text("Borrar") }
            }
        }
        if (walks.isEmpty()) item { Text("Todavía no hay recorridos guardados. Haz uno en la pestaña Recorrido.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(walks) { walk ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text(walk.ssid, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("${walk.score}/100", color = if (walk.score >= 80) Green else if (walk.score >= 55) Yellow else Red, fontWeight = FontWeight.Bold)
                    }
                    Text(format.format(Date(walk.timestamp)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Text(
                        "${walk.zones.size} zonas · ${walk.sampleCount} mediciones · ${walk.problemZones.size} a atender · ${walk.roamingEvents.size} cambios de AP",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { expandedWalkId = if (expandedWalkId == walk.id) null else walk.id }) {
                            Text(if (expandedWalkId == walk.id) "Ocultar zonas" else "Ver zonas")
                        }
                        OutlinedButton(onClick = { onShareWalk(walk) }) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                            Spacer(Modifier.size(6.dp))
                            Text("PDF")
                        }
                    }
                    if (expandedWalkId == walk.id) {
                        walk.zones.forEach { zone -> CoverageZoneCard(zone) }
                        walk.roamingEvents.forEach { event ->
                            Text("Cambio de AP en ${event.zoneName}: ${event.fromBssid} -> ${event.toBssid}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ScreenHeader(Tab.HISTORIAL.icon, "Historial de auditorías", "Resultados guardados de auditorías") }
                if (history.isNotEmpty()) TextButton(onClick = {
                    selectedIds = emptyList()
                    onClear()
                }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.size(4.dp)); Text("Borrar") }
            }
        }
        if (history.isEmpty()) {
            item { Text("Todavía no hay auditorías guardadas.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else if (history.size < 2) {
            item { Text("Guarda otra auditoría para poder comparar antes/después.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            item {
                Text(
                    when (selectedIds.size) {
                        0 -> "Toca dos auditorías para compararlas antes/después."
                        1 -> "Una elegida. Toca la segunda auditoría para ver la comparación."
                        else -> "Dos elegidas."
                    },
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        items(history) { item ->
            val isSelected = item.id in selectedIds
            val badge = if (isSelected && selected.size == 2) {
                if (item.id == AuditComparisonLogic.chronological(selected[0], selected[1]).first.id) "ANTES" else "DESPUÉS"
            } else if (isSelected) {
                "ELEGIDA"
            } else {
                null
            }
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                ),
                shape = RoundedCornerShape(InnerRadius),
                border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.fillMaxWidth().clickable {
                    selectedIds = when {
                        isSelected -> selectedIds - item.id
                        selectedIds.size < 2 -> selectedIds + item.id
                        else -> listOf(selectedIds[1], item.id)
                    }
                    if (selectedIds.size == 2) showComparison = true
                },
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.ssid, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (badge != null) {
                            StatusPill(badge)
                            Spacer(Modifier.size(8.dp))
                        }
                        Text("${item.score}/100", color = if (item.score >= 80) Green else if (item.score >= 55) Yellow else Red, fontWeight = FontWeight.Bold)
                    }
                    Text(format.format(Date(item.timestamp)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Text(item.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${item.networksCount} redes · ${item.devicesCount} dispositivos", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    if (item.changeNote.isNotBlank()) {
                        Text("Cambio: ${item.changeNote}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

/** Vista comparativa antes/después de dos auditorías guardadas (#15). */
@Composable
private fun ComparisonView(
    before: AuditSnapshot,
    after: AuditSnapshot,
    format: SimpleDateFormat,
    onBack: () -> Unit,
    onClearSelection: () -> Unit,
    onSaveChangeNote: (Long, String) -> Unit,
    onShareComparison: (AuditSnapshot, AuditSnapshot, String) -> Unit,
) {
    var note by remember(after.id) { mutableStateOf(after.changeNote) }
    var noteSaved by remember(after.id) { mutableStateOf(false) }
    val comparison = AuditComparisonLogic.compare(before, after, note)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            TextButton(onClick = onBack, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("← Volver al historial")
            }
            ScreenHeader(Tab.HISTORIAL.icon, "Antes / después", "Comparación de dos auditorías")
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Column(Modifier.weight(1f)) {
                            StatusPill("ANTES")
                            Text(before.ssid, fontWeight = FontWeight.Bold)
                            Text(format.format(Date(before.timestamp)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            Text("${before.score}/100", fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            StatusPill("DESPUÉS")
                            Text(after.ssid, fontWeight = FontWeight.Bold)
                            Text(format.format(Date(after.timestamp)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            Text("${after.score}/100", fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(comparison.verdict, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (!comparison.sameSsid) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = RoundedCornerShape(InnerRadius)) {
                    Text(
                        "Aviso: las auditorías son de redes distintas (${before.ssid} y ${after.ssid}). " +
                            "Puedes compararlas de todos modos, pero los deltas son solo referenciales.",
                        Modifier.padding(14.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(Icons.Filled.History, "Cambio realizado")
                    OutlinedTextField(
                        value = note,
                        onValueChange = {
                            note = it
                            noteSaved = false
                        },
                        label = { Text("Qué se cambió entre ambas") },
                        placeholder = { Text("AP movido al pasillo, canal 6 → 1…") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = {
                            onSaveChangeNote(after.id, note)
                            noteSaved = true
                        }) {
                            Text("Guardar nota")
                        }
                        if (noteSaved) {
                            Text("Nota guardada", color = Green, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text("Métrica", Modifier.weight(1.3f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Antes", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Después", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text("Cambio", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    comparison.rows.forEach { row ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f))
                        val (arrow, color) = when (row.direction) {
                            ChangeDirection.IMPROVED -> "↑" to Green
                            ChangeDirection.WORSENED -> "↓" to Red
                            ChangeDirection.SAME -> "→" to MaterialTheme.colorScheme.onSurfaceVariant
                            ChangeDirection.UNKNOWN -> "·" to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(row.label, Modifier.weight(1.3f), fontSize = 13.sp)
                            Text(row.beforeText, Modifier.weight(1f), fontSize = 13.sp)
                            Text(row.afterText, Modifier.weight(1f), fontSize = 13.sp)
                            Text(
                                "$arrow ${row.deltaText}",
                                Modifier.weight(1f),
                                color = color,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onShareComparison(before, after, note) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text("Compartir PDF")
                }
                OutlinedButton(onClick = onClearSelection) {
                    Text("Otra comparación")
                }
            }
        }
    }
}
