package mx.cev.auditorwifi.core

/**
 * Traceroute (#37/#43): modelo, parser de la salida de `ping -t` y resumen
 * en español. Lógica pura, sin dependencias Android, para probarla con
 * fixtures de salida real (ver docs/TRACEROUTE-SPIKE.md).
 */

enum class HopState(val label: String) {
    RESPONDE("Responde"),
    SIN_RESPUESTA("Sin respuesta"),
    DESTINO("Destino alcanzado"),
    INALCANZABLE("Inalcanzable"),
}

/** Un salto de la ruta con las latencias de sus sondas (ms, null = sin respuesta). */
data class TracerouteHop(
    val number: Int,
    val ip: String? = null,
    val hostname: String? = null,
    val latenciesMs: List<Long?> = emptyList(),
    val state: HopState = HopState.SIN_RESPUESTA,
) {
    val answered: Boolean get() = ip != null
    val bestLatencyMs: Long? get() = latenciesMs.filterNotNull().minOrNull()
    val lossPercent: Int
        get() = if (latenciesMs.isEmpty()) 0
        else latenciesMs.count { it == null } * 100 / latenciesMs.size
    val displayName: String get() = hostname?.takeIf { it.isNotBlank() } ?: ip ?: "*"
}

/** Resultado de una sonda individual ya parseado. */
sealed interface ProbeOutcome {
    /** Respondió un router intermedio (TTL excedido) o el destino. */
    data class Reply(val ip: String, val latencyMs: Long?, val reachedDestination: Boolean) : ProbeOutcome
    /** Alguien avisó que el destino es inalcanzable. */
    data class Unreachable(val fromIp: String?) : ProbeOutcome
    /** Nadie respondió dentro del timeout. */
    data object NoReply : ProbeOutcome
    /** El destino no se pudo resolver o el ping falló al arrancar. */
    data class Error(val message: String) : ProbeOutcome
}

object TracerouteParser {
    private val ipv4 = Regex("""\b(\d{1,3}(?:\.\d{1,3}){3})\b""")
    private val timeMs = Regex("""time[=<]([\d.]+)\s*ms""")
    private val bytesFrom = Regex("""bytes from (?:[^\s(]+\s*\()?(\d{1,3}(?:\.\d{1,3}){3})""")
    private val fromLine = Regex("""^[Ff]rom (?:[^\s(]+\s*\()?(\d{1,3}(?:\.\d{1,3}){3})""", RegexOption.MULTILINE)
    private val unreachableWords = listOf(
        "unreachable", "inalcanzable", "inacessível", "unreachable host",
    )
    private val unknownHostWords = listOf(
        "unknown host", "name or service not known", "cannot resolve",
        "no address associated", "temporary failure in name resolution",
        "nodename nor servname", "host desconocido", "no se conoce el host",
    )

    /**
     * Parsea la salida completa de una sonda `ping -n -c 1 -W 1 -t <ttl> <destino>`.
     * Tolerante a idioma: se apoya en IPs y patrones numéricos, no en texto fijo,
     * salvo palabras clave de error conocidas.
     *
     * @param destinationIp IP ya resuelta del destino, para saber si se llegó.
     * @param elapsedMs tiempo medido del proceso; se usa como latencia cuando la
     *   línea de error (TTL excedido) no trae `time=`.
     */
    fun parse(output: String, destinationIp: String?, elapsedMs: Long? = null): ProbeOutcome {
        val lower = output.lowercase()
        if (unknownHostWords.any { it in lower }) {
            return ProbeOutcome.Error("No se pudo resolver el destino. Revisa el nombre o la IP.")
        }
        // Respuesta normal del destino (o de un equipo que contesta el eco).
        bytesFrom.find(output)?.let { match ->
            val ip = match.groupValues[1]
            val latency = timeMs.find(output)?.groupValues?.get(1)?.toDoubleOrNull()?.toLong()
                ?: elapsedMs
            return ProbeOutcome.Reply(
                ip = ip,
                latencyMs = latency,
                reachedDestination = destinationIp == null || ip == destinationIp,
            )
        }
        // Error ICMP de un router intermedio: "From <ip> icmp_seq=1 Time to live exceeded".
        fromLine.find(output)?.let { match ->
            val ip = match.groupValues[1]
            if (unreachableWords.any { it in lower }) return ProbeOutcome.Unreachable(ip)
            val latency = timeMs.find(output)?.groupValues?.get(1)?.toDoubleOrNull()?.toLong()
                ?: elapsedMs
            return ProbeOutcome.Reply(ip = ip, latencyMs = latency, reachedDestination = false)
        }
        if (unreachableWords.any { it in lower }) {
            return ProbeOutcome.Unreachable(ipv4.find(output)?.groupValues?.get(1))
        }
        // Sin líneas de respuesta: timeout. Es normal en saltos que filtran ICMP.
        return ProbeOutcome.NoReply
    }

