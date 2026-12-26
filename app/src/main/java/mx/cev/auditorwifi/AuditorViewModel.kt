package mx.cev.auditorwifi

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import mx.cev.auditorwifi.core.AppStateLogic
import mx.cev.auditorwifi.core.AuditDraftState
import mx.cev.auditorwifi.core.AuditDraftStorage
import mx.cev.auditorwifi.core.AuditSnapshot
import mx.cev.auditorwifi.core.AuditStorage
import mx.cev.auditorwifi.core.ConnectionInfo
import mx.cev.auditorwifi.core.CoverageDraft
import mx.cev.auditorwifi.core.CoverageLogic
import mx.cev.auditorwifi.core.CoverageSample
import mx.cev.auditorwifi.core.CoverageStorage
import mx.cev.auditorwifi.core.CoverageWalk
import mx.cev.auditorwifi.core.CoverageZone
import mx.cev.auditorwifi.core.DeviceAliasStorage
import mx.cev.auditorwifi.core.DeviceClassifier
import mx.cev.auditorwifi.core.DeviceKind
import mx.cev.auditorwifi.core.TracerouteEngine
import mx.cev.auditorwifi.core.TracerouteHop
import mx.cev.auditorwifi.core.Diagnosis
import mx.cev.auditorwifi.core.DnsBenchmarkEngine
import mx.cev.auditorwifi.core.DnsLogic
import mx.cev.auditorwifi.core.DnsReport
import mx.cev.auditorwifi.core.DnsResult
import mx.cev.auditorwifi.core.Finding
import mx.cev.auditorwifi.core.LanDevice
import mx.cev.auditorwifi.core.MeasurementNotes
import mx.cev.auditorwifi.core.NetworkEngine
import mx.cev.auditorwifi.core.ProbeResult
import mx.cev.auditorwifi.core.RoamingEvent
import mx.cev.auditorwifi.core.Severity
import mx.cev.auditorwifi.core.WakeOnLanLogic
import mx.cev.auditorwifi.core.WakeOnLanSender
import mx.cev.auditorwifi.core.WolDevice
import mx.cev.auditorwifi.core.WolStorage
import mx.cev.auditorwifi.core.WolWatchState
import mx.cev.auditorwifi.core.TrafficSample
import mx.cev.auditorwifi.core.WifiNetwork
import mx.cev.auditorwifi.core.bandOf
import mx.cev.auditorwifi.core.countInterferingNetworks
import mx.cev.auditorwifi.core.frequencyToChannel
import mx.cev.auditorwifi.update.UpdateManager
import mx.cev.auditorwifi.update.UpdateState
import java.io.File

/**
 * Estado y orquestación de la app fuera de la composición (#9).
 *
 * Sobrevive a rotación por ser ViewModel y a muerte del proceso porque
 * auditoría y recorrido se guardan como borradores locales restaurables.
 */
class AuditorViewModel(application: Application) : AndroidViewModel(application) {
    private val context get() = getApplication<Application>()
    val engine = NetworkEngine(context)
    private val storage = AuditStorage(context)
    private val coverageStorage = CoverageStorage(context)
    private val draftStorage = AuditDraftStorage(context)
    val updater = UpdateManager(context)
    private val aliasStorage = DeviceAliasStorage(context)

