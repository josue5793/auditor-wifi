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
    /** Hay wifi pero Android no entregó el SSID (#7, #27). */
    val ssidHiddenByPermission: Boolean = false,
    /** El permiso de ubicación/dispositivos cercanos ya está concedido (#27). */
    val ssidPermissionGranted: Boolean = false,
    /** Prefijo de la subred (p. ej. 24 en /24), para el descubrimiento (#6). */
    val prefixLength: Int = 24,
)

data class ProbeResult(
    val gatewayLatencyMs: Long? = null,
    val internetLatencyMs: Long? = null,
    val packetLossPercent: Int? = null,
    val downloadMbps: Double? = null,
    /** Velocidad estimada de subida a internet en Mbps. */
    val uploadMbps: Double? = null,
    val dnsLatencyMs: Long? = null,
    /** Variación de latencia a internet en ms (#8). */
    val jitterMs: Long? = null,
    val internetLatencyMinMs: Long? = null,
)

/**
 * Muestra puntual de tráfico de red (tasas instantáneas y acumulados totales).
 */
data class TrafficSample(
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val rxTotalBytes: Long = 0L,
    val txTotalBytes: Long = 0L,
    val timestampMs: Long = 0L,
) {
    val rxMbps: Double get() = rxBytesPerSec * 8.0 / 1_000_000.0
    val txMbps: Double get() = txBytesPerSec * 8.0 / 1_000_000.0
}

data class LanDevice(
    val ip: String,
    val hostname: String = "",
    val mac: String = "",
    val vendor: String = "",
    /** Tiempo de respuesta al barrido (ICMP o TCP), sin hostname ni puertos (#21). */
    val latencyMs: Long? = null,
    val isGateway: Boolean = false,
    val isSelf: Boolean = false,
    val deviceType: String = "Desconocido",
    val services: List<String> = emptyList(),
    /** Alias personalizado asignado por el usuario para identificar el dispositivo. */
    val customAlias: String = "",
    /** Fuente o protocolo mediante el cual se descubrió el dispositivo (p. ej. ARP, mDNS, ping). */
    val discoverySource: String = "",
    /** Nombre de fábrica anunciado por el dispositivo (p. ej. vía mDNS, SSDP o NetBIOS). */
    val factoryName: String = "",
    /** Puertos TCP que respondieron al sondeo (#45). */
    val openPorts: List<Int> = emptyList(),
    /** Clasificación por tipo con confianza y señales (#45). */
    val classification: DeviceClassification = DeviceClassification(),
    /** Tipo corregido a mano (nombre de DeviceKind); prevalece sobre el automático. */
    val manualType: String = "",
) {
    val classificationLabel: String get() = classification.label
    val identified: Boolean get() = customAlias.isNotBlank() || factoryName.isNotBlank() || deviceType != "Desconocido" || hostname.isNotBlank() || vendor.isNotBlank()
    val displayName: String get() = customAlias.ifBlank { factoryName.ifBlank { hostname.ifBlank { if (vendor.isNotBlank()) "$vendor · $deviceType" else deviceType } } }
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
    // Métricas para la comparación antes/después (#15). Son anulables:
    // las auditorías guardadas por versiones anteriores no las tienen y
    // la comparación las muestra como «sin dato» en vez de inventarlas.
    val rssiDbm: Int? = null,
    val channel: Int? = null,
    val band: String? = null,
    val security: String? = null,
    val linkSpeedMbps: Int? = null,
    /** Redes vecinas detectadas, sin contar la propia. */
    val neighborNetworks: Int? = null,
    /** Redes vecinas en el mismo canal o en canales solapados. */
    val interferingNetworks: Int? = null,
    val gatewayLatencyMs: Long? = null,
    val internetLatencyMs: Long? = null,
    val packetLossPercent: Int? = null,
    val jitterMs: Long? = null,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    /** Hallazgos de seguridad con severidad AVISO o PROBLEMA. */
    val securityIssues: Int? = null,
    /** Nota libre del cambio realizado antes de esta auditoría (#15). */
    val changeNote: String = "",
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
