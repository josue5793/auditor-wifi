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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Warning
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
fun HomeScreen(
    info: ConnectionInfo,
    score: Int?,
    findings: List<Finding>,
    devices: List<LanDevice>,
    status: String,
    loading: Boolean,
    engine: NetworkEngine,
    onAudit: () -> Unit,
    onSaveAlias: ((LanDevice, String) -> Unit)? = null,
    onNavigate: (Tab) -> Unit = {},
    lastTool: String? = null,
    onOpenTools: () -> Unit = {},
    networksCount: Int = 0,
    historyCount: Int = 0,
    updateAvailable: Boolean = false,
    onPdf: () -> Unit,
) {
    var locating by remember { mutableStateOf<LanDevice?>(null) }
    var pinging by remember { mutableStateOf<LanDevice?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(CardRadius)) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconBadge(Icons.Filled.Router, size = 56.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(info.ssid, fontSize = 23.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill("Señal ${info.rssi} dBm")
                        StatusPill("Enlace ${info.linkSpeedMbps} Mbps")
                    }
                    Spacer(Modifier.height(12.dp))
                    if (score != null) {
                        val color = when { score >= 80 -> Green; score >= 55 -> Yellow; else -> Red }
                        Text("$score/100", fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, color = color)
                        Text(
                            when { score >= 80 -> "Red saludable"; score >= 55 -> "Red con observaciones"; else -> "Red con problemas" },
                            color = color, fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onAudit, enabled = !loading, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp), shape = RoundedCornerShape(InnerRadius)) {
                        if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                        else {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Auditar esta red", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (score != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onPdf, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp), shape = RoundedCornerShape(InnerRadius)) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Compartir reporte PDF")
                        }
                    }
                }
            }
        }

        item {
            SectionTitle(Icons.Filled.FactCheck, "Funciones")
            Spacer(Modifier.height(8.dp))
            FeatureCard(Tab.INICIO, "Auditoría completa", "Puntaje, hallazgos y reporte de esta red", score?.let { "Último puntaje: $it/100" } ?: status, large = true) { onAudit() }
            Spacer(Modifier.height(10.dp))
            FeatureCard(Tab.RECORRIDO, "Recorrido de cobertura", "Camina el sitio y marca la señal por zona", "Detecta puntos muertos y roaming", large = true) { onNavigate(Tab.RECORRIDO) }
            Spacer(Modifier.height(10.dp))
            FeatureCard(
                Tab.HERRAMIENTAS, "Herramientas", "Traceroute, DNS y encendido remoto",
                lastTool?.takeIf { it.isNotBlank() }?.let { "Última usada: $it" } ?: "Diagnóstico fino de técnico",
                large = true,
            ) { onOpenTools() }
            Spacer(Modifier.height(10.dp))
            val features = listOf(
                Triple(Tab.ESCANEO, "Redes y canales", if (networksCount>0) "$networksCount redes cercanas" else "Escanea vecinos e interferencia"),
                Triple(Tab.CONEXION, "Conexión y tráfico", "Señal, velocidad, subida y tráfico en vivo"),
                Triple(Tab.DISPOSITIVOS, "Dispositivos y ping", if (devices.isNotEmpty()) "${devices.size} equipos encontrados" else "Descubre, localiza y haz ping"),
                Triple(Tab.SEGURIDAD, "Seguridad", if (findings.isNotEmpty()) "${findings.size} hallazgos" else "Cifrado, WPS y riesgos"),
                Triple(Tab.HISTORIAL, "Historial y PDF", if (historyCount>0) "$historyCount auditorías guardadas" else "Auditorías, recorridos y reportes"),
                Triple(Tab.AJUSTES, "Ajustes y actualización", if (updateAvailable) "Actualización disponible" else "Tema y actualizador"),
            )
            features.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (target,title,desc) ->
                        Box(Modifier.weight(1f)) { FeatureCard(target,title,desc,"") { onNavigate(target) } }
                    }
                    if (row.size==1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        item {
            DeviceLocatorSection(
                devices = devices,
                loading = loading,
                onScan = onAudit,
                onLocate = { locating = it },
                onPing = { pinging = it },
                onSaveAlias = onSaveAlias,
            )
        }
        items(findings) { FindingCard(it) }
    }
    locating?.let { device ->
        LocateDeviceDialog(device = device, engine = engine, onClose = { locating = null })
    }
    pinging?.let { device ->
        PingDeviceDialog(device = device, engine = engine, onClose = { pinging = null })
    }
}

@Composable
fun FeatureCard(tab: Tab, title: String, description: String, status: String, large: Boolean = false, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
        shape = RoundedCornerShape(CardRadius),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = if (large) 104.dp else 140.dp)
            .semantics { contentDescription = "$title. $description. $status" }
            .clickable { onClick() },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(if (tab == Tab.INICIO) Icons.Filled.FactCheck else tab.icon, size = if (large) 52.dp else 46.dp)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(title, fontWeight = FontWeight.Bold, fontSize = if (large) 19.sp else 16.sp, color = MaterialTheme.colorScheme.onSurface)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            if (status.isNotBlank()) StatusPill(status)
        }
    }
}

