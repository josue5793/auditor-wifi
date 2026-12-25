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

private var Bg by mutableStateOf(Color(0xFF0B1220))
private var Surface by mutableStateOf(Color(0xFF16213A))
private var Accent by mutableStateOf(Color(0xFF38BDF8))
private val Green = Color(0xFF22C55E)
private val Yellow = Color(0xFFFACC15)
private val Red = Color(0xFFEF4444)

enum class Tab(val label: String, val icon: ImageVector) {
    INICIO("Inicio", Icons.Filled.Home),
    ESCANEO("Escaneo", Icons.Filled.Wifi),
    CONEXION("Conexión", Icons.Filled.SignalCellularAlt),
    DISPOSITIVOS("Equipos", Icons.Filled.Devices),
    SEGURIDAD("Seguridad", Icons.Filled.Security),
    RECORRIDO("Recorrido", Icons.Filled.Route),
    HISTORIAL("Historial", Icons.Filled.History),
    AJUSTES("Ajustes", Icons.Filled.Settings),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val themePrefs = ThemePrefs(this)
        val initialTheme = AppThemes.byId(themePrefs.themeId)
        Bg = initialTheme.background
        Surface = initialTheme.surface
        Accent = initialTheme.accent
        setContent {
            var themeId by remember { mutableStateOf(themePrefs.themeId) }
            val theme = AppThemes.byId(themeId)
            Bg = theme.background
            Surface = theme.surface
            Accent = theme.accent
            MaterialTheme(
                colorScheme = if (theme.dark) darkColorScheme(
                    primary = theme.accent,
                    background = theme.background,
                    surface = theme.surface,
                    onBackground = theme.onBackground,
                    onSurface = theme.onBackground,
                ) else lightColorScheme(
                    primary = theme.accent,
                    background = theme.background,
                    surface = theme.surface,
                    onBackground = theme.onBackground,
                    onSurface = theme.onBackground,
                )
            ) {
                AuditorApp(themeId = themeId, onThemeChange = { id ->
                    themeId = id
                    themePrefs.themeId = id
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditorApp(themeId: String, onThemeChange: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember { NetworkEngine(context) }
    val storage = remember { AuditStorage(context) }
    val coverageStorage = remember { CoverageStorage(context) }
    val updater = remember { UpdateManager(context) }
    val aliasStorage = remember { DeviceAliasStorage(context) }
    var trafficSample by remember { mutableStateOf<TrafficSample?>(null) }
    var tab by remember { mutableStateOf(Tab.INICIO) }
    var loading by remember { mutableStateOf(false) }
    var auditJob by remember { mutableStateOf<Job?>(null) }
    var auditWarnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var status by remember { mutableStateOf("Listo para auditar") }
    var info by remember { mutableStateOf(ConnectionInfo()) }
    var networks by remember { mutableStateOf<List<WifiNetwork>>(emptyList()) }
    var devices by remember { mutableStateOf<List<LanDevice>>(emptyList()) }
    var probe by remember { mutableStateOf<ProbeResult?>(null) }
    var score by remember { mutableStateOf<Int?>(null) }
    var findings by remember { mutableStateOf<List<Finding>>(emptyList()) }
    var history by remember { mutableStateOf(storage.load()) }
    var walks by remember { mutableStateOf(coverageStorage.load()) }
    var latestWalk by remember { mutableStateOf<CoverageWalk?>(walks.firstOrNull()) }
    var walkRunning by remember { mutableStateOf(false) }
    var walkSsid by remember { mutableStateOf("") }
    var walkZoneName by remember { mutableStateOf("Zona 1") }
    var walkZones by remember { mutableStateOf<List<CoverageZone>>(emptyList()) }
    var walkSamples by remember { mutableStateOf<List<CoverageSample>>(emptyList()) }
    var walkRoaming by remember { mutableStateOf<List<RoamingEvent>>(emptyList()) }
    var lastWalkSample by remember { mutableStateOf<CoverageSample?>(null) }
    var pendingWalk by remember { mutableStateOf(false) }
    var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var autoCheck by remember { mutableStateOf(updater.autoCheck) }
    var autoDownload by remember { mutableStateOf(updater.autoDownload) }
    /** Guarda o limpia el alias personalizado de un equipo y actualiza la lista en memoria. */
    val onSaveAlias: (LanDevice, String) -> Unit = { device, alias ->
        val clean = alias.trim()
        aliasStorage.setAlias(device.mac, device.ip, clean)
        devices = devices.map {
            if (it.ip == device.ip && it.mac == device.mac) it.copy(customAlias = clean) else it
        }
    }

    fun hasPermissions(): Boolean {
        val location = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        // Android 13+: basta NEARBY_WIFI_DEVICES (neverForLocation) o ubicación fina.
        // Android 12 o menor: el escaneo wifi exige ubicación fina.
        if (Build.VERSION.SDK_INT < 33) return location
        val nearby = ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        return location || nearby
    }

    suspend fun runAudit(save: Boolean = true) {
        if (!engine.wifiEnabled) {
            status = "El wifi está apagado. Enciéndelo y vuelve a intentar."
            return
        }
        loading = true
        // #21: los avisos se acumulan y se muestran al final; antes el
        // siguiente mensaje de progreso los sobrescribía sin verse.
        val warnings = mutableListOf<String>()
        auditWarnings = emptyList()
        try {
            status = "Escaneando redes cercanas…"
            info = engine.connectionInfo()
            val scanOutcome = engine.scan()
            networks = scanOutcome.networks
            if (scanOutcome.stale) {
                warnings += "Android limitó el escaneo: las redes mostradas pueden ser de hace unos minutos. Espera unos segundos y reintenta para datos frescos."
            }
            status = "Midiendo latencia y velocidad…"
            probe = engine.probe(info.gateway)
            status = "Escaneando tu red local para localizar dispositivos. Hazlo solo en redes propias o con permiso…"
            devices = engine.discoverDevices(info, aliasStorage)
            engine.lastDiscoveryWarning?.let { warnings += it }
            val (s, f) = Diagnosis.evaluate(info, networks, probe, devices)
            score = s
            findings = f
            auditWarnings = warnings.toList()
            status = MeasurementNotes.statusWithWarnings("Auditoría completa", warnings)
            if (save) {
                val snapshot = AuditSnapshot(
                    id = System.currentTimeMillis(),
                    timestamp = System.currentTimeMillis(),
                    ssid = info.ssid,
                    score = s,
                    summary = (f.firstOrNull { it.severity == Severity.BAD || it.severity == Severity.WARN }?.title
                        ?: "Sin problemas graves") + if (scanOutcome.stale) " (escaneo cacheado)" else "",
                    findings = f,
                    networksCount = networks.size,
                    devicesCount = devices.size,
                )
                storage.save(snapshot)
                history = storage.load()
            }
        } catch (e: CancellationException) {
            auditWarnings = warnings.toList()
            status = MeasurementNotes.statusWithWarnings("Auditoría cancelada", warnings)
            throw e
        } catch (e: Exception) {
            auditWarnings = warnings.toList()
            status = MeasurementNotes.statusWithWarnings("Error durante la auditoría: ${e.message}", warnings)
        } finally {
            loading = false
        }
    }

    fun startWalk() {
        if (!engine.wifiEnabled) {
            status = "El wifi está apagado. Enciéndelo y vuelve a intentar el recorrido."
            return
        }
        info = engine.connectionInfo()
        walkSsid = if (info.ssid == "Sin conexión") "" else info.ssid
        walkZones = emptyList()
        walkSamples = emptyList()
        walkRoaming = emptyList()
        lastWalkSample = null
        walkZoneName = "Zona 1"
        walkRunning = true
        tab = Tab.RECORRIDO
        status = "Recorrido en curso: camina a la primera zona, espera unos segundos y guárdala con su nombre."
    }

    fun saveCurrentZone(): Boolean {
        if (walkSamples.isEmpty()) {
            status = "Espera a que se tomen mediciones en esta zona antes de guardarla."
            return false
        }
        val zone = CoverageZone(
            name = walkZoneName.trim().ifBlank { "Zona ${walkZones.size + 1}" },
            samples = walkSamples,
        )
        walkZones = walkZones + zone
        walkSamples = emptyList()
        walkZoneName = "Zona ${walkZones.size + 1}"
        status = "Zona ${zone.name} guardada (${zone.level.label}). Camina a la siguiente zona."
        return true
    }

    fun finishWalk() {
        if (walkSamples.isNotEmpty()) saveCurrentZone()
        if (walkZones.isEmpty()) {
            status = "Marca al menos una zona antes de terminar el recorrido."
            return
        }
        val walk = CoverageWalk(
            id = System.currentTimeMillis(),
            timestamp = System.currentTimeMillis(),
            ssid = walkSsid.ifBlank { info.ssid },
            zones = walkZones,
            roamingEvents = walkRoaming,
        )
        coverageStorage.save(walk)
        walks = coverageStorage.load()
        latestWalk = walk
        walkRunning = false
        status = if (walk.zones.size < 3) {
            "Recorrido guardado con ${walk.zones.size} zona(s). Para localizar puntos muertos conviene marcar al menos 3."
        } else {
            "Recorrido guardado: ${walk.zones.size} zonas, ${walk.problemZones.size} a atender. Está en Historial y puede ir en el PDF."
        }
    }

    fun cancelWalk() {
        walkRunning = false
        walkZones = emptyList()
        walkSamples = emptyList()
        walkRoaming = emptyList()
        lastWalkSample = null
        walkZoneName = "Zona 1"
        status = "Recorrido cancelado sin guardar."
    }

    suspend fun checkUpdates(manual: Boolean = false) {
        updateState = UpdateState.Checking
        try {
            val found = updater.check()
            if (found == null) {
                updateState = UpdateState.UpToDate
                if (manual) status = "Ya tienes la última versión (${BuildConfig.VERSION_NAME})."
            } else if (updater.autoDownload) {
                updateState = UpdateState.Downloading(found, 0)
                val file = updater.download(found) { pct -> updateState = UpdateState.Downloading(found, pct) }
                updateState = UpdateState.ReadyToInstall(found, file)
            } else {
                updateState = UpdateState.Available(found)
            }
        } catch (e: Exception) {
            updateState = UpdateState.Error(e.message ?: "No se pudo revisar actualizaciones.")
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasPermissions()) {
            if (pendingWalk) {
                pendingWalk = false
                startWalk()
            } else auditJob = scope.launch { runAudit() }
        } else {
            pendingWalk = false
            status = "Sin permiso no puedo escanear redes wifi ni identificar el SSID. Concede el permiso de ubicación/dispositivos cercanos para auditar."
        }
    }

    fun requestPermissions() {
        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.NEARBY_WIFI_DEVICES
        permissionLauncher.launch(perms.toTypedArray())
    }

    fun startWalkRequest() {
        if (hasPermissions()) startWalk() else {
            pendingWalk = true
            requestPermissions()
        }
    }

    fun startAudit() {
        if (hasPermissions()) auditJob = scope.launch { runAudit() } else requestPermissions()
    }

    LaunchedEffect(Unit) {
        info = engine.connectionInfo()
        if (updater.autoCheck) checkUpdates()
    }
    LaunchedEffect(Unit) {
        while (true) {
            trafficSample = engine.readTrafficSample(trafficSample)
            delay(1500L)
        }
    }

    // Recorrido (#16): mide la conexión activa cada 2 s, sin escaneo
    // completo (Android lo limita) y sin internet; latencia LAN cada ~10 s.
    LaunchedEffect(walkRunning) {
        if (!walkRunning) return@LaunchedEffect
        var tick = 0
        while (walkRunning) {
            val currentInfo = engine.connectionInfo()
            info = currentInfo
            val latency = if (tick % 5 == 0) {
                withTimeoutOrNull(900) { engine.quickGatewayLatency(currentInfo.gateway) }
            } else null
            val sample = engine.coverageSample(latency)
            CoverageLogic.roamingBetween(lastWalkSample, sample, walkZoneName)?.let { event ->
                walkRoaming = walkRoaming + event
                status = "Cambio de AP detectado en ${event.zoneName}: ${event.fromBssid} -> ${event.toBssid}"
            }
            if (sample.connected && walkSsid.isBlank()) walkSsid = sample.ssid
            walkSamples = walkSamples + sample
            lastWalkSample = sample
            tick++
            delay(2000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Auditor WiFi", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
                actions = {
                    IconButton(onClick = { startAudit() }, enabled = !loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Auditar")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Surface) {
                listOf(Tab.INICIO, Tab.DISPOSITIVOS, Tab.RECORRIDO, Tab.AJUSTES).forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label, fontSize = 12.sp) },
                    )
                }
            }
        },
        containerColor = Bg,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            UpdateBanner(
                state = updateState,
                onDownload = { infoUpdate ->
                    scope.launch {
                        updateState = UpdateState.Downloading(infoUpdate, 0)
                        runCatching {
                            val file = updater.download(infoUpdate) { pct ->
                                updateState = UpdateState.Downloading(infoUpdate, pct)
                            }
                            updateState = UpdateState.ReadyToInstall(infoUpdate, file)
                        }.onFailure { updateState = UpdateState.Error(it.message ?: "Error de descarga") }
                    }
                },
                onInstall = { file ->
                    if (updater.canInstall()) updater.install(file) else updater.requestInstallPermission()
                },
                onDismiss = { updateState = UpdateState.Idle },
            )
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(status, Modifier.weight(1f), color = Accent)
                    TextButton(onClick = { auditJob?.cancel() }) { Text("Cancelar") }
                }
            }
            when (tab) {
                Tab.INICIO -> HomeScreen(info, score, findings, devices, status, loading, engine, onAudit = { startAudit() },
                    onNavigate = { tab = it }, networksCount = networks.size, historyCount = history.size,
                    updateAvailable = updateState is UpdateState.Available,
                    onSaveAlias = onSaveAlias,
                    onPdf = {
                        scope.launch {
                            ReportPdf.createAndShare(context, info, score ?: 0, findings, networks, devices, probe, latestWalk?.takeIf { it.ssid == info.ssid }, auditWarnings)
                        }
                    })
                Tab.ESCANEO -> ScanScreen(networks, info)
                Tab.CONEXION -> ConnectionScreen(info, probe, trafficSample)
                Tab.DISPOSITIVOS -> DevicesScreen(devices, engine, onSaveAlias = onSaveAlias)
                Tab.SEGURIDAD -> SecurityScreen(findings, networks, info)
                Tab.RECORRIDO -> CoverageScreen(
                    running = walkRunning,
                    ssid = walkSsid.ifBlank { info.ssid },
                    zoneName = walkZoneName,
                    onZoneNameChange = { walkZoneName = it },
                    currentSamples = walkSamples,
                    zones = walkZones,
                    roaming = walkRoaming,
                    lastSample = lastWalkSample,
                    status = status,
                    onStart = { startWalkRequest() },
                    onSaveZone = { saveCurrentZone() },
                    onFinish = { finishWalk() },
                    onCancel = { cancelWalk() },
                )
                Tab.HISTORIAL -> HistoryScreen(
                    history = history,
                    walks = walks,
                    onClear = { storage.clear(); history = emptyList() },
                    onClearWalks = { coverageStorage.clear(); walks = emptyList(); latestWalk = null },
                    onShareWalk = { walk -> scope.launch { ReportPdf.createAndShareCoverage(context, walk) } },
                )
                Tab.AJUSTES -> SettingsScreen(
                    autoCheck = autoCheck,
                    autoDownload = autoDownload,
                    updateState = updateState,
                    onAutoCheck = { autoCheck = it; updater.autoCheck = it },
                    onAutoDownload = { autoDownload = it; updater.autoDownload = it },
                    onCheckNow = { scope.launch { checkUpdates(manual = true) } },
                    themeId = themeId,
                    onThemeChange = onThemeChange,
                )
            }
        }
    }
}