    var trafficSample by mutableStateOf<TrafficSample?>(null)
        private set
    var tab by mutableStateOf(Tab.INICIO)
        private set
    var loading by mutableStateOf(false)
        private set
    var auditWarnings by mutableStateOf<List<String>>(emptyList())
        private set
    var status by mutableStateOf("Listo para auditar")
        private set
    var info by mutableStateOf(ConnectionInfo())
        private set
    var networks by mutableStateOf<List<WifiNetwork>>(emptyList())
        private set
    var devices by mutableStateOf<List<LanDevice>>(emptyList())
        private set
    var probe by mutableStateOf<ProbeResult?>(null)
        private set
    var score by mutableStateOf<Int?>(null)
        private set
    var findings by mutableStateOf<List<Finding>>(emptyList())
        private set
    var history by mutableStateOf(storage.load())
        private set
    var walks by mutableStateOf(coverageStorage.load())
        private set
    var latestWalk by mutableStateOf<CoverageWalk?>(walks.firstOrNull())
        private set
    var walkRunning by mutableStateOf(false)
        private set
    var walkSsid by mutableStateOf("")
        private set
    var walkZoneName by mutableStateOf("Zona 1")
        private set
    var walkZones by mutableStateOf<List<CoverageZone>>(emptyList())
        private set
    var walkSamples by mutableStateOf<List<CoverageSample>>(emptyList())
        private set
    var walkRoaming by mutableStateOf<List<RoamingEvent>>(emptyList())
        private set
    var lastWalkSample by mutableStateOf<CoverageSample?>(null)
        private set
    var pendingWalk by mutableStateOf(false)
    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set
    var autoCheck by mutableStateOf(updater.autoCheck)
        private set
    var autoDownload by mutableStateOf(updater.autoDownload)
        private set
    // Herramientas (#41) y traceroute (#44)
    private val toolsPrefs = context.getSharedPreferences("tools", android.content.Context.MODE_PRIVATE)
    private val tracerouteEngine = TracerouteEngine()
    // "lastTool" era la clave de la integración PR #58; se lee como respaldo.
    var lastTool by mutableStateOf(
        toolsPrefs.getString("last_tool", null)
            ?: toolsPrefs.getString("lastTool", null)?.takeIf { it.isNotBlank() }
    )
        private set
    var tracerouteDestination by mutableStateOf("8.8.8.8")
        private set
    var tracerouteRunning by mutableStateOf(false)
        private set
    var tracerouteHops by mutableStateOf<List<TracerouteHop>>(emptyList())
        private set
    var tracerouteSummary by mutableStateOf("")
        private set
    private var tracerouteJob: Job? = null

    // Prueba DNS (#48-#50)
    private val dnsEngine = DnsBenchmarkEngine()
    var dnsRunning by mutableStateOf(false)
        private set
    var dnsProgressDone by mutableStateOf(0)
        private set
    var dnsProgressTotal by mutableStateOf(0)
        private set
    var dnsPartialResults by mutableStateOf<List<DnsResult>>(emptyList())
        private set
    var dnsReport by mutableStateOf<DnsReport?>(null)
        private set
    private var dnsJob: Job? = null

    // Wake-on-LAN (#51-#54)
    private val wolStorage = WolStorage(context)
    private val wolSender = WakeOnLanSender()
    var wolDevices by mutableStateOf(wolStorage.load())
        private set
    var wolRequirementsSeen by mutableStateOf(wolStorage.requirementsSeen)
        private set
    var wolWatchState by mutableStateOf(WolWatchState.IDLE)
        private set
    var wolWatchMessage by mutableStateOf("")
        private set
    var wolWatchingMac by mutableStateOf<String?>(null)
        private set
    private var wolJob: Job? = null

    private var auditJob: Job? = null
    private var walkJob: Job? = null
    private var walkStartedAt: Long = 0L

    init {
        restoreDrafts()
        info = engine.connectionInfo()
        if (updater.autoCheck) viewModelScope.launch { checkUpdates() }
        viewModelScope.launch {
            while (true) {
                trafficSample = engine.readTrafficSample(trafficSample)
                delay(1500L)
            }
        }
        if (walkRunning) startWalkLoop()
    }

    private fun restoreDrafts() {
        draftStorage.load()?.let { draft ->
            tab = Tab.valueOf(
                AppStateLogic.restoredTabName(
                    draft.tabName, Tab.entries.map { it.name }, Tab.INICIO.name,
                )
            )
            status = draft.restoredStatus()
            info = draft.info
            networks = draft.networks
            devices = draft.devices
            probe = draft.probe
            score = draft.score
            findings = draft.findings
            auditWarnings = draft.warnings
        }
        val walkDraft = coverageStorage.loadDraft()
        if (AppStateLogic.shouldRestoreWalk(walkDraft) && walkDraft != null) {
            walkSsid = walkDraft.ssid
            walkZoneName = walkDraft.zoneName
            walkZones = walkDraft.zones
            walkSamples = walkDraft.currentSamples
            walkRoaming = walkDraft.roamingEvents
            lastWalkSample = walkDraft.lastSample
            walkStartedAt = walkDraft.startedAt
            walkRunning = true
            tab = Tab.RECORRIDO
            status = "Recorrido restaurado tras cerrarse la app: sigue caminando o termínalo cuando quieras."
        }
    }