@Composable
fun DeviceLocatorSection(
    devices: List<LanDevice>,
    loading: Boolean,
    onScan: () -> Unit,
    onLocate: (LanDevice) -> Unit,
    onPing: (LanDevice) -> Unit,
    onSaveAlias: ((LanDevice, String) -> Unit)? = null,
) {
    var editingDevice by remember { mutableStateOf<LanDevice?>(null) }
    val identified = devices.count { it.identified }
    val unknown = devices.size - identified
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(CardRadius)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Filled.Devices, size = 44.dp)
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Localizar dispositivos wifi", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        if (devices.isEmpty()) "Encuentra e identifica todo lo conectado a esta red."
                        else "${devices.size} dispositivos · $identified identificados · $unknown por identificar",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                    )
                }
            }
            Button(onClick = onScan, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text(if (devices.isEmpty()) "Buscar dispositivos" else "Volver a buscar")
            }
            devices.forEach { device ->
                DeviceRow(device = device, onLocate = { onLocate(device) }, onPing = { onPing(device) }, onEditAlias = if (onSaveAlias != null) ({ editingDevice = device }) else null)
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
}

@Composable
fun DeviceRow(device: LanDevice, onLocate: () -> Unit, onPing: () -> Unit, onEditAlias: (() -> Unit)? = null) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(InnerRadius),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable { onLocate() },
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(deviceTypeIcon(device), size = 42.dp)
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(device.displayName, fontWeight = FontWeight.Bold)
                    val factoryLabel = device.factoryName.ifBlank { device.hostname.ifBlank { device.vendor } }
                    if (device.customAlias.isNotBlank() && factoryLabel.isNotBlank()) {
                        Text("Fábrica / host: $factoryLabel", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    if (device.discoverySource.isNotBlank()) {
                        Text("Fuente: ${device.discoverySource}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    Text(
                        "${device.ip} · ${device.classificationLabel}" +
                            if (device.mac.isNotBlank()) " · ${device.mac}" else "",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                    )
                    if (device.services.isNotEmpty()) {
                        Text(device.services.joinToString(" · "), color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = onLocate, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Icon(Icons.Filled.MyLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Localizar", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    TextButton(onClick = onPing, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Icon(Icons.Filled.NetworkPing, contentDescription = null, tint = Green, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Ping", color = Green, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    if (onEditAlias != null) {
                        TextButton(onClick = onEditAlias, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(if (device.customAlias.isNotBlank()) "Editar alias" else "Alias")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LocateDeviceDialog(device: LanDevice, engine: NetworkEngine, onClose: () -> Unit) {
    var stats by remember(device.ip) { mutableStateOf(PingStats()) }
    var nowMs by remember(device.ip) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(device.ip) {
        while (true) {
            delay(1000)
            nowMs = System.currentTimeMillis()
        }
    }
    LaunchedEffect(device.ip) {
        while (true) {
            val result = engine.pingDetailed(device.ip)
            nowMs = System.currentTimeMillis()
            stats = stats.record(result, nowMs)
            delay(1000)
        }
    }
    val latency = stats.lastLatencyMs
    val stateColor = when (stats.state) {
        PingState.CONNECTED -> Green
        PingState.INTERMITTENT -> Yellow
        PingState.NO_RESPONSE -> Red
        PingState.WAITING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Localizando ${device.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("IP: ${device.ip}")
                Text("Tipo: ${device.classificationLabel}")
                if (device.classification.signals.isNotEmpty()) {
                    Text("Señales: ${device.classification.signals.joinToString("; ")}", fontSize = 13.sp)
                }
                if (device.openPorts.isNotEmpty()) Text("Puertos abiertos: ${device.openPorts.joinToString(", ")}", fontSize = 13.sp)
                if (device.mac.isNotBlank()) Text("MAC: ${device.mac}")
                if (device.vendor.isNotBlank()) Text("Fabricante: ${device.vendor}")
                if (device.services.isNotEmpty()) Text("Servicios: ${device.services.joinToString(", ")}")
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).background(stateColor, RoundedCornerShape(7.dp)))
                    Spacer(Modifier.size(8.dp))
                    Text(stats.state.label, color = stateColor, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Text(
                    latency?.let { "Responde en $it ms" } ?: "Sin respuesta en la última prueba",
                    color = stateColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                )
                Text("Método: " + if (latency != null) {
                    if (stats.lastTcpPort != null) "TCP puerto ${stats.lastTcpPort}" else stats.lastMethod.label
                } else "ICMP / isReachable con respaldo TCP")
                Text("Pruebas: ${stats.sent} · Respuestas: ${stats.received} · Fallos: ${stats.failures} · Pérdida: ${stats.lossPercent} %", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stats.lastAnswerLabel(nowMs), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "Camina por el sitio con esta ventana abierta: si la latencia baja y deja de fallar, estás cerca del equipo o de su punto de acceso. Para apagarlo o identificarlo físicamente, desconéctalo y observa cuándo deja de responder.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { Button(onClick = onClose) { Text("Cerrar") } },
    )
}

@Composable
fun PingDeviceDialog(device: LanDevice, engine: NetworkEngine, onClose: () -> Unit) {
    var stats by remember(device.ip) { mutableStateOf(PingStats()) }
    var continuous by remember(device.ip) { mutableStateOf(true) }
    var nowMs by remember(device.ip) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(device.ip) {
        while (true) {
            delay(1000)
            nowMs = System.currentTimeMillis()
        }
    }
    LaunchedEffect(device.ip, continuous) {
        while (true) {
            val result = engine.pingDetailed(device.ip)
            nowMs = System.currentTimeMillis()
            stats = stats.record(result, nowMs)
            if (!continuous) break
            delay(1000)
            nowMs = System.currentTimeMillis()
        }
    }
    val stateColor = when (stats.state) {
        PingState.CONNECTED -> Green
        PingState.INTERMITTENT -> Yellow
        PingState.NO_RESPONSE -> Red
        PingState.WAITING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Ping a ${device.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("IP: ${device.ip} · ${device.deviceType}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).background(stateColor, RoundedCornerShape(7.dp)))
                    Spacer(Modifier.size(8.dp))
                    Text(stats.state.label, color = stateColor, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
                Text(
                    stats.lastLatencyMs?.let { "Latencia: $it ms" } ?: "Latencia: sin respuesta",
                    fontWeight = FontWeight.Bold, fontSize = 17.sp,
                )
                Text("Método: " + if (stats.lastLatencyMs != null) {
                    if (stats.lastTcpPort != null) "TCP puerto ${stats.lastTcpPort}" else stats.lastMethod.label
                } else "ICMP / isReachable con respaldo TCP")
                Text("Enviados: ${stats.sent} · Respuestas: ${stats.received} · Fallos: ${stats.failures}")
                Text("Pérdida: ${stats.lossPercent} %")
                stats.averageLatencyMs?.let {
                    Text("Promedio: $it ms · Mínima: ${stats.minLatencyMs} ms · Máxima: ${stats.maxLatencyMs} ms")
                }
                Text(stats.lastAnswerLabel(nowMs), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ping continuo (cada 1 s si responde)", Modifier.weight(1f))
                    Switch(checked = continuous, onCheckedChange = { continuous = it })
                }
                if (!continuous) {
                    OutlinedButton(onClick = { continuous = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Reanudar continuo")
                    }
                }
                Text(
                    "En Android sin root el ICMP puede estar limitado; si no responde, la app prueba TCP a puertos comunes e indica el método usado. Sin respuesta, cada intento puede tardar unos segundos, así que el ciclo no es de 1 s.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                )
            }
        },
        confirmButton = { Button(onClick = onClose) { Text("Cerrar") } },
    )
}

@Composable
fun FindingCard(finding: Finding) {
    val color = when (finding.severity) {
        Severity.OK -> Green
        Severity.WARN -> Yellow
        Severity.BAD -> Red
        Severity.INFO -> MaterialTheme.colorScheme.primary
    }
    val severityIcon = when (finding.severity) {
        Severity.OK -> Icons.Filled.CheckCircle
        Severity.WARN -> Icons.Filled.Warning
        Severity.BAD -> Icons.Filled.Error
        Severity.INFO -> Icons.Filled.Info
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(InnerRadius)) {
        Row(Modifier.padding(14.dp)) {
            IconBadge(severityIcon, size = 40.dp, container = color.copy(alpha = 0.14f), tint = color)
            Spacer(Modifier.size(12.dp))
            Column {
                Text(finding.title, fontWeight = FontWeight.Bold)
                Text(finding.detail, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (finding.recommendation.isNotBlank()) {
                    Text(finding.recommendation, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** Icono según el tipo de equipo detectado (#32). */
fun deviceTypeIcon(device: LanDevice): ImageVector =
    when (device.classification.kind) {
        mx.cev.auditorwifi.core.DeviceKind.PHONE -> Icons.Filled.PhoneAndroid
        mx.cev.auditorwifi.core.DeviceKind.PC_WINDOWS -> Icons.Filled.Computer
        mx.cev.auditorwifi.core.DeviceKind.MAC -> Icons.Filled.LaptopMac
        mx.cev.auditorwifi.core.DeviceKind.DVR -> Icons.Filled.Videocam
        mx.cev.auditorwifi.core.DeviceKind.TV -> Icons.Filled.Tv
        mx.cev.auditorwifi.core.DeviceKind.PRINTER -> Icons.Filled.Print
        mx.cev.auditorwifi.core.DeviceKind.ROUTER -> Icons.Filled.Router
        mx.cev.auditorwifi.core.DeviceKind.SERVER -> Icons.Filled.Dns
        mx.cev.auditorwifi.core.DeviceKind.UNKNOWN -> Icons.Filled.Devices
    }