@Composable
fun UpdateBanner(
    state: UpdateState,
    onDownload: (mx.cev.auditorwifi.update.UpdateInfo) -> Unit,
    onInstall: (java.io.File) -> Unit,
    onDismiss: () -> Unit,
) {
    when (state) {
        is UpdateState.Available -> Card(
            Modifier.fillMaxWidth().padding(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E3A5F)),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = Accent)
                    Spacer(Modifier.size(8.dp))
                    Text("Actualización disponible: v${state.info.version}", fontWeight = FontWeight.Bold)
                }
                if (state.info.notes.isNotBlank()) Text(state.info.notes.take(300), fontSize = 13.sp)
                Row {
                    Button(onClick = { onDownload(state.info) }) { Text("Descargar") }
                    Spacer(Modifier.size(8.dp))
                    TextButton(onClick = onDismiss) { Text("Ahora no") }
                }
            }
        }
        is UpdateState.Downloading -> Card(
            Modifier.fillMaxWidth().padding(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E3A5F)),
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("Descargando actualización v${state.info.version}: ${state.percent} %", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }
        is UpdateState.ReadyToInstall -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Actualización lista") },
            text = { Text("La versión ${state.info.version} ya se descargó desde GitHub. Android pide tu confirmación para instalarla.") },
            confirmButton = { Button(onClick = { onInstall(state.file) }) { Text("Instalar") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Después") } },
        )
        is UpdateState.Error -> Card(
            Modifier.fillMaxWidth().padding(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF4A1F1F)),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Actualización: ${state.message}", Modifier.weight(1f), fontSize = 13.sp)
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        }
        else -> Unit
    }
}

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
    networksCount: Int = 0,
    historyCount: Int = 0,
    updateAvailable: Boolean = false,
    onPdf: () -> Unit,
) {
    var locating by remember { mutableStateOf<LanDevice?>(null) }
    var pinging by remember { mutableStateOf<LanDevice?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Router, contentDescription = null, tint = Accent, modifier = Modifier.size(40.dp))
                    Text(info.ssid, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Señal ${info.rssi} dBm · Enlace ${info.linkSpeedMbps} Mbps", color = Color.LightGray)
                    Spacer(Modifier.height(12.dp))
                    if (score != null) {
                        val color = when { score >= 80 -> Green; score >= 55 -> Yellow; else -> Red }
                        Text("$score/100", fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, color = color)
                        Text(
                            when { score >= 80 -> "Red saludable"; score >= 55 -> "Red con observaciones"; else -> "Red con problemas" },
                            color = color, fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Text(status, color = Color.LightGray)
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = onAudit, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                        if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White)
                        else Text("Auditar esta red")
                    }
                    if (score != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = onPdf, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Compartir reporte PDF")
                        }
                    }
                }
            }
        }

        item {
            Text("Funciones", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            FeatureCard(Tab.INICIO, "Auditoría completa", "Puntaje, hallazgos y reporte de esta red", score?.let { "Último puntaje: $it/100" } ?: status, large = true) { onAudit() }
            Spacer(Modifier.height(10.dp))
            FeatureCard(Tab.RECORRIDO, "Recorrido de cobertura", "Camina el sitio y marca la señal por zona", "Detecta puntos muertos y roaming", large = true) { onNavigate(Tab.RECORRIDO) }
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
        colors = CardDefaults.cardColors(containerColor = Surface, contentColor = MaterialTheme.colorScheme.onSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = if (large) 96.dp else 128.dp)
            .semantics { contentDescription = "$title. $description. $status" }
            .clickable { onClick() },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(tab.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(if (large) 34.dp else 30.dp))
            Text(title, fontWeight = FontWeight.Bold, fontSize = if (large) 19.sp else 16.sp)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            if (status.isNotBlank()) Text(status, color = Accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Devices, contentDescription = null, tint = Accent)
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Localizar dispositivos wifi", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        if (devices.isEmpty()) "Encuentra e identifica todo lo conectado a esta red."
                        else "${devices.size} dispositivos · $identified identificados · $unknown por identificar",
                        color = Color.LightGray, fontSize = 13.sp,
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
        colors = CardDefaults.cardColors(containerColor = Bg.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable { onLocate() },
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(12.dp).background(
                        if (device.identified) Green else Yellow,
                        RoundedCornerShape(6.dp),
                    )
                )
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(device.displayName, fontWeight = FontWeight.Bold)
                    val factoryLabel = device.factoryName.ifBlank { device.hostname.ifBlank { device.vendor } }
                    if (device.customAlias.isNotBlank() && factoryLabel.isNotBlank()) {
                        Text("Fábrica / host: $factoryLabel", color = Color.Gray, fontSize = 12.sp)
                    }
                    if (device.discoverySource.isNotBlank()) {
                        Text("Fuente: ${device.discoverySource}", color = Color.Gray, fontSize = 11.sp)
                    }
                    Text(
                        "${device.ip} · ${device.deviceType}" +
                            if (device.mac.isNotBlank()) " · ${device.mac}" else "",
                        color = Color.LightGray, fontSize = 13.sp,
                    )
                    if (device.services.isNotEmpty()) {
                        Text(device.services.joinToString(" · "), color = Accent, fontSize = 12.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = onLocate) { Text("Localizar", color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                    TextButton(onClick = onPing) { Text("Ping", color = Green, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                    if (onEditAlias != null) {
                        TextButton(onClick = onEditAlias, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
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
    var latency by remember { mutableStateOf<Long?>(device.latencyMs) }
    var checks by remember { mutableStateOf(0) }
    var failures by remember { mutableStateOf(0) }
    LaunchedEffect(device.ip) {
        while (true) {
            val result = engine.pingOnce(device.ip)
            latency = result
            checks++
            if (result == null) failures++
            delay(1000)
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Localizando ${device.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("IP: ${device.ip}")
                Text("Tipo: ${device.deviceType}")
                if (device.mac.isNotBlank()) Text("MAC: ${device.mac}")
                if (device.vendor.isNotBlank()) Text("Fabricante: ${device.vendor}")
                if (device.services.isNotEmpty()) Text("Servicios: ${device.services.joinToString(", ")}")
                Spacer(Modifier.height(8.dp))
                Text(
                    latency?.let { "Responde en $it ms" } ?: "Sin respuesta en la última prueba",
                    color = if (latency != null) Green else Red,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                )
                Text("Pruebas: $checks · Fallos: $failures", color = Color.LightGray)
                Text(
                    "Camina por el sitio con esta ventana abierta: si la latencia baja y deja de fallar, estás cerca del equipo o de su punto de acceso. Para apagarlo o identificarlo físicamente, desconéctalo y observa cuándo deja de responder.",
                    fontSize = 13.sp, color = Color.LightGray,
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
        PingState.WAITING -> Color.LightGray
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Ping a ${device.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("IP: ${device.ip} · ${device.deviceType}", color = Color.LightGray, fontSize = 13.sp)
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
                Text(stats.lastAnswerLabel(nowMs), color = Color.LightGray)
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
                    color = Color.LightGray, fontSize = 12.sp,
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
        Severity.INFO -> Accent
    }
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(14.dp)) {
            Box(Modifier.size(12.dp).background(color, RoundedCornerShape(6.dp)))
            Spacer(Modifier.size(10.dp))
            Column {
                Text(finding.title, fontWeight = FontWeight.Bold)
                Text(finding.detail, fontSize = 14.sp, color = Color.LightGray)
                if (finding.recommendation.isNotBlank()) {
                    Text(finding.recommendation, fontSize = 14.sp, color = Accent)
                }
            }
        }
    }
}

@Composable
fun ScanScreen(networks: List<WifiNetwork>, info: ConnectionInfo) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Redes cercanas (${networks.size})", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        item { ChannelChart(networks, "2.4 GHz") }
        item { ChannelChart(networks, "5 GHz") }
        if (networks.isEmpty()) item { Text("Pulsa Auditar para escanear. Android limita los escaneos seguidos; si no aparecen redes, espera unos segundos.", color = Color.LightGray) }
        items(networks) { net ->
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row {
                        Text(net.ssid, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (net.bssid.equals(info.bssid, true)) Text("CONECTADA", color = Green, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Text("${net.band} · Canal ${net.channel} · ${net.channelWidthMhz} MHz · ${net.security}", color = Color.LightGray, fontSize = 13.sp)
                    Text("${net.bssid} · ${net.rssi} dBm", color = Color.Gray, fontSize = 12.sp)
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
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text("Saturación $band", fontWeight = FontWeight.Bold)
            if (best != null) Text("Canal recomendado: ${best.key}", color = Green, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            val visible = if (band == "2.4 GHz") scores else scores.entries.sortedByDescending { it.value }.take(8).associate { it.key to it.value }
            val max = (visible.values.maxOrNull() ?: 1).coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(90.dp)) {
                val entries = visible.entries.sortedBy { it.key }
                if (entries.isEmpty()) return@Canvas
                val barWidth = size.width / entries.size
                entries.forEachIndexed { index, entry ->
                    val h = (entry.value.toFloat() / max) * (size.height - 18f)
                    drawRect(
                        color = if (entry.key == best?.key) Green else Accent,
                        topLeft = Offset(index * barWidth + 3f, size.height - 18f - h),
                        size = androidx.compose.ui.geometry.Size(barWidth - 6f, h.coerceAtLeast(2f)),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                visible.keys.sorted().forEach { Text("$it", fontSize = 10.sp, color = Color.Gray) }
            }
        }
    }
}

@Composable
fun ConnectionScreen(info: ConnectionInfo, probe: ProbeResult?, trafficSample: TrafficSample? = null) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Conexión actual", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DataRow("Red", info.ssid)
                    DataRow("BSSID", info.bssid)
                    DataRow("IP", info.ip)
                    DataRow("Puerta de enlace", info.gateway)
                    DataRow("DNS", info.dns)
                    DataRow("Máscara", info.netmask)
                    DataRow("Servidor DHCP", info.dhcpServer)
                    DataRow("Concesión DHCP", if (info.leaseSeconds > 0) "${info.leaseSeconds / 60} minutos" else "-")
                    DataRow("Señal", "${info.rssi} dBm")
                    DataRow("Velocidad de enlace", "${info.linkSpeedMbps} Mbps")
                    DataRow("Frecuencia", "${info.frequency} MHz")
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Mediciones", fontWeight = FontWeight.Bold)
                    DataRow("Latencia puerta de enlace", probe?.gatewayLatencyMs?.let { "$it ms" } ?: "Sin medir")
                    DataRow("Latencia internet", probe?.internetLatencyMs?.let { "$it ms" } ?: "Sin medir")
                    DataRow("Pérdida de paquetes", probe?.packetLossPercent?.let { "$it %" } ?: "Sin medir")
                    DataRow("Jitter (variación)", probe?.jitterMs?.let { "$it ms" } ?: "Sin medir")
                    DataRow("Velocidad de bajada", probe?.downloadMbps?.let { "%.1f Mbps".format(it) } ?: "Sin medir")
                    DataRow("Velocidad de subida", probe?.uploadMbps?.let { v -> "%.1f Mbps".format(v) } ?: "No medida")
                    DataRow("Resolución DNS", probe?.dnsLatencyMs?.let { "$it ms" } ?: "Sin medir")
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tráfico total del teléfono en vivo", fontWeight = FontWeight.Bold)
                    val formatRate: (Double) -> String = { mbps ->
                        if (mbps >= 1.0) "%.2f Mbps".format(mbps) else "%.0f KB/s".format(mbps * 125.0)
                    }
                    DataRow("Bajada actual", trafficSample?.let { formatRate(it.rxMbps) } ?: "Midiendo...")
                    DataRow("Subida actual", trafficSample?.let { formatRate(it.txMbps) } ?: "Midiendo...")
                    Text(
                        "Es el tráfico de todo el teléfono (wifi + datos móviles, todas las apps), no solo de esta red. En Android 10+, el tráfico de otros equipos requiere integración con el router.",
                        color = Color.Gray,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
fun DataRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, color = Color.LightGray, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun DevicesScreen(devices: List<LanDevice>, engine: NetworkEngine, onSaveAlias: ((LanDevice, String) -> Unit)? = null) {
    var editingDevice by remember { mutableStateOf<LanDevice?>(null) }
    var pinging by remember { mutableStateOf<LanDevice?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Dispositivos en la red (${devices.size})", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        if (devices.isEmpty()) item { Text("Pulsa Auditar para buscar equipos. Android puede ocultar algunas MAC; aun así verás IP y nombre cuando responda.", color = Color.LightGray) }
        items(devices) { device ->
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row {
                        Text(device.customAlias.ifBlank { device.displayName }, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        when {
                            device.isGateway -> Text("PUERTA DE ENLACE", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            device.isSelf -> Text("ESTE TELÉFONO", color = Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(device.ip, color = Color.LightGray, fontSize = 13.sp)
                    if (device.factoryName.isNotBlank()) Text("Fábrica: ${device.factoryName}", color = Color.LightGray, fontSize = 12.sp)
                    if (device.discoverySource.isNotBlank()) Text("Fuente: ${device.discoverySource}", color = Color.Gray, fontSize = 11.sp)
                    if (device.hostname.isNotBlank()) Text(device.hostname, color = Color.LightGray)
                    if (device.mac.isNotBlank()) Text(device.mac, color = Color.Gray, fontSize = 12.sp)
                    Text(device.deviceType, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    if (device.vendor.isNotBlank()) Text(device.vendor, color = Color.LightGray, fontSize = 13.sp)
                    if (device.services.isNotEmpty()) Text(device.services.joinToString(" · "), color = Accent, fontSize = 12.sp)
                    device.latencyMs?.let { Text("Respuesta al barrido: $it ms", color = Color.Gray, fontSize = 12.sp) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pinging = device }, modifier = Modifier.weight(1f)) { Text("Ping") }
                        if (onSaveAlias != null) {
                            OutlinedButton(onClick = { editingDevice = device }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                                Text(if (device.customAlias.isNotBlank()) "Editar alias" else "Alias")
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
                Text("IP: ${device.ip}", color = Color.LightGray, fontSize = 13.sp)
                val factoryInfo = device.factoryName.ifBlank { device.hostname }
                if (factoryInfo.isNotBlank()) {
                    Text("Fábrica / host: $factoryInfo", color = Color.Gray, fontSize = 12.sp)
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

@Composable
fun SecurityScreen(findings: List<Finding>, networks: List<WifiNetwork>, info: ConnectionInfo) {
    val security = remember(findings, networks, info) {
        findings.filter {
            it.title.contains("WPS", true) || it.title.contains("cifrado", true) ||
                it.title.contains("abierta", true) || it.title.contains("defecto", true) ||
                it.title.contains("varios AP", true)
        }.ifEmpty { Diagnosis.securityFindings(networks, info) }
    }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Auditoría de seguridad", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        if (security.isEmpty()) item { Text("Pulsa Auditar para revisar cifrado, WPS y redes abiertas.", color = Color.LightGray) }
        items(security) { FindingCard(it) }
    }
}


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
        item { Text("Recorrido de cobertura", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        item {
            Text(
                "Camina por el sitio y marca cada zona (Sala, Patio, Aula 3). La app mide la conexión activa cada 2 segundos, sin escaneo completo y sin internet, para respetar los límites de Android.",
                color = Color.LightGray, fontSize = 14.sp,
            )
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp)) {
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
                            Text("AP actual: ${sample.bssid}", color = Color.LightGray, fontSize = 13.sp)
                        }
                        Text(
                            "Zona actual: ${currentSamples.size} mediciones" +
                                (currentZone.averageRssi?.let { " · promedio $it dBm · mínimo ${currentZone.minRssi} · máximo ${currentZone.maxRssi}" } ?: "") +
                                (currentZone.averageLatencyMs?.let { " · latencia media $it ms" } ?: ""),
                            color = Color.LightGray, fontSize = 13.sp,
                        )
                        OutlinedTextField(
                            value = zoneName,
                            onValueChange = onZoneNameChange,
                            label = { Text("Nombre de la zona") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = onSaveZone, enabled = currentSamples.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                            Text("Guardar zona y seguir caminando")
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onFinish,
                                enabled = zones.isNotEmpty() || currentSamples.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                            ) { Text("Terminar y guardar") }
                            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                                Text("Cancelar")
                            }
                        }
                        Text(status, color = Accent, fontSize = 13.sp)
                    } else {
                        Text(
                            "Al llegar a cada punto, espera unos segundos para juntar mediciones y guarda la zona con su nombre. Marca al menos 3 zonas para localizar puntos muertos.",
                            color = Color.LightGray, fontSize = 14.sp,
                        )
                        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Route, contentDescription = null)
                            Spacer(Modifier.size(8.dp))
                            Text("Iniciar recorrido")
                        }
                        if (zones.isNotEmpty()) {
                            Text("Último recorrido en pantalla: ${zones.size} zonas · ${problemZones.size} a atender", color = Accent, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        if (problemZones.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF4A1F1F)), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Zonas a atender", fontWeight = FontWeight.Bold, color = Red)
                        Text(problemZones.joinToString(", ") { "${it.name} (${it.level.label})" }, color = Color.LightGray)
                    }
                }
            }
        }
        items(zones) { zone -> CoverageZoneCard(zone) }
        if (roaming.isNotEmpty()) {
            item { Text("Cambios de AP (roaming)", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            items(roaming) { event ->
                Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(event.zoneName, fontWeight = FontWeight.Bold)
                        Text("${event.fromBssid} -> ${event.toBssid}", color = Color.LightGray, fontSize = 13.sp)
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
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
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
                    color = Color.LightGray, fontSize = 13.sp,
                )
                Text(
                    "${zone.samples.size} mediciones · ${zone.disconnectedCount} sin conexión" +
                        (zone.averageLatencyMs?.let { " · Latencia media $it ms" } ?: ""),
                    color = Color.Gray, fontSize = 12.sp,
                )
            }
        }
    }
}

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
                Text("Recorridos de cobertura", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (walks.isNotEmpty()) TextButton(onClick = onClearWalks) { Text("Borrar") }
            }
        }
        if (walks.isEmpty()) item { Text("Todavía no hay recorridos guardados. Haz uno en la pestaña Recorrido.", color = Color.LightGray) }
        items(walks) { walk ->
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text(walk.ssid, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("${walk.score}/100", color = if (walk.score >= 80) Green else if (walk.score >= 55) Yellow else Red, fontWeight = FontWeight.Bold)
                    }
                    Text(format.format(Date(walk.timestamp)), color = Color.Gray, fontSize = 12.sp)
                    Text(
                        "${walk.zones.size} zonas · ${walk.sampleCount} mediciones · ${walk.problemZones.size} a atender · ${walk.roamingEvents.size} cambios de AP",
                        color = Color.LightGray,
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
                            Text("Cambio de AP en ${event.zoneName}: ${event.fromBssid} -> ${event.toBssid}", color = Color.LightGray, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Historial de auditorías", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (history.isNotEmpty()) TextButton(onClick = onClear) { Text("Borrar") }
            }
        }
        if (history.isEmpty()) item { Text("Todavía no hay auditorías guardadas.", color = Color.LightGray) }
        items(history) { item ->
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row {
                        Text(item.ssid, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("${item.score}/100", color = if (item.score >= 80) Green else if (item.score >= 55) Yellow else Red, fontWeight = FontWeight.Bold)
                    }
                    Text(format.format(Date(item.timestamp)), color = Color.Gray, fontSize = 12.sp)
                    Text(item.summary, color = Color.LightGray)
                    Text("${item.networksCount} redes · ${item.devicesCount} dispositivos", color = Color.Gray, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(
    autoCheck: Boolean,
    autoDownload: Boolean,
    updateState: UpdateState,
    onAutoCheck: (Boolean) -> Unit,
    onAutoDownload: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    themeId: String,
    onThemeChange: (String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Ajustes", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Color de las pantallas", fontWeight = FontWeight.Bold)
                    Text("Elige el tema visual de la app. Se guarda automáticamente.", color = Color.LightGray, fontSize = 14.sp)
                    AppThemes.options.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { option ->
                                val selected = option.id == themeId
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = option.background),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).clickable { onThemeChange(option.id) },
                                ) {
                                    Column(Modifier.padding(12.dp)) {
                                        Row {
                                            Box(Modifier.size(22.dp).background(option.accent, RoundedCornerShape(11.dp)))
                                            Spacer(Modifier.size(8.dp))
                                            Box(Modifier.size(22.dp).background(option.surface, RoundedCornerShape(11.dp)))
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            option.name,
                                            color = option.onBackground,
                                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Normal,
                                        )
                                        if (selected) Text("Seleccionado", color = option.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Actualizaciones desde GitHub", fontWeight = FontWeight.Bold)
                    Text(
                        "Versión instalada: ${BuildConfig.VERSION_NAME}. La app consulta las releases de github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}, descarga el APK nuevo y te pide confirmar la instalación, como exige Android.",
                        color = Color.LightGray, fontSize = 14.sp,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Buscar actualizaciones al abrir", Modifier.weight(1f))
                        Switch(checked = autoCheck, onCheckedChange = onAutoCheck)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Descargar automáticamente", Modifier.weight(1f))
                        Switch(checked = autoDownload, onCheckedChange = onAutoDownload)
                    }
                    Button(onClick = onCheckNow, enabled = updateState !is UpdateState.Checking, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(if (updateState is UpdateState.Checking) "Buscando…" else "Buscar actualización ahora")
                    }
                    if (updateState is UpdateState.UpToDate) Text("Ya tienes la última versión.", color = Green)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Privacidad", fontWeight = FontWeight.Bold)
                    Text(
                        "El escaneo wifi y el historial se quedan en tu teléfono. Solo se usa internet para medir velocidad, latencia y buscar actualizaciones en GitHub.",
                        color = Color.LightGray, fontSize = 14.sp,
                    )
                    Text("Proyecto open source bajo licencia Apache 2.0.", color = Accent, fontSize = 14.sp)
                }
            }
        }
    }
}