    /** ¿El destino escrito por el usuario es utilizable? Devuelve error o null. */
    fun validateDestination(raw: String): String? {
        val dest = raw.trim()
        if (dest.isEmpty()) return "Escribe un destino: una IP o un nombre, por ejemplo 8.8.8.8."
        if (dest.any { it.isWhitespace() }) return "El destino no puede llevar espacios."
        if (dest.contains(':')) {
            return "Traceroute IPv6 aún no está soportado; usa una dirección IPv4 o un nombre."
        }
        val ipLike = dest.all { it.isDigit() || it == '.' }
        if (ipLike) {
            val parts = dest.split('.')
            val valid = parts.size == 4 && parts.all { part ->
                part.isNotEmpty() && part.length <= 3 && (part.toIntOrNull() in 0..255)
            }
            if (!valid) return "Esa IP no es válida; revisa los cuatro números (0 a 255)."
        } else {
            val hostOk = dest.all { it.isLetterOrDigit() || it == '-' || it == '.' || it == '_' } &&
                !dest.startsWith('.') && !dest.endsWith('.') && dest.contains('.')
            if (!hostOk) return "Ese nombre no parece válido; usa algo como ejemplo.com o una IP."
        }
        return null
    }
}

object TracerouteSummary {
    /** Umbral a partir del cual un salto se considera lento para el resumen. */
    const val SLOW_MS = 100L

    /**
     * Lectura honesta de la ruta en español. No inventa datos en saltos sin
     * respuesta y distingue si la degradación empieza dentro o fuera de la red.
     */
    fun summarize(hops: List<TracerouteHop>, destination: String, reached: Boolean): String {
        if (hops.isEmpty()) return "Todavía no hay saltos medidos."
        val answered = hops.filter { it.answered }
        val silent = hops.size - answered.size
        val parts = mutableListOf<String>()
        parts += if (reached) {
            "Destino alcanzado en ${hops.size} salto(s)."
        } else {
            "No se alcanzó $destination en ${hops.size} salto(s)."
        }
        if (silent > 0) {
            parts += "$silent salto(s) no respondieron: es normal si filtran ICMP y no significa caída."
        }
        val firstSlow = answered.firstOrNull { (it.bestLatencyMs ?: 0) >= SLOW_MS }
        val firstLoss = answered.firstOrNull { it.lossPercent > 0 && it.state != HopState.DESTINO }
        when {
            firstSlow == null && firstLoss == null && reached ->
                parts += "La ruta se ve sana: sin saltos lentos ni pérdida detectada."
            firstSlow != null && firstSlow.number <= 2 ->
                parts += "La lentitud empieza dentro de tu red, en el salto ${firstSlow.number} " +
                    "(${firstSlow.displayName}, ${firstSlow.bestLatencyMs} ms). Revisa ese equipo o el enlace local."
            firstSlow != null ->
                parts += "La lentitud empieza fuera de tu red, en el salto ${firstSlow.number} " +
                    "(${firstSlow.displayName}, ${firstSlow.bestLatencyMs} ms): apunta al proveedor o a la ruta de internet."
            firstLoss != null ->
                parts += "Hay pérdida desde el salto ${firstLoss.number} (${firstLoss.displayName}, " +
                    "${firstLoss.lossPercent} % de sondas sin respuesta)."
        }
        if (!reached && answered.isNotEmpty()) {
            val last = answered.last()
            parts += "El último equipo que respondió fue el salto ${last.number} (${last.displayName})."
        }
        return parts.joinToString(" ")
    }
}
