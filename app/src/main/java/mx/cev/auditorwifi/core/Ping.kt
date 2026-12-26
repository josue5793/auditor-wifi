package mx.cev.auditorwifi.core

/** Método con el que respondió un dispositivo (#18). */
enum class PingMethod(val label: String) {
    ICMP("ICMP / isReachable"),
    TCP("TCP"),
    NONE("Sin respuesta"),
}

data class PingResult(
    val latencyMs: Long?,
    val method: PingMethod,
    val tcpPort: Int? = null,
) {
    val answered: Boolean get() = latencyMs != null
    val methodLabel: String
        get() = if (method == PingMethod.TCP && tcpPort != null) "TCP puerto $tcpPort" else method.label
}

enum class PingState(val label: String) {
    CONNECTED("Conectado"),
    INTERMITTENT("Intermitente"),
    NO_RESPONSE("Sin respuesta"),
    WAITING("Esperando primera respuesta"),
}

/**
 * Estadísticas acumuladas del ping a un dispositivo (#18).
 * Lógica pura para poder probarla sin red.
 */
data class PingStats(
    val sent: Int = 0,
    val received: Int = 0,
    val lastLatencyMs: Long? = null,
    val lastMethod: PingMethod = PingMethod.NONE,
    val lastTcpPort: Int? = null,
    val lastAnsweredAtMs: Long? = null,
    val consecutiveFailures: Int = 0,
    val consecutiveSuccesses: Int = 0,
    val minLatencyMs: Long? = null,
    val maxLatencyMs: Long? = null,
    private val latencySumMs: Long = 0,
) {
    val failures: Int get() = sent - received
    val lossPercent: Int get() = if (sent == 0) 0 else (failures * 100 + sent / 2) / sent
    val averageLatencyMs: Long? get() = if (received == 0) null else latencySumMs / received

    val state: PingState
        get() = when {
            sent == 0 -> PingState.WAITING
            consecutiveFailures >= 3 -> PingState.NO_RESPONSE
            consecutiveFailures > 0 -> PingState.INTERMITTENT
            failures > 0 && consecutiveSuccesses < 3 -> PingState.INTERMITTENT
            else -> PingState.CONNECTED
        }

    fun record(result: PingResult, nowMs: Long): PingStats =
        if (result.answered) {
            val latency = result.latencyMs!!
            copy(
                sent = sent + 1,
                received = received + 1,
                lastLatencyMs = latency,
                lastMethod = result.method,
                lastTcpPort = result.tcpPort,
                lastAnsweredAtMs = nowMs,
                consecutiveFailures = 0,
                consecutiveSuccesses = consecutiveSuccesses + 1,
                minLatencyMs = minOf(minLatencyMs ?: latency, latency),
                maxLatencyMs = maxOf(maxLatencyMs ?: latency, latency),
                latencySumMs = latencySumMs + latency,
            )
        } else {
            copy(
                sent = sent + 1,
                lastLatencyMs = null,
                lastMethod = PingMethod.NONE,
                lastTcpPort = null,
                consecutiveFailures = consecutiveFailures + 1,
                consecutiveSuccesses = 0,
            )
        }

    /** Segundos desde la última respuesta; null si nunca respondió. */
    fun secondsSinceLastAnswer(nowMs: Long): Long? =
        lastAnsweredAtMs?.let { ((nowMs - it).coerceAtLeast(0)) / 1000 }

    fun lastAnswerLabel(nowMs: Long): String {
        val seconds = secondsSinceLastAnswer(nowMs) ?: return "Nunca ha respondido en esta sesión"
        return when {
            seconds <= 1 -> "Última respuesta: ahora"
            seconds < 60 -> "Última respuesta: hace $seconds s"
            else -> "Última respuesta: hace ${seconds / 60} min ${seconds % 60} s"
        }
    }
}
