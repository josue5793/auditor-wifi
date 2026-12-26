package mx.cev.auditorwifi.core

import kotlin.math.abs

/** Sentido del cambio de una métrica entre la auditoría «antes» y la «después» (#15). */
enum class ChangeDirection { IMPROVED, WORSENED, SAME, UNKNOWN }

/** Una fila de la tabla comparativa antes/después, ya formateada para UI y PDF. */
data class ComparisonRow(
    val label: String,
    val beforeText: String,
    val afterText: String,
    val deltaText: String,
    val direction: ChangeDirection,
)

/** Resultado completo de comparar dos auditorías guardadas (#15). */
data class AuditComparison(
    val before: AuditSnapshot,
    val after: AuditSnapshot,
    /** Nota libre del cambio realizado entre ambas («AP movido al pasillo»). */
    val note: String,
    val sameSsid: Boolean,
    val rows: List<ComparisonRow>,
    val improvedCount: Int,
    val worsenedCount: Int,
    val sameCount: Int,
) {
    /** Resumen en una línea para la vista y el PDF. */
    val verdict: String
        get() = "Mejoró en $improvedCount aspecto(s), empeoró en $worsenedCount " +
            "y quedó igual en $sameCount. Puntuación: ${before.score} → ${after.score}/100."
}

/**
 * Lógica pura de la comparación antes/después (#15): deltas numéricos,
 * sentido de cada cambio y manejo de datos faltantes («sin dato») para
 * auditorías guardadas por versiones anteriores sin métricas.
 */
object AuditComparisonLogic {

    /** La auditoría más antigua es el «antes», sin importar el orden de selección. */
    fun chronological(a: AuditSnapshot, b: AuditSnapshot): Pair<AuditSnapshot, AuditSnapshot> =
        if (a.timestamp <= b.timestamp) a to b else b to a

    fun compare(before: AuditSnapshot, after: AuditSnapshot, note: String = after.changeNote): AuditComparison {
        val rows = listOf(
            higherBetter("Puntuación", before.score.toDouble(), after.score.toDouble(), "/100", decimals = 0),
            higherBetter("Señal", before.rssiDbm?.toDouble(), after.rssiDbm?.toDouble(), " dBm", deltaUnit = " dB"),
            channelRow(before, after),
            lowerBetter("Redes vecinas", before.neighborNetworks?.toDouble(), after.neighborNetworks?.toDouble()),
            lowerBetter("Redes que interfieren", before.interferingNetworks?.toDouble(), after.interferingNetworks?.toDouble()),
            lowerBetter("Latencia puerta de enlace", before.gatewayLatencyMs?.toDouble(), after.gatewayLatencyMs?.toDouble(), " ms"),
            lowerBetter("Latencia a internet", before.internetLatencyMs?.toDouble(), after.internetLatencyMs?.toDouble(), " ms"),
            lowerBetter("Pérdida de paquetes", before.packetLossPercent?.toDouble(), after.packetLossPercent?.toDouble(), " %"),
            lowerBetter("Jitter", before.jitterMs?.toDouble(), after.jitterMs?.toDouble(), " ms"),
            higherBetter("Velocidad de bajada", before.downloadMbps, after.downloadMbps, " Mbps", decimals = 1),
            higherBetter("Velocidad de subida", before.uploadMbps, after.uploadMbps, " Mbps", decimals = 1),
            neutral("Dispositivos en la red", before.devicesCount.toDouble(), after.devicesCount.toDouble()),
            lowerBetter("Hallazgos de seguridad", before.securityIssues?.toDouble(), after.securityIssues?.toDouble()),
            lowerBetter("Avisos y problemas", problemCount(before).toDouble(), problemCount(after).toDouble()),
        )
        return AuditComparison(
            before = before,
            after = after,
            note = note.trim(),
            sameSsid = before.ssid.equals(after.ssid, ignoreCase = true),
            rows = rows,
            improvedCount = rows.count { it.direction == ChangeDirection.IMPROVED },
            worsenedCount = rows.count { it.direction == ChangeDirection.WORSENED },
            sameCount = rows.count { it.direction == ChangeDirection.SAME },
        )
    }

