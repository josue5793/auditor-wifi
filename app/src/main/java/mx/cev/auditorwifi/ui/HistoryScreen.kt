package mx.cev.auditorwifi

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import mx.cev.auditorwifi.core.AuditSnapshot
import mx.cev.auditorwifi.core.AuditStorage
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
) {
    val format = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX")) }
    var expandedWalkId by remember { mutableStateOf<Long?>(null) }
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
                if (history.isNotEmpty()) TextButton(onClick = onClear, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.size(4.dp)); Text("Borrar") }
            }
        }
        if (history.isEmpty()) item { Text("Todavía no hay auditorías guardadas.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(history) { item ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
                Column(Modifier.padding(14.dp)) {
                    Row {
                        Text(item.ssid, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("${item.score}/100", color = if (item.score >= 80) Green else if (item.score >= 55) Yellow else Red, fontWeight = FontWeight.Bold)
                    }
                    Text(format.format(Date(item.timestamp)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Text(item.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${item.networksCount} redes · ${item.devicesCount} dispositivos", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }
    }
}
