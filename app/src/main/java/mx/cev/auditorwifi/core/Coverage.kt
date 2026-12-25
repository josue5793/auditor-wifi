package mx.cev.auditorwifi.core

import kotlin.math.roundToInt

/** Semáforo de cobertura de una zona del recorrido (#16). */
enum class CoverageLevel(val label: String) {
    BUENA("Buena"),
    REGULAR("Regular"),
    DEBIL("Débil"),
    SIN_COBERTURA("Sin cobertura"),
}

/**
 * Una medición tomada durante el recorrido. Se mide la conexión activa
 * (sin escaneo completo) para respetar los límites de escaneo de Android.
 * [rssi] es null cuando no había conexión wifi en ese instante.
 */
data class CoverageSample(
    val timestamp: Long,
    val connected: Boolean,
    val rssi: Int? = null,
    val ssid: String = "",
    val bssid: String = "-",
    val band: String = "",
    val channel: Int = 0,
    val linkSpeedMbps: Int = 0,
    val gatewayLatencyMs: Long? = null,
)

/** Cambio de AP (BSSID) detectado durante el recorrido. */
data class RoamingEvent(
    val timestamp: Long,
    val zoneName: String,
    val fromBssid: String,
    val toBssid: String,
    val ssid: String = "",
)

/** Zona marcada por el técnico con sus mediciones. */
data class CoverageZone(
    val name: String,
    val samples: List<CoverageSample> = emptyList(),
) {
    val connectedSamples: List<CoverageSample> get() = samples.filter { it.connected && it.rssi != null }
    val disconnectedCount: Int get() = samples.size - connectedSamples.size
    val averageRssi: Int? get() = connectedSamples.mapNotNull { it.rssi }
        .takeIf { it.isNotEmpty() }?.average()?.roundToInt()
    val minRssi: Int? get() = connectedSamples.mapNotNull { it.rssi }.minOrNull()
    val maxRssi: Int? get() = connectedSamples.mapNotNull { it.rssi }.maxOrNull()
    val averageLatencyMs: Long? get() = samples.mapNotNull { it.gatewayLatencyMs }
        .takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.toLong()
    val level: CoverageLevel get() = CoverageLogic.classify(this)
    val isProblem: Boolean get() = level == CoverageLevel.DEBIL || level == CoverageLevel.SIN_COBERTURA
}

/** Recorrido completo guardado en el historial local. */
data class CoverageWalk(
    val id: Long,
    val timestamp: Long,
    val ssid: String,
    val zones: List<CoverageZone> = emptyList(),
    val roamingEvents: List<RoamingEvent> = emptyList(),
) {
    val problemZones: List<CoverageZone> get() = zones.filter { it.isProblem }
    val sampleCount: Int get() = zones.sumOf { it.samples.size }

    /** Puntuación simple 0-100 según el semáforo de cada zona, para historial/PDF. */
    val score: Int
        get() {
            if (zones.isEmpty()) return 0
            val points = zones.sumOf { zone ->
                val zonePoints: Int = when (zone.level) {
                    CoverageLevel.BUENA -> 100
                    CoverageLevel.REGULAR -> 70
                    CoverageLevel.DEBIL -> 35
                    CoverageLevel.SIN_COBERTURA -> 0
                }
                zonePoints
            }
            return (points.toDouble() / zones.size).roundToInt()
        }
}

object CoverageLogic {
    // Umbrales alineados con Diagnosis: -67 dBm buena, -75 regular.
    const val GOOD_RSSI = -67
    const val REGULAR_RSSI = -75
    const val WEAK_RSSI = -84

    fun classifyRssi(averageRssi: Int?): CoverageLevel = when {
        averageRssi == null -> CoverageLevel.SIN_COBERTURA
        averageRssi >= GOOD_RSSI -> CoverageLevel.BUENA
        averageRssi >= REGULAR_RSSI -> CoverageLevel.REGULAR
        averageRssi >= WEAK_RSSI -> CoverageLevel.DEBIL
        else -> CoverageLevel.SIN_COBERTURA
    }

    fun classify(zone: CoverageZone): CoverageLevel {
        if (zone.samples.isEmpty() || zone.connectedSamples.isEmpty()) {
            return CoverageLevel.SIN_COBERTURA
        }
        // Si la mayoría de las mediciones fueron sin conexión, la zona no
        // tiene cobertura útil aunque alguna muestra haya conectado.
        if (zone.disconnectedCount > zone.connectedSamples.size) {
            return CoverageLevel.SIN_COBERTURA
        }
        return classifyRssi(zone.averageRssi)
    }

    /**
     * Devuelve un evento si entre dos mediciones conectadas cambió el BSSID.
     * Las mediciones sin conexión o sin BSSID válido no generan roaming.
     */
    fun roamingBetween(
        previous: CoverageSample?,
        current: CoverageSample,
        zoneName: String,
    ): RoamingEvent? {
        if (previous == null || !previous.connected || !current.connected) return null
        val from = previous.bssid.trim()
        val to = current.bssid.trim()
        if (from.isBlank() || to.isBlank() || from == "-" || to == "-") return null
        if (from.equals(to, ignoreCase = true)) return null
        return RoamingEvent(
            timestamp = current.timestamp,
            zoneName = zoneName.ifBlank { "Zona sin nombre" },
            fromBssid = from,
            toBssid = to,
            ssid = current.ssid,
        )
    }

    fun problemZones(zones: List<CoverageZone>): List<CoverageZone> =
        zones.filter { it.isProblem }

    /** Hallazgos en texto para reutilizar el PDF de auditoría. */
    fun findings(walk: CoverageWalk): List<Finding> {
        if (walk.zones.isEmpty()) {
            return listOf(
                Finding(
                    Severity.WARN,
                    "Recorrido sin zonas",
                    "El recorrido no registró zonas con mediciones.",
                    "Repite el recorrido marcando al menos tres zonas.",
                )
            )
        }
        val out = mutableListOf<Finding>()
        walk.zones.forEach { zone ->
            val stats = zone.averageRssi?.let {
                "promedio $it dBm, mínimo ${zone.minRssi} dBm, máximo ${zone.maxRssi} dBm"
            } ?: "sin mediciones conectadas"
            out += when (zone.level) {
                CoverageLevel.BUENA -> Finding(
                    Severity.OK,
                    "Cobertura buena en ${zone.name}",
                    "Señal $stats en ${zone.samples.size} mediciones.",
                )
                CoverageLevel.REGULAR -> Finding(
                    Severity.WARN,
                    "Cobertura regular en ${zone.name}",
                    "Señal $stats en ${zone.samples.size} mediciones.",
                    "Vigila esta zona: puede fallar con puertas cerradas o más clientes.",
                )
                CoverageLevel.DEBIL -> Finding(
                    Severity.BAD,
                    "Cobertura débil en ${zone.name}",
                    "Señal $stats en ${zone.samples.size} mediciones.",
                    "Acerca un AP a esta zona o agrega un punto de acceso.",
                )
                CoverageLevel.SIN_COBERTURA -> Finding(
                    Severity.BAD,
                    "Sin cobertura en ${zone.name}",
                    "Señal $stats; ${zone.disconnectedCount} de ${zone.samples.size} mediciones sin conexión.",
                    "Esta zona necesita un AP adicional o reubicar el existente.",
                )
            }
        }
        walk.roamingEvents.forEach { event ->
            out += Finding(
                Severity.INFO,
                "Cambio de AP en ${event.zoneName}",
                "La conexión pasó de ${event.fromBssid} a ${event.toBssid}.",
                "Verifica que el roaming entre AP sea intencional y sin cortes.",
            )
        }
        return out
    }
}
