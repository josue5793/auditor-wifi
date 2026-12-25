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
import androidx.compose.material.icons.filled.Devices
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
fun ScanScreen(networks: List<WifiNetwork>, info: ConnectionInfo) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenHeader(Tab.ESCANEO.icon, "Redes cercanas (${networks.size})", "Vecinos, canales e interferencia") }
        item { ChannelChart(networks, "2.4 GHz") }
        item { ChannelChart(networks, "5 GHz") }
        if (networks.isEmpty()) item { Text("Pulsa Auditar para escanear. Android limita los escaneos seguidos; si no aparecen redes, espera unos segundos.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(networks) { net ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
                Column(Modifier.padding(14.dp)) {
                    Row {
                        Text(net.ssid, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (net.bssid.equals(info.bssid, true)) Text("CONECTADA", color = Green, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Text("${net.band} · Canal ${net.channel} · ${net.channelWidthMhz} MHz · ${net.security}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    Text("${net.bssid} · ${net.rssi} dBm", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { net.qualityPercent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (net.rssi >= -67) Green else if (net.rssi >= -75) Yellow else Red,
                    )
                }
            }
        }
    }
}

@Composable
fun ChannelChart(networks: List<WifiNetwork>, band: String) {
    val scores = channelScores(networks, band)
    val best = scores.minByOrNull { it.value }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
        Column(Modifier.padding(14.dp)) {
            Text("Saturación $band", fontWeight = FontWeight.Bold)
            if (best != null) Text("Canal recomendado: ${best.key}", color = Green, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            val visible = if (band == "2.4 GHz") scores else scores.entries.sortedByDescending { it.value }.take(8).associate { it.key to it.value }
            val max = (visible.values.maxOrNull() ?: 1).coerceAtLeast(1)
            val barColor = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                val entries = visible.entries.sortedBy { it.key }
                if (entries.isEmpty()) return@Canvas
                val barWidth = size.width / entries.size
                entries.forEachIndexed { index, entry ->
                    val h = (entry.value.toFloat() / max) * (size.height - 18f)
                    drawRect(
                        color = if (entry.key == best?.key) Green else barColor,
                        topLeft = Offset(index * barWidth + 3f, size.height - 18f - h),
                        size = androidx.compose.ui.geometry.Size(barWidth - 6f, h.coerceAtLeast(2f)),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                visible.keys.sorted().forEach { Text("$it", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
