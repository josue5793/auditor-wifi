package mx.cev.auditorwifi.core

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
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

    @SuppressLint("MissingPermission", "HardwareIds")
    fun connectionInfo(): ConnectionInfo {
        val info = wifi.connectionInfo
        val dhcp = wifi.dhcpInfo
        return ConnectionInfo(
            ssid = info.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" } ?: "Sin conexión",
            bssid = info.bssid ?: "-",
            rssi = info.rssi,
            linkSpeedMbps = info.linkSpeed,
            frequency = info.frequency,
            ip = if (dhcp.ipAddress != 0) intToIp(dhcp.ipAddress) else intToIp(info.ipAddress),
            gateway = intToIp(dhcp.gateway),
            dns = listOf(dhcp.dns1, dhcp.dns2).filter { it != 0 }.joinToString(", ") { intToIp(it) }.ifBlank { "-" },
            netmask = intToIp(dhcp.netmask),
            dhcpServer = intToIp(dhcp.serverAddress),
            leaseSeconds = dhcp.leaseDuration,
        )
    }

    suspend fun probe(gateway: String): ProbeResult = withContext(Dispatchers.IO) {
        val gatewayLat = tcpLatency(gateway, listOf(80, 443, 53)) ?: icmpLatency(gateway)
        val internetSamples = (1..4).map { tcpLatency("1.1.1.1", listOf(443)) }
        val ok = internetSamples.filterNotNull()
        val loss = if (internetSamples.isEmpty()) null else ((internetSamples.size - ok.size) * 100 / internetSamples.size)
        val dnsMs = runCatching {
            measureTimeMillis { InetAddress.getByName("one.one.one.one") }
        }.getOrNull()
        ProbeResult(
            gatewayLatencyMs = gatewayLat,
            internetLatencyMs = ok.minOrNull(),
            packetLossPercent = loss,
            downloadMbps = downloadSpeedMbps(),
            dnsLatencyMs = dnsMs,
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

    private fun downloadSpeedMbps(): Double? = runCatching {
        val bytes = 5_000_000
        val conn = URL("https://speed.cloudflare.com/__down?bytes=$bytes").openConnection() as HttpURLConnection
        conn.connectTimeout = 5000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "AuditorWifi/0.1")
        val start = System.nanoTime()
        var read = 0L
        conn.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n <= 0) break
                read += n
            }
        }
        val seconds = (System.nanoTime() - start) / 1_000_000_000.0
        if (read > 0 && seconds > 0) (read * 8.0 / seconds / 1_000_000.0) else null
    }.getOrNull()

    suspend fun discoverDevices(info: ConnectionInfo): List<LanDevice> = withContext(Dispatchers.IO) {
        val base = info.ip.substringBeforeLast('.', "")
        if (base.isBlank() || info.ip == "0.0.0.0") return@withContext emptyList()
        val arp = readArpTable()
        coroutineScope {
            (1..254).map { host ->
                async {
                    val ip = "$base.$host"
                    val start = System.nanoTime()
                    val reachable = runCatching { InetAddress.getByName(ip).isReachable(450) }.getOrDefault(false) ||
                        tcpLatency(ip, listOf(80, 443, 22, 53, 8080)) != null
                    if (!reachable && ip != info.ip && ip != info.gateway) return@async null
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
                        deviceType = deviceTypeOf(hostname, vendor, services, ip == info.gateway, ip == info.ip),
                        services = services,
                    )
                }
            }.awaitAll().filterNotNull().sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
        }
    }

    suspend fun pingOnce(ip: String): Long? = withContext(Dispatchers.IO) {
        icmpLatency(ip) ?: tcpLatency(ip, listOf(80, 443, 53, 22, 8080))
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
