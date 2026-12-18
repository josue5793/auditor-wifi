package mx.cev.auditorwifi.core

enum class Severity { OK, WARN, BAD, INFO }

data class WifiNetwork(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val frequency: Int,
    val channel: Int,
    val band: String,
    val security: String,
    val capabilities: String,
    val channelWidthMhz: Int,
) {
    val qualityPercent: Int get() = ((rssi + 100) * 2).coerceIn(0, 100)
}

data class ConnectionInfo(
    val ssid: String = "Sin conexión",
    val bssid: String = "-",
    val rssi: Int = -100,
    val linkSpeedMbps: Int = 0,
    val frequency: Int = 0,
    val ip: String = "-",
    val gateway: String = "-",
    val dns: String = "-",
    val netmask: String = "-",
    val dhcpServer: String = "-",
    val leaseSeconds: Int = 0,
    /** Hay wifi pero Android no deja leer el SSID sin permiso (#7). */
    val ssidHiddenByPermission: Boolean = false,
    /** Prefijo de la subred (p. ej. 24 en /24), para el descubrimiento (#6). */
    val prefixLength: Int = 24,
)

data class ProbeResult(
    val gatewayLatencyMs: Long? = null,
    val internetLatencyMs: Long? = null,
    val packetLossPercent: Int? = null,
    val downloadMbps: Double? = null,
    val dnsLatencyMs: Long? = null,
    /** Variación de latencia a internet en ms (#8). */
    val jitterMs: Long? = null,
    val internetLatencyMinMs: Long? = null,
)

data class LanDevice(
    val ip: String,
    val hostname: String = "",
    val mac: String = "",
    val vendor: String = "",
    val latencyMs: Long? = null,
    val isGateway: Boolean = false,
    val isSelf: Boolean = false,
    val deviceType: String = "Desconocido",
    val services: List<String> = emptyList(),
) {
    val identified: Boolean get() = deviceType != "Desconocido" || hostname.isNotBlank() || vendor.isNotBlank()
    val displayName: String get() = hostname.ifBlank { if (vendor.isNotBlank()) "$vendor · $deviceType" else deviceType }
}

data class Finding(
    val severity: Severity,
    val title: String,
    val detail: String,
    val recommendation: String = "",
)

data class AuditSnapshot(
    val id: Long,
    val timestamp: Long,
    val ssid: String,
    val score: Int,
    val summary: String,
    val findings: List<Finding>,
    val networksCount: Int,
    val devicesCount: Int,
)

fun frequencyToChannel(freq: Int): Int = when {
    freq in 2412..2484 -> if (freq == 2484) 14 else (freq - 2412) / 5 + 1
    freq in 5000..5900 -> (freq - 5000) / 5
    freq in 5955..7115 -> (freq - 5955) / 5 + 1
    else -> 0
}

fun bandOf(freq: Int): String = when {
    freq < 3000 -> "2.4 GHz"
    freq < 5925 -> "5 GHz"
    else -> "6 GHz"
}

fun intToIp(value: Int): String =
    listOf(value and 0xff, value shr 8 and 0xff, value shr 16 and 0xff, value shr 24 and 0xff)
        .joinToString(".")
