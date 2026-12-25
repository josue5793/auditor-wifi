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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PowerSettingsNew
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
fun DevicesScreen(devices: List<LanDevice>, engine: NetworkEngine, onSaveAlias: ((LanDevice, String) -> Unit)? = null, onSaveManualType: ((LanDevice, mx.cev.auditorwifi.core.DeviceKind?) -> Unit)? = null, onAddWakeOnLan: ((LanDevice) -> Unit)? = null) {
    var editingDevice by remember { mutableStateOf<LanDevice?>(null) }
    var pinging by remember { mutableStateOf<LanDevice?>(null) }
    var typingDevice by remember { mutableStateOf<LanDevice?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { ScreenHeader(Tab.DISPOSITIVOS.icon, "Dispositivos en la red (${devices.size})", "Equipos descubiertos, alias y ping") }
        if (devices.isEmpty()) item { Text("Pulsa Auditar para buscar equipos. Android puede ocultar algunas MAC; aun así verás IP y nombre cuando responda.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(devices) { device ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(deviceTypeIcon(device), size = 40.dp)
                        Spacer(Modifier.size(10.dp))
                        Text(device.customAlias.ifBlank { device.displayName }, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        when {
                            device.isGateway -> Text("PUERTA DE ENLACE", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            device.isSelf -> Text("ESTE TELÉFONO", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(device.ip, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    if (device.factoryName.isNotBlank()) Text("Fábrica: ${device.factoryName}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    if (device.discoverySource.isNotBlank()) Text("Fuente: ${device.discoverySource}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    if (device.hostname.isNotBlank()) Text(device.hostname, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (device.mac.isNotBlank()) Text(device.mac, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Text(device.classificationLabel, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (device.classification.signals.isNotEmpty()) {
                        Text("Señales: ${device.classification.signals.joinToString("; ")}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    if (device.openPorts.isNotEmpty()) {
                        Text("Puertos abiertos: ${device.openPorts.joinToString(", ")}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    if (device.vendor.isNotBlank()) Text(device.vendor, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    if (device.services.isNotEmpty()) Text(device.services.joinToString(" · "), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    device.latencyMs?.let { Text("Respuesta al barrido: $it ms", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pinging = device }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp), shape = RoundedCornerShape(InnerRadius)) {
                                Icon(Icons.Filled.NetworkPing, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Ping")
                            }
                        if (onAddWakeOnLan != null && !device.isSelf && !device.isGateway) {
                            OutlinedButton(onClick = { onAddWakeOnLan(device) }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                                Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Wake-on-LAN")
                            }
                        }
                        if (onSaveAlias != null) {
                            OutlinedButton(onClick = { editingDevice = device }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text(if (device.customAlias.isNotBlank()) "Editar alias" else "Alias")
                            }
                        }
                        if (onSaveManualType != null) {
                            OutlinedButton(onClick = { typingDevice = device }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                                Text("Tipo")
                            }
                        }
                    }
                }
            }
        }
    }
    editingDevice?.let {
        EditAliasDialog(
            device = it,
            onDismiss = { editingDevice = null },
            onSave = { newAlias ->
                onSaveAlias?.invoke(it, newAlias)
                editingDevice = null
            },
        )
    }
    pinging?.let { device ->
        PingDeviceDialog(device = device, engine = engine, onClose = { pinging = null })
    }
    typingDevice?.let { device ->
        ManualTypeDialog(
            device = device,
            onDismiss = { typingDevice = null },
            onSelect = { kind ->
                onSaveManualType?.invoke(device, kind)
                typingDevice = null
            },
        )
    }
}

/** Corrección manual de tipo (#45): prevalece sobre la automática y se guarda por MAC/IP. */
@Composable
fun ManualTypeDialog(
    device: LanDevice,
    onDismiss: () -> Unit,
    onSelect: (mx.cev.auditorwifi.core.DeviceKind?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tipo de equipo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Automático ahora: ${device.classificationLabel}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                )
                TextButton(onClick = { onSelect(null) }, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
                    Text("Automático (sin corrección)", Modifier.weight(1f))
                }
                mx.cev.auditorwifi.core.DeviceKind.entries
                    .filter { it != mx.cev.auditorwifi.core.DeviceKind.UNKNOWN }
                    .forEach { kind ->
                        TextButton(onClick = { onSelect(kind) }, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
                            Text(kind.label, Modifier.weight(1f))
                        }
                    }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("Cancelar")
            }
        },
    )
}

/** Diálogo para asignar, editar o limpiar el alias personalizado de un equipo en la red local. */

@Composable
fun EditAliasDialog(device: LanDevice, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(device.ip, device.mac) { mutableStateOf(device.customAlias) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Alias del dispositivo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("IP: ${device.ip}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                val factoryInfo = device.factoryName.ifBlank { device.hostname }
                if (factoryInfo.isNotBlank()) {
                    Text("Fábrica / host: $factoryInfo", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Alias personalizado") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = { onSave("") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Limpiar")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Cancelar")
                }
            }
        },
    )

}
