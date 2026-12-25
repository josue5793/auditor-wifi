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
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.PlayArrow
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
fun CoverageScreen(
    running: Boolean,
    ssid: String,
    zoneName: String,
    onZoneNameChange: (String) -> Unit,
    currentSamples: List<CoverageSample>,
    zones: List<CoverageZone>,
    roaming: List<RoamingEvent>,
    lastSample: CoverageSample?,
    status: String,
    onStart: () -> Unit,
    onSaveZone: () -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit,
) {
    val currentZone = CoverageZone(zoneName.ifBlank { "Zona actual" }, currentSamples)
    val problemZones = CoverageLogic.problemZones(zones)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenHeader(Tab.RECORRIDO.icon, "Recorrido de cobertura", "Señal por zona caminando el sitio") }
        item {
            Text(
                "Camina por el sitio y marca cada zona (Sala, Patio, Aula 3). La app mide la conexión activa cada 2 segundos, sin escaneo completo y sin internet, para respetar los límites de Android.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
            )
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(CardRadius)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Red: $ssid", fontWeight = FontWeight.Bold)
                    if (running) {
                        val sample = lastSample
                        Text(
                            when {
                                sample == null -> "Tomando la primera medición…"
                                !sample.connected -> "Sin conexión wifi en este punto"
                                else -> "Señal actual: ${sample.rssi} dBm · ${sample.band} · Canal ${sample.channel} · Enlace ${sample.linkSpeedMbps} Mbps"
                            },
                            color = when {
                                sample?.connected != true -> Red
                                (sample.rssi ?: -100) >= -67 -> Green
                                (sample.rssi ?: -100) >= -75 -> Yellow
                                else -> Red
                            },
                            fontWeight = FontWeight.Bold,
                        )
                        if (sample?.connected == true) {
                            Text("AP actual: ${sample.bssid}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                        Text(
                            "Zona actual: ${currentSamples.size} mediciones" +
                                (currentZone.averageRssi?.let { " · promedio $it dBm · mínimo ${currentZone.minRssi} · máximo ${currentZone.maxRssi}" } ?: "") +
                                (currentZone.averageLatencyMs?.let { " · latencia media $it ms" } ?: ""),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                        )
                        OutlinedTextField(
                            value = zoneName,
                            onValueChange = onZoneNameChange,
                            label = { Text("Nombre de la zona") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = onSaveZone, enabled = currentSamples.isNotEmpty(), modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp), shape = RoundedCornerShape(InnerRadius)) {
                            Icon(Icons.Filled.AddLocationAlt, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Guardar zona y seguir caminando", fontWeight = FontWeight.Bold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onFinish,
                                enabled = zones.isNotEmpty() || currentSamples.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Terminar y guardar")
                            }
                            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Cancelar")
                            }
                        }
                        Text(status, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    } else {
                        Text(
                            "Al llegar a cada punto, espera unos segundos para juntar mediciones y guarda la zona con su nombre. Marca al menos 3 zonas para localizar puntos muertos.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                        )
                        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Route, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Iniciar recorrido", fontWeight = FontWeight.Bold)
                        }
                        if (zones.isNotEmpty()) {
                            Text("Último recorrido en pantalla: ${zones.size} zonas · ${problemZones.size} a atender", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        if (problemZones.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer), shape = RoundedCornerShape(InnerRadius)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Zonas a atender", fontWeight = FontWeight.Bold, color = Red)
                        Text(problemZones.joinToString(", ") { "${it.name} (${it.level.label})" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        items(zones) { zone -> CoverageZoneCard(zone) }
        if (roaming.isNotEmpty()) {
            item { Text("Cambios de AP (roaming)", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            items(roaming) { event ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(event.zoneName, fontWeight = FontWeight.Bold)
                        Text("${event.fromBssid} -> ${event.toBssid}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun CoverageZoneCard(zone: CoverageZone) {
    val color = when (zone.level) {
        CoverageLevel.BUENA -> Green
        CoverageLevel.REGULAR -> Yellow
        CoverageLevel.DEBIL -> Color(0xFFF97316)
        CoverageLevel.SIN_COBERTURA -> Red
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
        Row(Modifier.padding(14.dp)) {
            Box(Modifier.size(12.dp).background(color, RoundedCornerShape(6.dp)))
            Spacer(Modifier.size(10.dp))
            Column {
                Row {
                    Text(zone.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(zone.level.label.uppercase(), color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Text(
                    zone.averageRssi?.let {
                        "Promedio $it dBm · Mínimo ${zone.minRssi} dBm · Máximo ${zone.maxRssi} dBm"
                    } ?: "Sin mediciones conectadas",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                )
                Text(
                    "${zone.samples.size} mediciones · ${zone.disconnectedCount} sin conexión" +
                        (zone.averageLatencyMs?.let { " · Latencia media $it ms" } ?: ""),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                )
            }
        }
    }
}
