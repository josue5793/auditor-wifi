package mx.cev.auditorwifi.core

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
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
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.Inet4Address
import java.net.URL
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.system.measureTimeMillis

class NetworkEngine(context: Context) {
    private val appContext = context.applicationContext
    private val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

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
        val network = cm?.activeNetwork
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        val link = network?.let { cm.getLinkProperties(it) }
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val transportInfo = if (Build.VERSION.SDK_INT >= 31) caps?.transportInfo as? WifiInfo else null
        @Suppress("DEPRECATION")
        val legacy = runCatching { wifi.connectionInfo }.getOrNull()
        val wifiInfo = transportInfo ?: legacy
        @Suppress("DEPRECATION")
        val dhcp = runCatching { wifi.dhcpInfo }.getOrNull()

        val rawSsid = wifiInfo?.ssid?.trim('"')?.takeIf { it.isNotBlank() }
        val ssidHidden = onWifi && (rawSsid == null || rawSsid == "<unknown ssid>")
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
                rawSsid != null && rawSsid != "<unknown ssid>" -> rawSsid
                else -> "Sin conexión"
            },
            bssid = wifiInfo?.bssid?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" } ?: "-",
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
            prefixLength = prefix,
        )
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
        val conn = URL("https://speed.cloudflare.com/__down?bytes=$maxBytes").openConnection() as HttpURLConnection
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

    /** Aviso si la subred es tan grande que el barrido se limitó (#6). */
    var lastDiscoveryWarning: String? = null
        private set

    suspend fun discoverDevices(info: ConnectionInfo): List<LanDevice> = withContext(Dispatchers.IO) {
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
        val semaphore = Semaphore(32)
        coroutineScope {
            (0 until totalHosts).map { offset ->
                async {
                    semaphore.withPermit {
                        withTimeoutOrNull(10_000) {
                            val ip = longToIp(firstHost + offset)
                            val start = System.nanoTime()
                            val reachable = runCatching {
                                InetAddress.getByName(ip).isReachable(450)
                            }.getOrDefault(false) ||
                                tcpLatency(ip, listOf(80, 443, 22, 53, 8080)) != null
                            if (!reachable && ip != info.ip && ip != info.gateway) {
                                null
                            } else {
                                val mac = arp[ip].orEmpty()
                                val hostname = runCatching { InetAddress.getByName(ip).canonicalHostName }
                                    .getOrDefault("").takeIf { it != ip }.orEmpty()
                                val vendor = vendorOf(mac)
                                val services = if (reachable) probeServices(ip) else emptyList()
                                LanDevice(
                                    ip = ip,
                                    hostname = hostname,
                                    mac = mac,
                                    vendor = vendor,
                                    latencyMs = (System.nanoTime() - start) / 1_000_000,
                                    isGateway = ip == info.gateway,
                                    isSelf = ip == info.ip,
                                    deviceType = deviceTypeOf(
                                        hostname, vendor, services,
                                        ip == info.gateway, ip == info.ip,
                                    ),
                                    services = services,
                                )
                            }
                        }
                    }
                }
            }.awaitAll().filterNotNull().sortedBy { ipToLong(it.ip) ?: 0L }
        }
    }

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
                Socket().use { it.connect(InetSocketAddress(ip, port), 700) }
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

    private fun probeServices(ip: String): List<String> {
        val ports = listOf(
            80 to "Web", 443 to "Web segura", 22 to "SSH", 53 to "DNS",
            8080 to "Web alterna", 8443 to "Web segura alterna", 3389 to "Escritorio remoto",
            445 to "Archivos Windows", 139 to "Archivos Windows", 9100 to "Impresora",
            554 to "Cámara RTSP", 37777 to "DVR Dahua", 8000 to "DVR / cámara",
            1883 to "MQTT", 5000 to "NAS / servicio", 62078 to "iPhone",
        )
        return ports.filter { (port, _) -> tcpConnects(ip, port, 350) }.map { it.second }.distinct()
    }

    private fun tcpConnects(host: String, port: Int, timeoutMs: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
        true
    } catch (_: Exception) {
        false
    }

    private fun deviceTypeOf(
        hostname: String,
        vendor: String,
        services: List<String>,
        isGateway: Boolean,
        isSelf: Boolean,
    ): String {
        val name = hostname.lowercase()
        return when {
            isSelf -> "Este teléfono"
            isGateway -> "Router / puerta de enlace"
            services.any { it.contains("DVR") || it.contains("RTSP") } -> "DVR / cámara"
            services.contains("Impresora") -> "Impresora"
            name.contains("servidor") || name.contains("server") -> "Servidor"
            name.contains("informatica") || name.contains("lab") || vendor == "PC de laboratorio" -> "PC de laboratorio"
            name.contains("archer") || name.contains("tp-link") || name.contains("wr841") || vendor == "TP-Link" -> "Router / punto de acceso"
            name.contains("switch") || name.contains("sg2218") -> "Switch"
            name.contains("moto") || name.contains("galaxy") || name.contains("redmi") || name.contains("iphone") || services.contains("iPhone") -> "Teléfono"
            name.contains("tv") || name.contains("chromecast") || name.contains("roku") -> "TV / reproductor"
            services.contains("Escritorio remoto") || services.contains("Archivos Windows") -> "Computadora Windows"
            services.contains("SSH") -> "Equipo Linux / servidor"
            services.isNotEmpty() -> "Equipo con servicios de red"
            else -> "Desconocido"
        }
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
            "5CA6E6", "5CE931", "9483C4", "306893", "503DE5", "54AF97", "A42BB0", "C46E1F", "E894F6" -> "TP-Link"
            "001A2B", "3C7A9F" -> "Equipo de red"
            "D85ED3", "D89EF3" -> "Servidor / PC"
            "DC07F8" -> "DVR / cámara"
            "F4B520", "E0D55E", "1C1B0D", "408D5C", "10FFE0" -> "PC de laboratorio"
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