    private fun persistAuditDraft() {
        draftStorage.save(
            AuditDraftState(
                tabName = tab.name,
                status = status,
                loading = loading,
                info = info,
                networks = networks,
                devices = devices,
                probe = probe,
                score = score,
                findings = findings,
                warnings = auditWarnings,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    private fun persistWalkDraft() {
        if (!walkRunning) return
        coverageStorage.saveDraft(
            CoverageDraft(
                ssid = walkSsid,
                zoneName = walkZoneName,
                zones = walkZones,
                currentSamples = walkSamples,
                roamingEvents = walkRoaming,
                running = true,
                startedAt = walkStartedAt,
            )
        )
    }

    fun selectTab(newTab: Tab) {
        tab = newTab
        persistAuditDraft()
    }

    fun updateWalkZoneName(name: String) {
        walkZoneName = name
        persistWalkDraft()
    }

    fun hasPermissions(): Boolean {
        val location = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT < 33) return location
        val nearby = ContextCompat.checkSelfPermission(
            context, Manifest.permission.NEARBY_WIFI_DEVICES,
        ) == PackageManager.PERMISSION_GRANTED
        return location || nearby
    }

    fun onPermissionsResult() {
        if (hasPermissions()) {
            if (pendingWalk) {
                pendingWalk = false
                startWalk()
            } else startAudit()
        } else {
            pendingWalk = false
            status = "Sin permiso no puedo escanear redes wifi ni identificar el SSID. " +
                "Concede el permiso de ubicación/dispositivos cercanos para auditar."
            persistAuditDraft()
        }
    }

    fun startAudit() {
        if (loading) return
        auditJob = viewModelScope.launch { runAudit() }
    }

    fun cancelAudit() = auditJob?.cancel()

    private suspend fun runAudit(save: Boolean = true) {
        if (!engine.wifiEnabled) {
            status = "El wifi está apagado. Enciéndelo y vuelve a intentar."
            persistAuditDraft()
            return
        }
        loading = true
        val warnings = mutableListOf<String>()
        auditWarnings = emptyList()
        try {
            status = "Escaneando redes cercanas…"
            persistAuditDraft()
            info = engine.connectionInfo()
            val scanOutcome = engine.scan()
            networks = scanOutcome.networks
            if (scanOutcome.stale) {
                warnings += "Android limitó el escaneo: las redes mostradas pueden ser de hace " +
                    "unos minutos. Espera unos segundos y reintenta para datos frescos."
            }
            status = "Midiendo latencia y velocidad…"
            persistAuditDraft()
            probe = engine.probe(info.gateway)
            status = "Escaneando tu red local para localizar dispositivos. " +
                "Hazlo solo en redes propias o con permiso…"
            persistAuditDraft()
            devices = engine.discoverDevices(info, aliasStorage)
            engine.lastDiscoveryWarning?.let { warnings += it }
            val (s, f) = Diagnosis.evaluate(info, networks, probe, devices)
            score = s
            findings = f
            auditWarnings = warnings.toList()
            status = MeasurementNotes.statusWithWarnings("Auditoría completa", warnings)
            if (save) {
                val now = System.currentTimeMillis()
                val current = networks.firstOrNull { it.bssid.equals(info.bssid, true) }
                val connected = info.ssid != "Sin conexión"
                storage.save(
                    AuditSnapshot(
                        id = now,
                        timestamp = now,
                        ssid = info.ssid,
                        score = s,
                        summary = (f.firstOrNull {
                            it.severity == Severity.BAD || it.severity == Severity.WARN
                        }?.title ?: "Sin problemas graves") +
                            if (scanOutcome.stale) " (escaneo cacheado)" else "",
                        findings = f,
                        networksCount = networks.size,
                        devicesCount = devices.size,
                        // Métricas para comparar antes/después (#15); lo no
                        // medido queda null y se muestra como «sin dato».
                        rssiDbm = if (connected) info.rssi else null,
                        channel = current?.channel
                            ?: frequencyToChannel(info.frequency).takeIf { it > 0 },
                        band = current?.band
                            ?: if (info.frequency > 0) bandOf(info.frequency) else null,
                        security = current?.security,
                        linkSpeedMbps = info.linkSpeedMbps.takeIf { it > 0 },
                        neighborNetworks = networks.count { !it.bssid.equals(info.bssid, true) },
                        interferingNetworks = if (current != null) {
                            countInterferingNetworks(networks, info)
                        } else null,
                        gatewayLatencyMs = probe?.gatewayLatencyMs,
                        internetLatencyMs = probe?.internetLatencyMs,
                        packetLossPercent = probe?.packetLossPercent,
                        jitterMs = probe?.jitterMs,
                        downloadMbps = probe?.downloadMbps,
                        uploadMbps = probe?.uploadMbps,
                        securityIssues = Diagnosis.securityFindings(networks, info)
                            .count { it.severity == Severity.WARN || it.severity == Severity.BAD },
                    )
                )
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
            persistAuditDraft()
        }
    }

    fun startWalk() {
        if (!engine.wifiEnabled) {
            status = "El wifi está apagado. Enciéndelo y vuelve a intentar el recorrido."
            persistAuditDraft()
            return
        }
        info = engine.connectionInfo()
        walkSsid = if (info.ssid == "Sin conexión") "" else info.ssid
        walkZones = emptyList()
        walkSamples = emptyList()
        walkRoaming = emptyList()
        lastWalkSample = null
        walkZoneName = "Zona 1"
        walkStartedAt = System.currentTimeMillis()
        walkRunning = true
        tab = Tab.RECORRIDO
        status = "Recorrido en curso: camina a la primera zona, espera unos segundos y guárdala con su nombre."
        persistWalkDraft()
        persistAuditDraft()
        startWalkLoop()
    }

    private fun startWalkLoop() {
        if (walkJob?.isActive == true) return
        walkJob = viewModelScope.launch {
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
                persistWalkDraft()
                tick++
                delay(2000)
            }
        }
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
        persistWalkDraft()
        return true
    }

    fun finishWalk() {
        val draft = CoverageDraft(
            ssid = walkSsid, zoneName = walkZoneName, zones = walkZones,
            currentSamples = walkSamples, roamingEvents = walkRoaming,
            running = walkRunning, startedAt = walkStartedAt,
        )
        val now = System.currentTimeMillis()
        val walk = draft.toWalk(id = now, timestamp = now, fallbackSsid = info.ssid)
        if (walk == null) {
            status = "Marca al menos una zona antes de terminar el recorrido."
            return
        }
        coverageStorage.save(walk)
        coverageStorage.clearDraft()
        walks = coverageStorage.load()
        latestWalk = walk
        walkZones = walk.zones
        walkSamples = emptyList()
        walkRunning = false
        walkJob?.cancel()
        status = if (walk.zones.size < 3) {
            "Recorrido guardado con ${walk.zones.size} zona(s). " +
                "Para localizar puntos muertos conviene marcar al menos 3."
        } else {
            "Recorrido guardado: ${walk.zones.size} zonas, ${walk.problemZones.size} a atender. " +
                "Está en Historial y puede ir en el PDF."
        }
        persistAuditDraft()
    }

    fun cancelWalk() {
        walkRunning = false
        walkJob?.cancel()
        coverageStorage.clearDraft()
        walkZones = emptyList()
        walkSamples = emptyList()
        walkRoaming = emptyList()
        lastWalkSample = null
        walkZoneName = "Zona 1"
        status = "Recorrido cancelado sin guardar."
        persistAuditDraft()
    }

    /** Corrección manual de tipo (#45); null vuelve a clasificación automática. */
    fun saveManualType(device: LanDevice, kind: DeviceKind?) {
        aliasStorage.setManualType(device.mac, device.ip, kind?.name ?: "")
        devices = devices.map {
            if (it.ip == device.ip && it.mac == device.mac) {
                val updated = it.copy(manualType = kind?.name ?: "")
                val classification = DeviceClassifier.classify(updated, kind)
                updated.copy(classification = classification, deviceType = classification.kind.label)
            } else it
        }
        persistAuditDraft()
    }

    fun saveAlias(device: LanDevice, alias: String) {
        val clean = alias.trim()
        aliasStorage.setAlias(device.mac, device.ip, clean)
        devices = devices.map {
            if (it.ip == device.ip && it.mac == device.mac) it.copy(customAlias = clean) else it
        }
        persistAuditDraft()
    }

    /** Nota del cambio realizado, guardada en la auditoría «después» (#15). */
    fun saveChangeNote(snapshotId: Long, note: String) {
        storage.updateChangeNote(snapshotId, note)
        history = storage.load()
    }

    fun clearHistory() {
        storage.clear()
        history = emptyList()
    }

    fun clearWalks() {
        coverageStorage.clear()
        walks = emptyList()
        latestWalk = null
    }

    suspend fun checkUpdates(manual: Boolean = false) {
        updateState = UpdateState.Checking
        try {
            // #35: no competir por red con la auditoría en curso.
            while (loading) delay(1000)
            val found = updater.check()
            if (found == null) {
                updateState = UpdateState.UpToDate
                if (manual) status = "Ya tienes la última versión (${BuildConfig.VERSION_NAME})."
            } else if (updater.autoDownload) {
                updateState = UpdateState.Downloading(found, 0)
                val file = updater.download(found) { pct ->
                    updateState = UpdateState.Downloading(found, pct)
                }
                updateState = UpdateState.ReadyToInstall(found, file)
            } else {
                updateState = UpdateState.Available(found)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateState = UpdateState.Error(UpdateManager.friendlyError(e))
        }
        persistAuditDraft()
    }

    fun checkUpdatesNow() {
        viewModelScope.launch { checkUpdates(manual = true) }
    }

    fun downloadUpdate(update: mx.cev.auditorwifi.update.UpdateInfo) {
        viewModelScope.launch {
            updateState = UpdateState.Downloading(update, 0)
            runCatching {
                val file = updater.download(update) { pct ->
                    updateState = UpdateState.Downloading(update, pct)
                }
                updateState = UpdateState.ReadyToInstall(update, file)
            }.onFailure {
                updateState = UpdateState.Error(UpdateManager.friendlyError(it, downloading = true))
            }
        }
    }

    fun installUpdate(file: File) {
        if (updater.canInstall()) updater.install(file) else updater.requestInstallPermission()
    }

    fun dismissUpdate() {
        updateState = UpdateState.Idle
    }

    fun updateAutoCheck(value: Boolean) {
        autoCheck = value
        updater.autoCheck = value
    }

    fun updateAutoDownload(value: Boolean) {
        autoDownload = value
        updater.autoDownload = value
    }

    // --- Herramientas (#41) y traceroute (#44) ---

    private fun markToolUsed(name: String) {
        lastTool = name
        toolsPrefs.edit().putString("last_tool", name).putString("lastTool", name).apply()
    }

    fun openTools() = selectTab(Tab.HERRAMIENTAS)

    fun openTraceroute() {
        markToolUsed("Traceroute")
        selectTab(Tab.TRACEROUTE)
    }

    fun updateTracerouteDestination(value: String) {
        tracerouteDestination = value
    }

    fun startTraceroute() {
        if (tracerouteRunning) return
        markToolUsed("Traceroute")
        tracerouteRunning = true
        tracerouteHops = emptyList()
        tracerouteSummary = ""
        tracerouteJob = viewModelScope.launch {
            try {
                val result = tracerouteEngine.run(tracerouteDestination) { hop ->
                    tracerouteHops = tracerouteHops + hop
                }
                tracerouteSummary = result.summary
            } catch (e: CancellationException) {
                tracerouteSummary = "Traceroute cancelado. " +
                    if (tracerouteHops.isEmpty()) "No se midió ningún salto."
                    else "Se conservaron los ${tracerouteHops.size} salto(s) ya medidos."
                throw e
            } catch (e: Exception) {
                tracerouteSummary = "No se pudo completar el traceroute: ${e.message ?: "error desconocido"}."
            } finally {
                tracerouteRunning = false
            }
        }
    }

    fun cancelTraceroute() = tracerouteJob?.cancel()

    fun openDns() {
        markToolUsed("Prueba DNS")
        selectTab(Tab.DNS)
    }

    fun startDnsBenchmark() {
        if (dnsRunning) return
        markToolUsed("Prueba DNS")
        dnsRunning = true
        dnsReport = null
        dnsPartialResults = emptyList()
        dnsProgressDone = 0
        dnsProgressTotal = 0
        dnsJob = viewModelScope.launch {
            try {
                val env = engine.dnsEnvironment()
                val resolvers = DnsLogic.resolvers(env.networkDns)
                val results = dnsEngine.run(resolvers) { done, total, partial ->
                    dnsProgressDone = done
                    dnsProgressTotal = total
                    dnsPartialResults = partial
                }
                dnsReport = DnsLogic.report(results, env.privateDnsActive, env.privateDnsServer)
            } catch (e: CancellationException) {
                // Se conservan los resultados parciales ya medidos.
                throw e
            } catch (e: Exception) {
                dnsReport = DnsReport(
                    results = dnsPartialResults,
                    recommendation = "No se pudo completar la prueba DNS: ${e.message ?: "error desconocido"}.",
                    warnings = emptyList(),
                )
            } finally {
                dnsRunning = false
            }
        }
    }

    fun cancelDnsBenchmark() = dnsJob?.cancel()

    // --- Wake-on-LAN (#51-#54) ---

    fun openWakeOnLan() {
        markToolUsed("Wake-on-LAN")
        info = engine.connectionInfo()
        selectTab(Tab.WAKE_ON_LAN)
    }

    fun markWolRequirementsSeen() {
        wolRequirementsSeen = true
        wolStorage.requirementsSeen = true
    }

    fun saveWolDevice(device: WolDevice) {
        wolDevices = WakeOnLanLogic.upsert(wolDevices, device)
        wolStorage.save(wolDevices)
    }

    fun deleteWolDevice(device: WolDevice) {
        if (wolWatchingMac == device.id) cancelWolWatch()
        wolDevices = WakeOnLanLogic.remove(wolDevices, device.mac)
        wolStorage.save(wolDevices)
    }

    /**
     * Alta desde un equipo descubierto (#54), sin teclear la MAC.
     * Si Android ocultó la MAC, lo dice y no inventa nada.
     */
    fun addWolFromDiscovered(device: LanDevice) {
        val mac = WakeOnLanLogic.normalizeMac(device.mac)
        if (mac == null) {
            status = "Android no entregó la MAC de «${device.displayName}», así que no se puede " +
                "dar de alta para Wake-on-LAN sin teclearla. Agrégala a mano en Herramientas."
            selectTab(Tab.HERRAMIENTAS)
            return
        }
        val name = device.customAlias.ifBlank { device.displayName }
        saveWolDevice(WolDevice(name = name, mac = mac, ip = device.ip))
        status = "«$name» quedó en equipos frecuentes de Wake-on-LAN."
        openWakeOnLan()
    }

    /**
     * Envía el paquete mágico y, si hay IP guardada, vigila con ping
     * hasta 2 minutos (#53): es la única confirmación de que despertó.
     */
    fun wakeWolDevice(device: WolDevice) {
        wolJob?.cancel()
        markToolUsed("Wake-on-LAN")
        wolWatchingMac = device.id
        wolWatchState = WolWatchState.SENDING
        wolWatchMessage = WakeOnLanLogic.watchMessage(WolWatchState.SENDING, device.name)
        wolJob = viewModelScope.launch {
            try {
                info = engine.connectionInfo()
                val targets = WakeOnLanLogic.targets(device, info.ip, info.prefixLength)
                wolSender.send(device, targets)
                if (device.ip.isBlank()) {
                    wolWatchState = WolWatchState.SENT_NO_IP
                    wolWatchMessage = WakeOnLanLogic.watchMessage(WolWatchState.SENT_NO_IP, device.name)
                    return@launch
                }
                wolWatchState = WolWatchState.WAITING
                val startedAt = System.currentTimeMillis()
                while (true) {
                    val elapsed = (System.currentTimeMillis() - startedAt) / 1000
                    if (elapsed * 1000 >= WakeOnLanLogic.WATCH_TIMEOUT_MS) {
                        wolWatchState = WolWatchState.TIMEOUT
                        wolWatchMessage = WakeOnLanLogic.watchMessage(WolWatchState.TIMEOUT, device.name)
                        break
                    }
                    wolWatchMessage = WakeOnLanLogic.watchMessage(
                        WolWatchState.WAITING, device.name, elapsedSeconds = elapsed,
                    )
                    val result = engine.pingDetailed(device.ip)
                    if (result.answered) {
                        val totalElapsed = (System.currentTimeMillis() - startedAt) / 1000
                        wolWatchState = WolWatchState.AWAKE
                        wolWatchMessage = WakeOnLanLogic.watchMessage(
                            WolWatchState.AWAKE, device.name,
                            elapsedSeconds = totalElapsed,
                            methodLabel = result.methodLabel,
                            latencyMs = result.latencyMs,
                        )
                        break
                    }
                    delay(2000)
                }
            } catch (e: CancellationException) {
                if (wolWatchState == WolWatchState.WAITING ||
                    wolWatchState == WolWatchState.SENDING
                ) {
                    wolWatchState = WolWatchState.CANCELLED
                    wolWatchMessage = WakeOnLanLogic.watchMessage(WolWatchState.CANCELLED, device.name)
                }
                throw e
            } catch (e: Exception) {
                wolWatchState = WolWatchState.ERROR
                wolWatchMessage = WakeOnLanLogic.watchMessage(WolWatchState.ERROR, device.name) +
                    (e.message?.let { " Detalle: $it." } ?: "")
            } finally {
                if (wolWatchState != WolWatchState.WAITING &&
                    wolWatchState != WolWatchState.SENDING
                ) {
                    wolWatchingMac = null
                }
            }
        }
    }

    fun cancelWolWatch() = wolJob?.cancel()
}