    private fun problemCount(snapshot: AuditSnapshot): Int =
        snapshot.findings.count { it.severity == Severity.WARN || it.severity == Severity.BAD }

    private fun channelRow(before: AuditSnapshot, after: AuditSnapshot): ComparisonRow {
        fun text(s: AuditSnapshot): String {
            val channel = s.channel ?: return "sin dato"
            val band = s.band?.let { " · $it" } ?: ""
            val security = s.security?.let { " · $it" } ?: ""
            return "Canal $channel$band$security"
        }
        val beforeText = text(before)
        val afterText = text(after)
        val direction = when {
            before.channel == null || after.channel == null -> ChangeDirection.UNKNOWN
            beforeText == afterText -> ChangeDirection.SAME
            else -> ChangeDirection.UNKNOWN // cambiar de canal no es mejor ni peor por sí solo
        }
        val delta = when {
            before.channel == null || after.channel == null -> "sin dato"
            before.channel == after.channel -> "mismo canal"
            else -> "canal ${before.channel} → ${after.channel}"
        }
        return ComparisonRow("Canal / banda", beforeText, afterText, delta, direction)
    }

    private fun higherBetter(
        label: String,
        before: Double?,
        after: Double?,
        unit: String = "",
        decimals: Int = 0,
        deltaUnit: String = unit,
    ): ComparisonRow = numericRow(label, before, after, unit, decimals, deltaUnit) { delta ->
        when {
            delta > 0 -> ChangeDirection.IMPROVED
            delta < 0 -> ChangeDirection.WORSENED
            else -> ChangeDirection.SAME
        }
    }

    private fun lowerBetter(
        label: String,
        before: Double?,
        after: Double?,
        unit: String = "",
        decimals: Int = 0,
    ): ComparisonRow = numericRow(label, before, after, unit, decimals, unit) { delta ->
        when {
            delta < 0 -> ChangeDirection.IMPROVED
            delta > 0 -> ChangeDirection.WORSENED
            else -> ChangeDirection.SAME
        }
    }

    /** Métrica informativa: el cambio se muestra, pero no cuenta como mejora ni empeora. */
    private fun neutral(label: String, before: Double?, after: Double?): ComparisonRow =
        numericRow(label, before, after, "", 0, "") { delta ->
            if (delta == 0.0) ChangeDirection.SAME else ChangeDirection.UNKNOWN
        }

    private fun numericRow(
        label: String,
        before: Double?,
        after: Double?,
        unit: String,
        decimals: Int,
        deltaUnit: String,
        directionOf: (Double) -> ChangeDirection,
    ): ComparisonRow {
        if (before == null || after == null) {
            return ComparisonRow(
                label = label,
                beforeText = before?.let { format(it, decimals) + unit } ?: "sin dato",
                afterText = after?.let { format(it, decimals) + unit } ?: "sin dato",
                deltaText = "sin dato",
                direction = ChangeDirection.UNKNOWN,
            )
        }
        val delta = after - before
        val deltaText = when {
            delta == 0.0 -> "sin cambio"
            delta > 0 -> "+${format(delta, decimals)}$deltaUnit"
            else -> "−${format(abs(delta), decimals)}$deltaUnit"
        }
        return ComparisonRow(
            label = label,
            beforeText = format(before, decimals) + unit,
            afterText = format(after, decimals) + unit,
            deltaText = deltaText,
            direction = directionOf(delta),
        )
    }

    private fun format(value: Double, decimals: Int): String =
        if (decimals == 0) value.toLong().toString() else "%.${decimals}f".format(value)
}

/**
 * Redes vecinas que interfieren con la conexión actual (#15): en 2.4 GHz
 * los canales se solapan si distan 4 o menos; en 5/6 GHz solo interfiere
 * el mismo canal. La red propia no cuenta.
 */
fun countInterferingNetworks(networks: List<WifiNetwork>, info: ConnectionInfo): Int {
    val current = networks.firstOrNull { it.bssid.equals(info.bssid, true) } ?: return 0
    return networks.count { net ->
        !net.bssid.equals(info.bssid, true) &&
            net.band == current.band &&
            if (current.band == "2.4 GHz") abs(net.channel - current.channel) <= 4
            else net.channel == current.channel
    }
}
