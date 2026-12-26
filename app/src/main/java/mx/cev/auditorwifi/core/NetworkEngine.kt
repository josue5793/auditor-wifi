package mx.cev.auditorwifi.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.system.measureTimeMillis

class NetworkEngine(context: Context) {
    private val appContext = context.applicationContext
    private val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    /**
     * #27: en Android 12+ el WifiInfo de consulta directa viene redactado
     * (SSID "<unknown ssid>", BSSID 02:00:00:00:00:00) aunque el permiso
     * esté concedido. La ruta que sí entrega SSID/BSSID es un
     * NetworkCallback con FLAG_INCLUDE_LOCATION_INFO; aquí se guarda el
     * último WifiInfo recibido por esa vía.
     */
    @Volatile
    private var callbackWifiInfo: WifiInfo? = null

    init {
        registerLocationInfoCallback()
    }

    // Solo se registra en API 31+; el flag exige permiso de ubicación,
    // que la app ya pide en runtime y ssidPermissionGranted() verifica.
    @SuppressLint("NewApi", "MissingPermission")
    private fun registerLocationInfoCallback() {
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()
                val callback = object : ConnectivityManager.NetworkCallback(
                    ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO
                ) {
                    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                        (caps.transportInfo as? WifiInfo)?.let { callbackWifiInfo = it }
                    }

                    override fun onLost(network: Network) {
                        callbackWifiInfo = null
                    }
                }
                cm.registerNetworkCallback(request, callback)
            }
        }
    }

    private fun ssidPermissionGranted(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT < 33) return fine
        val nearby = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.NEARBY_WIFI_DEVICES
        ) == PackageManager.PERMISSION_GRANTED
        return fine || nearby
    }

    val wifiEnabled: Boolean get() = wifi.isWifiEnabled

    /** Resultado del escaneo; [stale] indica datos cacheados o timeout. */
    data class ScanOutcome(val networks: List<WifiNetwork>, val stale: Boolean)

    @SuppressLint("MissingPermission")
    suspend fun scan(): ScanOutcome = withContext(Dispatchers.Main) {
        var stale = false
        val results = withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine<List<ScanResult>> { cont ->
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    runCatching { appContext.unregisterReceiver(this) }
                    if (cont.isActive) cont.resume(runCatching { wifi.scanResults }.getOrDefault(emptyList()))
                }
            }
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            if (Build.VERSION.SDK_INT >= 33) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(receiver, filter)
            }
            cont.invokeOnCancellation { runCatching { appContext.unregisterReceiver(receiver) } }
            val started = runCatching { wifi.startScan() }.getOrDefault(false)
            if (!started && cont.isActive) {
                // Android limitó el escaneo (4 cada 2 min): resultados cacheados.
                stale = true
                runCatching { appContext.unregisterReceiver(receiver) }
                cont.resume(runCatching { wifi.scanResults }.getOrDefault(emptyList()))
            }
            }
        } ?: run {
            // Timeout: seguir con lo que haya, marcado como cacheado.
            stale = true
            runCatching { wifi.scanResults }.getOrDefault(emptyList())
        }
        ScanOutcome(results.map { it.toNetwork() }.sortedByDescending { it.rssi }, stale)
    }

    private fun ScanResult.toNetwork(): WifiNetwork {
        val caps = capabilities.orEmpty()
        val security = when {
            caps.contains("WPA3", true) || caps.contains("SAE", true) -> "WPA3"
            caps.contains("WPA2", true) -> "WPA2"
            caps.contains("WPA", true) -> "WPA"
            caps.contains("WEP", true) -> "WEP"
            else -> "Abierta"
        }
        val width = when (channelWidth) {
            ScanResult.CHANNEL_WIDTH_20MHZ -> 20
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ -> 160
            ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            else -> 20
        }
        @Suppress("DEPRECATION")
        val name = if (Build.VERSION.SDK_INT >= 33) wifiSsid?.toString()?.trim('"') else SSID
        return WifiNetwork(
            ssid = name?.takeIf { it.isNotBlank() } ?: "(oculta)",
            bssid = BSSID.orEmpty(),
            rssi = level,
            frequency = frequency,
            channel = frequencyToChannel(frequency),
            band = bandOf(frequency),
            security = security,
            capabilities = caps,
            channelWidthMhz = width,
        )
    }

    @SuppressLint("MissingPermission", "HardwareIds", "Deprecation")
    fun connectionInfo(): ConnectionInfo {
        // #7: fuente moderna ConnectivityManager/LinkProperties; dhcpInfo solo fallback.
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        // #21: fijar la red con transporte wifi; activeNetwork puede ser VPN o
        // datos móviles y mezclar gateway/DNS de otra red con el SSID wifi.
        val network = cm?.let { manager ->
            @Suppress("DEPRECATION")
            manager.allNetworks.firstOrNull { candidate ->
                manager.getNetworkCapabilities(candidate)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            } ?: manager.activeNetwork
        }
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        val link = network?.let { cm.getLinkProperties(it) }
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val transportInfo = if (Build.VERSION.SDK_INT >= 31) caps?.transportInfo as? WifiInfo else null
        @Suppress("DEPRECATION")
        val legacy = runCatching { wifi.connectionInfo }.getOrNull()
        // #27: el transportInfo de consulta directa puede venir redactado;
        // manda el del callback con FLAG_INCLUDE_LOCATION_INFO.
        val wifiInfo = callbackWifiInfo ?: transportInfo ?: legacy
        @Suppress("DEPRECATION")
        val dhcp = runCatching { wifi.dhcpInfo }.getOrNull()

        var identity = resolveIdentity(
            WifiIdentity(callbackWifiInfo?.ssid, callbackWifiInfo?.bssid),
            WifiIdentity(legacy?.ssid, legacy?.bssid),
            WifiIdentity(transportInfo?.ssid, transportInfo?.bssid),
        )
        if (onWifi && identity.ssid == null) {
            // Respaldo inequívoco desde el escaneo cacheado (#27).
            val cached = runCatching { wifi.scanResults }.getOrDefault(emptyList())
                .map { it.toNetwork() }
            val fallback = scanFallbackIdentity(
                cached, identity.bssid, wifiInfo?.frequency ?: 0, wifiInfo?.rssi ?: -100,
            )
            identity = WifiIdentity(
                ssid = fallback.ssid,
                bssid = identity.bssid ?: fallback.bssid,
            )
        }
        val rawSsid = identity.ssid
        val ssidHidden = onWifi && rawSsid == null
        val ipv4 = link?.linkAddresses?.firstOrNull { it.address is Inet4Address }
        val gateway = link?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress?.takeIf { it != "0.0.0.0" }
            ?: dhcp?.gateway?.takeIf { it != 0 }?.let { intToIp(it) } ?: "-"
        val dns = link?.dnsServers?.mapNotNull { it.hostAddress }?.filter { it.contains('.') }
            ?.joinToString(", ")?.ifBlank { null }
            ?: listOfNotNull(dhcp?.dns1, dhcp?.dns2).filter { it != 0 }
                .joinToString(", ") { intToIp(it) }.ifBlank { "-" }
        val prefix = ipv4?.prefixLength
            ?: dhcp?.netmask?.takeIf { it != 0 }?.let { Integer.bitCount(it) } ?: 24
        return ConnectionInfo(
            ssid = when {
                ssidHidden -> "Wifi conectado (SSID no visible)"
                rawSsid != null -> rawSsid
                else -> "Sin conexión"
            },
            bssid = identity.bssid ?: "-",
            rssi = wifiInfo?.rssi ?: -100,
            linkSpeedMbps = wifiInfo?.linkSpeed ?: 0,
            frequency = wifiInfo?.frequency ?: 0,
            ip = ipv4?.address?.hostAddress
                ?: dhcp?.ipAddress?.takeIf { it != 0 }?.let { intToIp(it) }
                ?: wifiInfo?.ipAddress?.takeIf { it != 0 }?.let { intToIp(it) } ?: "-",
            gateway = gateway,
            dns = dns,
            netmask = dhcp?.netmask?.takeIf { it != 0 }?.let { intToIp(it) }
                ?: prefixToNetmask(prefix),
            dhcpServer = (if (Build.VERSION.SDK_INT >= 30) link?.dhcpServerAddress?.hostAddress else null)
                ?: dhcp?.serverAddress?.takeIf { it != 0 }?.let { intToIp(it) } ?: "-",
            leaseSeconds = dhcp?.leaseDuration ?: 0,
            ssidHiddenByPermission = ssidHidden,
            ssidPermissionGranted = ssidPermissionGranted(),
            prefixLength = prefix,
        )
    }

    /** Entorno DNS de la red wifi para la prueba comparativa (#48). */
    data class DnsEnvironment(
        val networkDns: List<String>,
        val privateDnsActive: Boolean,
        val privateDnsServer: String?,
    )

    fun dnsEnvironment(): DnsEnvironment {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.let { manager ->
            @Suppress("DEPRECATION")
            manager.allNetworks.firstOrNull { candidate ->
                manager.getNetworkCapabilities(candidate)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            } ?: manager.activeNetwork
        }
        val link = network?.let { cm?.getLinkProperties(it) }
        val dns = link?.dnsServers?.mapNotNull { it.hostAddress }
            ?.filter { it.contains('.') } ?: emptyList()
        val privateActive = if (Build.VERSION.SDK_INT >= 28) link?.isPrivateDnsActive == true else false
        val privateServer = if (Build.VERSION.SDK_INT >= 28) link?.privateDnsServerName else null
        return DnsEnvironment(dns, privateActive, privateServer)
    }

    private fun prefixToNetmask(prefix: Int): String {
        if (prefix !in 0..32) return "-"
        val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
        return listOf(24, 16, 8, 0).joinToString(".") { ((mask ushr it) and 0xff).toString() }
    }

    suspend fun probe(gateway: String): ProbeResult = withContext(Dispatchers.IO) {
        val gatewayLat = tcpLatency(gateway, listOf(80, 443, 53)) ?: icmpLatency(gateway)
        // #8: 10 muestras TCP; un timeout = 10% de pérdida, no 25%.
        val internetSamples = (1..10).map { tcpLatency("1.1.1.1", listOf(443)) }
        val ok = internetSamples.filterNotNull().sorted()
        val loss = (internetSamples.size - ok.size) * 100 / internetSamples.size
        val median = ok.getOrNull(ok.size / 2)
        val jitter = if (ok.size >= 2) {
            val ordered = internetSamples.filterNotNull()
            ordered.zipWithNext { a, b -> kotlin.math.abs(b - a) }.average().toLong()
        } else null
        // Nombre aleatorio: evita la caché DNS (~0 ms engañoso).
        val dnsMs = runCatching {
            measureTimeMillis {
                runCatching { InetAddress.getByName("auditor-${UUID.randomUUID()}.example.com") }
            }
        }.getOrNull()
        ProbeResult(
            gatewayLatencyMs = gatewayLat,
            internetLatencyMs = median,
            packetLossPercent = loss,
            downloadMbps = downloadSpeedMbps(),
            uploadMbps = uploadSpeedMbps(),
            dnsLatencyMs = dnsMs,
            jitterMs = jitter,
            internetLatencyMinMs = ok.minOrNull(),
        )
    }

    private fun tcpLatency(host: String, ports: List<Int>): Long? {
        if (host.isBlank() || host == "0.0.0.0" || host == "-") return null
        for (port in ports) {
            val start = System.nanoTime()
            try {
                Socket().use { it.connect(InetSocketAddress(host, port), 1200) }
                return (System.nanoTime() - start) / 1_000_000
            } catch (_: Exception) {
                // Un puerto cerrado también responde rápido en LAN; se intenta el siguiente.
            }
        }
        return null
    }

    private fun icmpLatency(host: String): Long? = runCatching {
        val start = System.nanoTime()
        val reachable = InetAddress.getByName(host).isReachable(1200)
        if (reachable) (System.nanoTime() - start) / 1_000_000 else null
    }.getOrNull()

    /** Prueba corta de bajada: hasta 25 MB u 8 s, sin contar el arranque TCP (#8). */
    private fun downloadSpeedMbps(): Double? = runCatching {
        val maxBytes = 25_000_000L
        val conn = URL("https", "speed.cloudflare.com", "/__down?bytes=$maxBytes").openConnection() as HttpURLConnection
        conn.connectTimeout = 5000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "AuditorWifi/0.2")
        val start = System.nanoTime()
        var read = 0L
        var warmupBytes = 0L
        var warmupNanos = 0L
        conn.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (read < maxBytes) {
                val elapsedMs = (System.nanoTime() - start) / 1_000_000
                if (elapsedMs > 8_000) break
                val n = input.read(buffer)
                if (n <= 0) break
                read += n
                if (warmupNanos == 0L && elapsedMs >= 500) {
                    warmupBytes = read
                    warmupNanos = System.nanoTime()
                }
            }
        }
        val end = System.nanoTime()
        // Si hubo fase de calentamiento medible, la velocidad sale de ahí.
        val measuredBytes = if (warmupNanos > 0 && read > warmupBytes) read - warmupBytes else read
        val measuredSeconds = if (warmupNanos > 0 && read > warmupBytes) {
            (end - warmupNanos) / 1_000_000_000.0
        } else {
            (end - start) / 1_000_000_000.0
        }
        if (measuredBytes > 0 && measuredSeconds > 0) {
            measuredBytes * 8.0 / measuredSeconds / 1_000_000.0
        } else null
    }.getOrNull()

    /**
     * Prueba corta de subida mediante HTTPS POST al mismo servidor de velocidad (`/__up`):
     * envía hasta 10 MB o 8 s usando buffer de 64 KB y descartando los primeros 500 ms
     * de calentamiento para estimar el rendimiento sostenido en Mbps.
     */
    fun uploadSpeedMbps(): Double? = runCatching {
        val maxBytes = 10L * 1024L * 1024L
        val conn = URL("https", "speed.cloudflare.com", "/__up").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 5000
            conn.readTimeout = 15000
            conn.setChunkedStreamingMode(64 * 1024)
            conn.setRequestProperty("User-Agent", "AuditorWifi/0.2")
            conn.setRequestProperty("Content-Type", "application/octet-stream")
            val start = System.nanoTime()
            var sent = 0L
            var warmupBytes = 0L
            var warmupNanos = 0L
            val buffer = ByteArray(64 * 1024)
            conn.outputStream.use { output ->
                while (sent < maxBytes) {
                    val elapsedMs = (System.nanoTime() - start) / 1_000_000
                    if (elapsedMs > 8_000) break
                    val chunk = minOf(buffer.size.toLong(), maxBytes - sent).toInt()
                    output.write(buffer, 0, chunk)
                    sent += chunk
                    if (warmupNanos == 0L && elapsedMs >= 500) {
                        warmupBytes = sent
                        warmupNanos = System.nanoTime()
                    }
                }
                output.flush()
            }
            // #21: el reloj corre hasta que el servidor responde, no hasta
            // escribir en el socket local (eso sobreestimaba la subida).
            runCatching { conn.responseCode }
            val end = System.nanoTime()
            val measuredBytes = if (warmupNanos > 0 && sent > warmupBytes) sent - warmupBytes else sent
            val measuredSeconds = if (warmupNanos > 0 && sent > warmupBytes) {
                (end - warmupNanos) / 1_000_000_000.0
            } else {
                (end - start) / 1_000_000_000.0
            }
            MeasurementNotes.speedMbps(measuredBytes, measuredSeconds)
        } finally {
            runCatching { conn.disconnect() }
        }
    }.getOrNull()

    /**
     * Lee los contadores globales de tráfico del sistema mediante [TrafficStats].
     * Si se proporciona [previous] con una marca de tiempo anterior, calcula las tasas
     * instantáneas de recepción y transmisión en bytes/segundo.
     */
    fun readTrafficSample(previous: TrafficSample? = null): TrafficSample {
        val unsupported = TrafficStats.UNSUPPORTED.toLong()
        val rawRx = TrafficStats.getTotalRxBytes()
        val rawTx = TrafficStats.getTotalTxBytes()
        val rxTotal = if (rawRx != unsupported && rawRx >= 0L) rawRx else 0L
        val txTotal = if (rawTx != unsupported && rawTx >= 0L) rawTx else 0L
        val now = System.currentTimeMillis()
        val dtMs = if (previous != null && previous.timestampMs > 0L) now - previous.timestampMs else 0L
        val rxRate = if (previous != null && dtMs > 0L) {
            ((rxTotal - previous.rxTotalBytes).coerceAtLeast(0L) * 1000L) / dtMs
        } else 0L
        val txRate = if (previous != null && dtMs > 0L) {
            ((txTotal - previous.txTotalBytes).coerceAtLeast(0L) * 1000L) / dtMs
        } else 0L
        return TrafficSample(
            rxBytesPerSec = rxRate,
            txBytesPerSec = txRate,
            rxTotalBytes = rxTotal,
            txTotalBytes = txTotal,
            timestampMs = now,
        )
    }

    /**
     * Descubre dispositivos y nombres anunciados mediante mDNS/DNS-SD usando [NsdManager]
     * para servicios comunes de red local. Devuelve un mapa `ip -> nombreServicio`.
     */
    private fun discoverMdns(timeoutMs: Long = 2200L): Map<String, Pair<String, List<String>>> {
        val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            ?: return emptyMap()
        val serviceTypes = listOf(
            "_http._tcp.",
            "_ipp._tcp.",
            "_googlecast._tcp.",
            "_airplay._tcp.",
            "_raop._tcp.",
            "_smb._tcp.",
            "_ssh._tcp.",
            "_companion-link._tcp.",
            "_printer._tcp.",
            "_pdl-datastream._tcp.",
        )
        val discovered = ConcurrentHashMap<String, Pair<String, MutableList<String>>>()
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        try {
            serviceTypes.forEach { type ->
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
                    override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
                    override fun onDiscoveryStarted(serviceType: String?) = Unit
                    override fun onDiscoveryStopped(serviceType: String?) = Unit
                    override fun onServiceLost(serviceInfo: NsdServiceInfo?) = Unit
                    override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                        val info = serviceInfo ?: return
                        runCatching {
                            @Suppress("DEPRECATION")
                            nsdManager.resolveService(info, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(si: NsdServiceInfo?, errorCode: Int) = Unit
                                override fun onServiceResolved(resolved: NsdServiceInfo?) {
                                    val ip = resolved?.host?.hostAddress ?: return
                                    val name = resolved.serviceName?.trim().orEmpty()
                                    if (name.isNotEmpty()) {
                                        val entry = discovered.getOrPut(ip) { name to mutableListOf() }
                                        synchronized(entry.second) { if (type !in entry.second) entry.second += type }
                                    }
                                }
                            })
                        }
                    }
                }
                val started = runCatching {
                    nsdManager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
                    true
                }.getOrDefault(false)
                if (started) listeners += listener
            }
            if (listeners.isNotEmpty()) {
                runCatching { Thread.sleep(timeoutMs) }
            }
        } finally {
            listeners.forEach { listener ->
                runCatching { nsdManager.stopServiceDiscovery(listener) }
            }
        }
        return discovered.toMap()
    }

    /**
     * Descubre dispositivos mediante SSDP enviando una consulta UDP multicast `M-SEARCH`
     * a `239.255.255.250:1900`. Extrae la cabecera `SERVER:` o `ST:` por IP de origen.
     */
    private fun discoverSsdp(timeoutMs: Long = 1600L): Map<String, String> {
        val discovered = mutableMapOf<String, String>()
        val socket = runCatching { DatagramSocket() }.getOrNull() ?: return emptyMap()
        try {
            socket.soTimeout = 300
            val payload = (
                "M-SEARCH * HTTP/1.1\r\n" +
                    "HOST: 239.255.255.250:1900\r\n" +
                    "MAN: \"ssdp:discover\"\r\n" +
                    "MX: 1\r\n" +
                    "ST: ssdp:all\r\n\r\n"
                ).toByteArray(Charsets.UTF_8)
            val group = InetAddress.getByName("239.255.255.250")
            val packet = DatagramPacket(payload, payload.size, group, 1900)
            runCatching { socket.send(packet) }
            val deadline = System.currentTimeMillis() + timeoutMs
            val recvBuf = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                val recvPacket = DatagramPacket(recvBuf, recvBuf.size)
                val ok = runCatching { socket.receive(recvPacket); true }.getOrDefault(false)
                if (!ok) continue
                val ip = recvPacket.address?.hostAddress ?: continue
                val body = String(recvPacket.data, 0, recvPacket.length, Charsets.UTF_8)
                val lines = body.lines()
                val server = lines.firstOrNull { it.startsWith("SERVER:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim()?.takeIf { it.isNotEmpty() }
                val st = lines.firstOrNull { it.startsWith("ST:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim()?.takeIf { it.isNotEmpty() }
                val label = server ?: st
                if (!label.isNullOrBlank()) discovered.putIfAbsent(ip, label)
            }
        } finally {
            runCatching { socket.close() }
        }
        return discovered
    }

    /** Aviso si la subred es tan grande que el barrido se limitó (#6). */
    var lastDiscoveryWarning: String? = null
        private set

    suspend fun discoverDevices(
        info: ConnectionInfo,
        aliasStorage: DeviceAliasStorage? = null,
    ): List<LanDevice> = withContext(Dispatchers.IO) {
        val ipLong = ipToLong(info.ip) ?: return@withContext emptyList()
        val prefix = info.prefixLength.coerceIn(16, 30)
        val hostBits = 32 - prefix
        val network = ipLong and ((-1L shl hostBits) and 0xffffffffL)
        var totalHosts = (1L shl hostBits) - 2
        var firstHost = network + 1
        lastDiscoveryWarning = null
        // Tope razonable: máximo 1022 equipos (/22) centrados en nuestra /24.
        if (totalHosts > 1022) {
            lastDiscoveryWarning = "Red muy grande (/$prefix): se escaneó solo el bloque cercano a tu IP."
            totalHosts = 1022
            firstHost = (ipLong and 0xffffff00L) - 255
            if (firstHost <= network) firstHost = network + 1
        }
        val arp = readArpTable()
        // #21: sin MulticastLock muchos teléfonos filtran el multicast y
        // mDNS/SSDP no reciben respuestas. Se adquiere solo durante el
        // descubrimiento y ambos corren en paralelo (~2.2 s, no ~3.8 s).
        val multicastLock = runCatching {
            wifi.createMulticastLock("auditor-wifi-discovery").apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
        val (mdnsNames, ssdpNames) = try {
            coroutineScope {
                val mdns = async { discoverMdns() }
                val ssdp = async { discoverSsdp() }
                mdns.await() to ssdp.await()
            }
        } finally {
            runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
        }
        val semaphore = Semaphore(32)
        val found = coroutineScope {
            (0 until totalHosts).map { offset ->
                async {
                    semaphore.withPermit {
                        withTimeoutOrNull(10_000) {
                            val ip = longToIp(firstHost + offset)
                            // #21: latencyMs = solo el tiempo de respuesta al
                            // barrido (ICMP o TCP), sin hostname ni puertos.
                            val icmpStart = System.nanoTime()
                            val icmpOk = runCatching {
                                InetAddress.getByName(ip).isReachable(450)
                            }.getOrDefault(false)
                            val icmpMs = if (icmpOk) (System.nanoTime() - icmpStart) / 1_000_000 else null
                            val tcpMs = if (!icmpOk) tcpLatency(ip, listOf(80, 443, 22, 53, 8080)) else null
                            val tcpOk = tcpMs != null
                            val reachable = icmpOk || tcpOk
                            val mac = arp[ip].orEmpty()
                            val mdnsName = mdnsNames[ip]?.first.orEmpty()
                            val mdnsTypes = mdnsNames[ip]?.second.orEmpty()
                            val ssdpName = ssdpNames[ip].orEmpty()
                            if (!reachable && ip != info.ip && ip != info.gateway && mdnsName.isBlank() && ssdpName.isBlank()) {
                                null
                            } else {
                                val hostname = runCatching { InetAddress.getByName(ip).canonicalHostName }
                                    .getOrDefault("").takeIf { it != ip }.orEmpty()
                                val vendor = vendorOf(mac)
                                val probed = if (reachable) probeServices(ip) else emptyList()
                                val services = (probed.map { it.second } + mdnsTypes).distinct()
                                val openPorts = probed.map { it.first }
                                val factoryName = mdnsName.ifBlank { ssdpName.ifBlank { hostname } }
                                val discoverySource = buildList {
                                    if (icmpOk) add("ICMP")
                                    if (tcpOk) add("TCP")
                                    if (mac.isNotBlank()) add("ARP")
                                    if (hostname.isNotBlank()) add("rDNS")
                                    if (mdnsName.isNotBlank()) add("mDNS")
                                    if (ssdpName.isNotBlank()) add("SSDP")
                                }.joinToString(" · ")
                                val manualType = aliasStorage?.getManualType(mac, ip) ?: ""
                                val classification = DeviceClassifier.classify(
                                    DeviceSignals(
                                        vendor = vendor, hostname = hostname,
                                        factoryName = factoryName, services = services,
                                        openPorts = openPorts, mac = mac,
                                        isGateway = ip == info.gateway, isSelf = ip == info.ip,
                                    ),
                                    DeviceKind.fromNameOrLabel(manualType),
                                )
                                LanDevice(
                                    ip = ip,
                                    hostname = hostname,
                                    mac = mac,
                                    vendor = vendor,
                                    latencyMs = icmpMs ?: tcpMs,
                                    isGateway = ip == info.gateway,
                                    isSelf = ip == info.ip,
                                    deviceType = classification.kind.label,
                                    services = services,
                                    customAlias = aliasStorage?.getAlias(mac, ip) ?: "",
                                    discoverySource = discoverySource,
                                    factoryName = factoryName,
                                    openPorts = openPorts,
                                    classification = classification,
                                    manualType = manualType,
                                )
                            }
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        // #45: releer ARP tras el barrido. El AP conoce clientes asociados
        // que no responden a ICMP/TCP; si quedaron en la tabla ARP se
        // incluyen como «visto en ARP, no responde», sin fingir tipo.
        val arpAfter = readArpTable()
        val foundIps = found.map { it.ip }.toSet()
        val arpOnly = arpAfter.entries
            .filter { (ip, _) -> ip !in foundIps && ip != info.ip }
            .map { (ip, mac) ->
                val vendor = vendorOf(mac)
                val manualType = aliasStorage?.getManualType(mac, ip) ?: ""
                val base = DeviceClassifier.classify(
                    DeviceSignals(vendor = vendor, mac = mac, isGateway = ip == info.gateway),
                    DeviceKind.fromNameOrLabel(manualType),
                )
                val classification = base.copy(
                    signals = base.signals + "Visto en la tabla ARP; no respondió al barrido",
                )
                LanDevice(
                    ip = ip, hostname = "", mac = mac, vendor = vendor,
                    latencyMs = null, isGateway = ip == info.gateway, isSelf = false,
                    deviceType = classification.kind.label, services = emptyList(),
                    customAlias = aliasStorage?.getAlias(mac, ip) ?: "",
                    discoverySource = "ARP (sin respuesta)", factoryName = "",
                    openPorts = emptyList(), classification = classification,
                    manualType = manualType,
                )
            }
        // #45: TTL real con el ping del sistema, solo para equipos ya
        // encontrados que respondieron (no para todo el barrido).
        val enriched = coroutineScope {
            found.map { device ->
                async {
                    if (device.isSelf || device.latencyMs == null) device
                    else {
                        val ttl = pingTtl(device.ip)
                        if (ttl == null) device else {
                            val classification = DeviceClassifier.classify(
                                DeviceSignals(
                                    vendor = device.vendor, hostname = device.hostname,
                                    factoryName = device.factoryName, services = device.services,
                                    openPorts = device.openPorts, mac = device.mac,
                                    isGateway = device.isGateway, isSelf = device.isSelf, ttl = ttl,
                                ),
                                DeviceKind.fromNameOrLabel(device.manualType),
                            )
                            device.copy(
                                classification = classification,
                                deviceType = classification.kind.label,
                            )
                        }
                    }
                }
            }.awaitAll()
        }
        (enriched + arpOnly).sortedBy { ipToLong(it.ip) ?: 0L }
    }

    /** TTL de respuesta con el ping del sistema, sin root (#45). */
    private fun pingTtl(ip: String): Int? = runCatching {
        val process = ProcessBuilder("ping", "-c", "1", "-W", "1", ip)
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        DeviceClassifier.parsePingTtl(output)
    }.getOrNull()

    private fun ipToLong(ip: String): Long? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (part in parts) {
            val octet = part.toLongOrNull()?.takeIf { it in 0..255 } ?: return null
            value = (value shl 8) or octet
        }
        return value
    }

    private fun longToIp(value: Long): String =
        listOf(24, 16, 8, 0).joinToString(".") { ((value ushr it) and 0xff).toString() }

    suspend fun pingOnce(ip: String): Long? = pingDetailed(ip).latencyMs

    /**
     * Ping a un dispositivo indicando el método (#18): primero
     * ICMP/isReachable y, si Android o el equipo lo bloquean, respaldo
     * TCP a puertos comunes indicando el puerto que respondió.
     */
    suspend fun pingDetailed(ip: String): PingResult = withContext(Dispatchers.IO) {
        icmpLatency(ip)?.let { return@withContext PingResult(it, PingMethod.ICMP) }
        for (port in listOf(80, 443, 53, 22, 8080, 8443, 3389, 445, 554, 9100)) {
            val start = System.nanoTime()
            val connected = try {
                Socket().use { it.connect(InetSocketAddress(ip, port), 400) }
                true
            } catch (_: Exception) {
                false
            }
            if (connected) {
                return@withContext PingResult(
                    (System.nanoTime() - start) / 1_000_000, PingMethod.TCP, port,
                )
            }
        }
        PingResult(null, PingMethod.NONE)
    }

    /**
     * Latencia corta a la puerta de enlace para el recorrido (#16).
     * Solo red local: no usa internet. Null si no responde rápido.
     */
    suspend fun quickGatewayLatency(gateway: String): Long? = withContext(Dispatchers.IO) {
        tcpLatency(gateway, listOf(53, 80))
    }

    /** Medición instantánea de la conexión activa para el recorrido (#16). */
    fun coverageSample(gatewayLatencyMs: Long? = null): CoverageSample {
        val info = connectionInfo()
        val connected = info.ssid != "Sin conexión" && info.rssi > -100
        return CoverageSample(
            timestamp = System.currentTimeMillis(),
            connected = connected,
            rssi = if (connected) info.rssi else null,
            ssid = if (connected) info.ssid else "",
            bssid = info.bssid,
            band = if (info.frequency > 0) bandOf(info.frequency) else "",
            channel = if (info.frequency > 0) frequencyToChannel(info.frequency) else 0,
            linkSpeedMbps = info.linkSpeedMbps,
            gatewayLatencyMs = gatewayLatencyMs,
        )
    }

    private fun probeServices(ip: String): List<Pair<Int, String>> {
        val ports = listOf(
            80 to "Web", 443 to "Web segura", 22 to "SSH", 53 to "DNS",
            8080 to "Web alterna", 8443 to "Web segura alterna", 3389 to "Escritorio remoto",
            445 to "Archivos Windows", 139 to "Archivos Windows", 9100 to "Impresora",
            554 to "Cámara RTSP", 37777 to "DVR Dahua", 8000 to "DVR / cámara",
            1883 to "MQTT", 5000 to "NAS / servicio", 62078 to "iPhone",
            631 to "Impresora", 548 to "AFP (Mac)", 5900 to "Pantalla remota",
            8008 to "Chromecast", 7000 to "AirPlay",
        )
        return ports.filter { (port, _) -> tcpConnects(ip, port, 350) }
    }

    private fun tcpConnects(host: String, port: Int, timeoutMs: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
        true
    } catch (_: Exception) {
        false
    }

    private fun readArpTable(): Map<String, String> = runCatching {
        File("/proc/net/arp").readLines().drop(1).mapNotNull { line ->
            val parts = line.split(Regex("\\s+"))
            if (parts.size >= 4 && parts[3] != "00:00:00:00:00:00") parts[0] to parts[3].uppercase() else null
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun vendorOf(mac: String): String {
        val oui = mac.replace(":", "").replace("-", "").take(6).uppercase()
        return when (oui) {
            // OUIs originales del proyecto (19 entradas)
            "5CA6E6", "5CE931", "9483C4", "306893", "503DE5", "54AF97", "A42BB0", "C46E1F", "E894F6" -> "TP-Link"
            "001A2B", "3C7A9F" -> "Equipo de red"
            "D85ED3", "D89EF3" -> "Servidor / PC"
            "DC07F8" -> "DVR / cámara"
            "F4B520", "E0D55E", "1C1B0D", "408D5C", "10FFE0" -> "PC de laboratorio"
            // Apple
            "0017F2", "3C0754", "A483E7", "F01898", "28CFE9" -> "Apple"
            // Samsung
            "001247", "5001BB", "BC20A4", "D022BE", "E458B8" -> "Samsung"
            // Xiaomi
            "009EC8", "286C07", "640980", "7C1DD9", "F8A45F" -> "Xiaomi"
            // TP-Link (adicionales)
            "14CC20", "50C7BF", "60E327", "B04E26", "D80D17" -> "TP-Link"
            // Ubiquiti
            "0418D6", "24A43C", "788A20", "B4FBE4", "F09FC2" -> "Ubiquiti"
            // Cisco
            "00000C", "001BD4", "002699", "6886A7", "F4CF52" -> "Cisco"
            // MikroTik
            "18FD74", "48A98A", "64D154", "B869F4", "CC2DE0" -> "MikroTik"
            // Huawei
            "001882", "00E0FC", "286ED4", "4846FB", "80FB06" -> "Huawei"
            // ZTE
            "0019C6", "146080", "34E0CF", "64136C", "D0154A" -> "ZTE"
            // Google
            "3C5AB4", "546009", "94EB2C", "A47733", "F4F5D8" -> "Google"
            // Amazon
            "00FC8B", "40B4CD", "6837E9", "74C246", "FC65DE" -> "Amazon"
            // Intel
            "001B21", "3413E8", "6805CA", "8C8D28", "A434D9" -> "Intel"
            // Realtek
            "00E04C", "1C3BF3", "525400", "74DA38", "801F02" -> "Realtek"
            // Espressif (ESP8266 / ESP32)
            "240AC4", "30AEA4", "5CCF7F", "84CCA8", "A4CF12" -> "Espressif"
            // Sony
            "0013A9", "001D0D", "30F9ED", "709E29", "AC9B0A" -> "Sony"
            // LG
            "001C62", "10683F", "344DF7", "64BC0C", "A823FE" -> "LG"
            // HP
            "001A4B", "00215A", "3C4A92", "80C16E", "D0BF9C" -> "HP"
            // Epson
            "000048", "0026AB", "44D244", "64EB8C", "9CAE23" -> "Epson"
            // Brother
            "001BA9", "008077", "30055C", "58FB84", "B42200" -> "Brother"
            // Hikvision
            "1868CB", "4419B6", "4CBD8F", "A41437", "C056E3" -> "Hikvision"
            // Dahua
            "14A78B", "38AF29", "4C11BF", "9002A9", "E0508B" -> "Dahua"
            // Motorola
            "000A28", "141AA3", "40786A", "9068C3", "E89120" -> "Motorola"
            // Lenovo
            "0021CC", "28D244", "54E1AD", "60D9A0", "98FA9B" -> "Lenovo"
            // Dell
            "001422", "14FEB5", "3417EB", "54BF64", "B82A72" -> "Dell"
            // Asus
            "049226", "10BF48", "2C56DC", "6045CB", "F46D04" -> "Asus"
            // Netgear
            "00146C", "204E7F", "4494FC", "A040A0", "C03F0E" -> "Netgear"
            // D-Link
            "0015E9", "14D64D", "28107B", "78542E", "C8BE19" -> "D-Link"
            // Linksys
            "0014BF", "0018F8", "20AA4B", "586D8F", "C05627" -> "Linksys"
            else -> ""
        }
    }
}

fun channelScores(networks: List<WifiNetwork>, band: String): Map<Int, Int> {
    val channels = if (band == "2.4 GHz") listOf(1, 6, 11) else listOf(36, 40, 44, 48, 52, 56, 60, 64, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 144, 149, 153, 157, 161, 165)
    return channels.associateWith { channel ->
        networks.filter { it.band == band }.sumOf { net ->
            val distance = kotlin.math.abs(net.channel - channel)
            val overlap = when {
                band == "2.4 GHz" && distance < 5 -> (5 - distance) / 5.0
                band != "2.4 GHz" && distance == 0 -> 1.0
                band != "2.4 GHz" && distance < 4 && net.channelWidthMhz >= 80 -> 0.5
                else -> 0.0
            }
            (overlap * net.qualityPercent).roundToInt()
        }
    }
}
