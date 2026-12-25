package mx.cev.auditorwifi.core

enum class HopStatus(val label: String) {
    RESPONDE("Responde"),
    SIN_RESPUESTA("Sin respuesta"),
    DESTINO("Destino alcanzado"),
    ERROR("Error"),
}

data class TracerouteHop(
    val number: Int,
    val ip: String? = null,
    val hostname: String? = null,
    val latenciesMs: List<Long?> = emptyList(),
    val status: HopStatus = HopStatus.SIN_RESPUESTA,
) {
    val averageLatencyMs: Long?
        get() = latenciesMs.filterNotNull().takeIf { it.isNotEmpty() }?.average()?.toLong()
    val latencyLabel: String
        get() = latenciesMs.joinToString(" · ") { it?.let { ms -> "$ms ms" } ?: "*" }
}

/** Resultado de parsear una sonda `ping -t <ttl>` (#43). */
data class ProbeParse(
    val ip: String? = null,
    val latencyMs: Long? = null,
    val reachedDestination: Boolean = false,
    val ttlExceeded: Boolean = false,
    val unknownHost: Boolean = false,
    val noResponse: Boolean = false,
)

/**
 * Parser tolerante de la salida de `ping` del sistema (#42/#43).
 * Parsea por IP y patrones numéricos, no por texto fijo, para tolerar
 * salidas localizadas. Las fixtures reales del teléfono de Josué quedan
 * pendientes del spike #42; los tests usan salidas sintéticas etiquetadas.
 */
object TracerouteParser {
    private val fromIp = Regex("""from\s+(\d{1,3}(?:\.\d{1,3}){3})""", RegexOption.IGNORE_CASE)
    private val timeMs = Regex("""time[=<]\s*([\d.]+)\s*ms""", RegexOption.IGNORE_CASE)
    private val anyIp = Regex("""\b(\d{1,3}(?:\.\d{1,3}){3})\b""")

    fun parse(output: String, destination: String): ProbeParse {
        val text = output.lowercase()
        val unknownHost = listOf(
            "unknown host", "name or service not known", "cannot resolve",
            "no se puede resolver", "host desconocido", "bad address",
        ).any { it in text }
        if (unknownHost) return ProbeParse(unknownHost = true)

        val ttlExceeded = listOf(
            "time to live exceeded", "ttl exceeded", "tiempo de vida excedido",
            "ttl expirado", "hop limit exceeded",
        ).any { it in text }
        val ip = fromIp.find(output)?.groupValues?.get(1)
        val latency = timeMs.find(output)?.groupValues?.get(1)?.toDoubleOrNull()?.toLong()
        val destinationIp = anyIp.find(destination)?.value
        val reached = !ttlExceeded && ip != null && latency != null &&
            (destinationIp == null || ip == destinationIp || "bytes from" in text)
        val noResponse = ip == null && !ttlExceeded
        return ProbeParse(
            ip = ip,
            latencyMs = latency,
            reachedDestination = reached,
            ttlExceeded = ttlExceeded,
            noResponse = noResponse,
        )
    }

    /** Destino válido: IPv4 o nombre de host, sin espacios ni caracteres de shell. */
    fun isValidDestination(input: String): Boolean {
        val value = input.trim()
        if (value.isEmpty() || value.length > 253) return false
        if (value.any { it.isWhitespace() || it in ";|&$`\\\"'<>(){}[]!#*?~" }) return false
        if (value.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))) {
            return value.split('.').all { (it.toIntOrNull() ?: 256) in 0..255 }
        }
        return value.matches(Regex("""[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?(\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)*"""))
    }

    fun mergeProbes(number: Int, probes: List<ProbeParse>): TracerouteHop {
        val ip = probes.firstNotNullOfOrNull { it.ip }
        val status = when {
            probes.any { it.reachedDestination } -> HopStatus.DESTINO
            probes.any { it.unknownHost } -> HopStatus.ERROR
            ip != null -> HopStatus.RESPONDE
            else -> HopStatus.SIN_RESPUESTA
        }
        return TracerouteHop(
            number = number,
            ip = ip,
            latenciesMs = probes.map { it.latencyMs },
            status = status,
        )
    }

    /** Resumen honesto en español; no inventa datos en saltos sin respuesta. */
    fun summarize(hops: List<TracerouteHop>, destination: String): String {
        if (hops.isEmpty()) return "Sin saltos medidos todavía."
        if (hops.any { it.status == HopStatus.ERROR }) {
            return "No se pudo resolver «$destination». Revisa el nombre o la IP e inténtalo de nuevo."
        }
        val reached = hops.lastOrNull()?.status == HopStatus.DESTINO
        val silent = hops.count { it.status == HopStatus.SIN_RESPUESTA }
        val slowHop = hops.firstOrNull { (it.averageLatencyMs ?: 0) >= 100 }
        val parts = mutableListOf<String>()
        parts += if (reached) {
            "Destino alcanzado en ${hops.size} salto(s)."
        } else {
            "No se alcanzó el destino en ${hops.size} salto(s); puede filtrar ICMP o estar tras CGNAT."
        }
        if (slowHop != null) {
            parts += if (slowHop.number <= 2) {
                "La latencia alta empieza dentro de tu red, en el salto ${slowHop.number} " +
                    "(${slowHop.averageLatencyMs} ms): revisa señal, canal o el router."
            } else {
                "La lentitud empieza fuera de tu red, en el salto ${slowHop.number} " +
                    "(${slowHop.averageLatencyMs} ms)."
            }
        } else if (reached) {
            parts += "Sin latencia alta (≥100 ms) en ningún salto que respondió."
        }
        if (silent > 0) {
            parts += "$silent salto(s) sin respuesta: es común cuando un router filtra ICMP; " +
                "no significa necesariamente una falla."
        }
        return parts.joinToString(" ")
    }
}
