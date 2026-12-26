package mx.cev.auditorwifi

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Handyman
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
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


// Colores semánticos de semáforo, legibles sobre temas claros y oscuros (#9).
internal val Green = Color(0xFF15803D)
internal val Yellow = Color(0xFFB45309)
internal val Red = Color(0xFFDC2626)

enum class Tab(val label: String, val icon: ImageVector) {
    INICIO("Inicio", Icons.Filled.Home),
    ESCANEO("Escaneo", Icons.Filled.WifiFind),
    CONEXION("Conexión", Icons.Filled.Speed),
    DISPOSITIVOS("Equipos", Icons.Filled.Devices),
    SEGURIDAD("Seguridad", Icons.Filled.Shield),
    RECORRIDO("Recorrido", Icons.Filled.Route),
    HISTORIAL("Historial", Icons.Filled.History),
    AJUSTES("Ajustes", Icons.Filled.Settings),
    HERRAMIENTAS("Herramientas", Icons.Filled.Handyman),
    TRACEROUTE("Traceroute", Icons.Filled.AltRoute),
    DNS("Prueba DNS", Icons.Filled.Dns),
    WAKE_ON_LAN("Wake-on-LAN", Icons.Filled.PowerSettingsNew),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val themePrefs = ThemePrefs(this)
        val viewModel = ViewModelProvider(this)[AuditorViewModel::class.java]
        setContent {
            var themeId by remember { mutableStateOf(themePrefs.themeId) }
            val theme = AppThemes.byId(themeId)
            // Todos los colores salen de MaterialTheme.colorScheme (#9):
            // sin globales mutables escritos durante la composición.
            val scheme = if (theme.dark) darkColorScheme(
                primary = theme.accent,
                onPrimary = theme.background,
                primaryContainer = theme.accent.copy(alpha = 0.28f),
                onPrimaryContainer = theme.onBackground,
                errorContainer = Red.copy(alpha = 0.30f),
                onErrorContainer = theme.onBackground,
                background = theme.background,
                onBackground = theme.onBackground,
                surface = theme.surface,
                onSurface = theme.onBackground,
                onSurfaceVariant = theme.onBackground.copy(alpha = 0.78f),
            ) else lightColorScheme(
                primary = theme.accent,
                onPrimary = Color.White,
                primaryContainer = theme.accent.copy(alpha = 0.16f),
                onPrimaryContainer = theme.onBackground,
                errorContainer = Red.copy(alpha = 0.14f),
                onErrorContainer = theme.onBackground,
                background = theme.background,
                onBackground = theme.onBackground,
                surface = theme.surface,
                onSurface = theme.onBackground,
                onSurfaceVariant = theme.onBackground.copy(alpha = 0.78f),
            )
            MaterialTheme(colorScheme = scheme) {
                AuditorApp(
                    viewModel = viewModel,
                    themeId = themeId,
                    onThemeChange = { id ->
                        themeId = id
                        themePrefs.themeId = id
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditorApp(viewModel: AuditorViewModel, themeId: String, onThemeChange: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vm = viewModel
    var pendingPdfWalk by remember { mutableStateOf<CoverageWalk?>(null) }
    var pendingPdfComparison by remember { mutableStateOf<Triple<AuditSnapshot, AuditSnapshot, String>?>(null) }
    var showPdfWarning by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.onPermissionsResult() }

    fun requestPermissions() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.NEARBY_WIFI_DEVICES
        permissionLauncher.launch(perms.toTypedArray())
    }

    fun startAudit() {
        if (vm.hasPermissions()) vm.startAudit() else requestPermissions()
    }

    fun startWalkRequest() {
        if (vm.hasPermissions()) vm.startWalk() else {
            vm.pendingWalk = true
            requestPermissions()
        }
    }

    // Regreso dentro de Herramientas sin salir de la app (#41).
    BackHandler(enabled = vm.tab == Tab.TRACEROUTE || vm.tab == Tab.DNS || vm.tab == Tab.WAKE_ON_LAN) { vm.selectTab(Tab.HERRAMIENTAS) }
    BackHandler(enabled = vm.tab == Tab.HERRAMIENTAS) { vm.selectTab(Tab.INICIO) }

    if (showPdfWarning) {
        AlertDialog(
            onDismissRequest = { showPdfWarning = false },
            title = { Text("Antes de compartir el PDF") },
            text = { Text("Este reporte contiene datos de la red del cliente: SSID, BSSID, direcciones IP y MAC, fabricantes y hallazgos. Compártelo solo con quien deba verlo.") },
            confirmButton = {
                TextButton(onClick = {
                    showPdfWarning = false
                    val walk = pendingPdfWalk
                    val comparison = pendingPdfComparison
                    scope.launch {
                        if (comparison != null) ReportPdf.createAndShareComparison(
                            context, comparison.first, comparison.second, comparison.third,
                        )
                        else if (walk != null) ReportPdf.createAndShareCoverage(context, walk)
                        else ReportPdf.createAndShare(
                            context, vm.info, vm.score ?: 0, vm.findings, vm.networks,
                            vm.devices, vm.probe,
                            vm.latestWalk?.takeIf { it.ssid == vm.info.ssid },
                            vm.auditWarnings,
                        )
                    }
                }) { Text("Generar y compartir") }
            },
            dismissButton = {
                TextButton(onClick = { showPdfWarning = false }) { Text("Cancelar") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        IconBadge(Icons.Filled.FactCheck, size = 36.dp)
                        Column {
                            Text("Auditor WiFi", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("Diagnóstico de redes para técnicos", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
                actions = {
                    IconButton(onClick = { startAudit() }, enabled = !vm.loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Auditar")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                listOf(Tab.INICIO, Tab.DISPOSITIVOS, Tab.RECORRIDO, Tab.AJUSTES).forEach { item ->
                    NavigationBarItem(
                        selected = vm.tab == item,
                        onClick = { vm.selectTab(item) },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label, fontSize = 12.sp) },
                        alwaysShowLabel = true,
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            UpdateBanner(
                state = vm.updateState,
                onDownload = { vm.downloadUpdate(it) },
                onInstall = { vm.installUpdate(it) },
                onDismiss = { vm.dismissUpdate() },
            )
            if (vm.loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                // #35: el detalle de la auditoría vive en Inicio; en otras
                // pestañas solo un indicador compacto de una línea.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (vm.tab == Tab.INICIO) vm.status else "Auditoría en curso…",
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = if (vm.tab == Tab.INICIO) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(onClick = { vm.cancelAudit() }) {
                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Cancelar")
                    }
                }
            }
            // #35: peso explícito para que la lista de cada pestaña ocupe
            // solo el espacio restante y no se desborde bajo el estado.
            Box(Modifier.weight(1f)) {
            when (vm.tab) {
                Tab.INICIO -> HomeScreen(
                    vm.info, vm.score, vm.findings, vm.devices, vm.status, vm.loading, vm.engine,
                    onAudit = { startAudit() },
                    onNavigate = { vm.selectTab(it) },
                    lastTool = vm.lastTool,
                    onOpenTools = { vm.openTools() },
                    networksCount = vm.networks.size,
                    historyCount = vm.history.size,
                    updateAvailable = vm.updateState is UpdateState.Available,
                    onSaveAlias = vm::saveAlias,
                    onPdf = { pendingPdfWalk = null; pendingPdfComparison = null; showPdfWarning = true },
                )
                Tab.ESCANEO -> ScanScreen(vm.networks, vm.info)
                Tab.CONEXION -> ConnectionScreen(vm.info, vm.probe, vm.trafficSample)
                Tab.DISPOSITIVOS -> DevicesScreen(vm.devices, vm.engine, onSaveAlias = vm::saveAlias, onSaveManualType = vm::saveManualType, onAddWakeOnLan = { vm.addWolFromDiscovered(it) })
                Tab.SEGURIDAD -> SecurityScreen(vm.findings, vm.networks, vm.info)
                Tab.RECORRIDO -> CoverageScreen(
                    running = vm.walkRunning,
                    ssid = vm.walkSsid.ifBlank { vm.info.ssid },
                    zoneName = vm.walkZoneName,
                    onZoneNameChange = { vm.updateWalkZoneName(it) },
                    currentSamples = vm.walkSamples,
                    zones = vm.walkZones,
                    roaming = vm.walkRoaming,
                    lastSample = vm.lastWalkSample,
                    status = vm.status,
                    onStart = { startWalkRequest() },
                    onSaveZone = { vm.saveCurrentZone() },
                    onFinish = { vm.finishWalk() },
                    onCancel = { vm.cancelWalk() },
                )
                Tab.HISTORIAL -> HistoryScreen(
                    history = vm.history,
                    walks = vm.walks,
                    onClear = { vm.clearHistory() },
                    onClearWalks = { vm.clearWalks() },
                    onShareWalk = { walk -> pendingPdfWalk = walk; pendingPdfComparison = null; showPdfWarning = true },
                    onSaveChangeNote = { id, note -> vm.saveChangeNote(id, note) },
                    onShareComparison = { before, after, note ->
                        pendingPdfComparison = Triple(before, after, note)
                        showPdfWarning = true
                    },
                )
                Tab.HERRAMIENTAS -> ToolsScreen(lastTool = vm.lastTool, onOpenTraceroute = { vm.openTraceroute() }, onOpenDns = { vm.openDns() }, onOpenWakeOnLan = { vm.openWakeOnLan() })
                Tab.TRACEROUTE -> TracerouteScreen(
                    destination = vm.tracerouteDestination,
                    onDestinationChange = { vm.updateTracerouteDestination(it) },
                    gateway = vm.info.gateway,
                    running = vm.tracerouteRunning,
                    hops = vm.tracerouteHops,
                    summary = vm.tracerouteSummary,
                    onStart = { vm.startTraceroute() },
                    onCancel = { vm.cancelTraceroute() },
                )
                Tab.DNS -> DnsScreen(
                    running = vm.dnsRunning,
                    progressDone = vm.dnsProgressDone,
                    progressTotal = vm.dnsProgressTotal,
                    report = vm.dnsReport,
                    partialResults = vm.dnsPartialResults,
                    onStart = { vm.startDnsBenchmark() },
                    onCancel = { vm.cancelDnsBenchmark() },
                )
                Tab.WAKE_ON_LAN -> WakeOnLanScreen(
                    devices = vm.wolDevices,
                    requirementsSeen = vm.wolRequirementsSeen,
                    watchState = vm.wolWatchState,
                    watchMessage = vm.wolWatchMessage,
                    watchingMac = vm.wolWatchingMac,
                    onSaveDevice = { vm.saveWolDevice(it) },
                    onDeleteDevice = { vm.deleteWolDevice(it) },
                    onWake = { vm.wakeWolDevice(it) },
                    onCancelWatch = { vm.cancelWolWatch() },
                    onRequirementsSeen = { vm.markWolRequirementsSeen() },
                )
                Tab.AJUSTES -> SettingsScreen(
                    autoCheck = vm.autoCheck,
                    autoDownload = vm.autoDownload,
                    updateState = vm.updateState,
                    onAutoCheck = { vm.updateAutoCheck(it) },
                    onAutoDownload = { vm.updateAutoDownload(it) },
                    onCheckNow = { vm.checkUpdatesNow() },
                    themeId = themeId,
                    onThemeChange = onThemeChange,
                )
            }
            }
        }
    }
}
