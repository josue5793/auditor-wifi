package mx.cev.auditorwifi.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Motor de traceroute (#44): sondas con TTL creciente usando el `ping` del
 * sistema (ruta decidida en el spike #42, ver docs/TRACEROUTE-SPIKE.md).
 *
 * Sin root no hay ICMP crudo; `ping -n -c 1 -W 1 -t <ttl>` hace que cada
 * router intermedio se identifique al expirar el TTL. Cancelar la corrutina
 * mata el proceso en curso de inmediato.
 */
class TracerouteEngine(
    private val probeRunner: suspend (ttl: Int, destination: String) -> ProbeOutcome =
        { ttl, destination -> systemPingProbe(ttl, destination) },
    private val resolver: suspend (String) -> String? = { host -> resolveIpv4(host) },
    private val nameResolver: suspend (String) -> String? = { ip -> reverseName(ip) },
) {
    data class Result(
        val hops: List<TracerouteHop>,
        val reached: Boolean,
        val destinationIp: String?,
        val summary: String,
        val error: String? = null,
    )

    /**
     * Ejecuta el traceroute salto a salto. [onHop] recibe cada salto apenas
     * termina, para mostrarlo en vivo. Lanza CancellationException si se cancela.
     */
    suspend fun run(
        destinationRaw: String,
        maxHops: Int = MAX_HOPS,
        probesPerHop: Int = PROBES_PER_HOP,
        onHop: (TracerouteHop) -> Unit = {},
    ): Result {
        val destination = destinationRaw.trim()
        TracerouteParser.validateDestination(destination)?.let { error ->
            return Result(emptyList(), reached = false, destinationIp = null, summary = error, error = error)
        }
        val destinationIp = resolver(destination)
            ?: return Result(
                emptyList(), reached = false, destinationIp = null,
                summary = "No se pudo resolver $destination a una dirección IPv4. " +
                    "Revisa el nombre o tu conexión.",
                error = "Sin resolución IPv4 para $destination",
            )

        val hops = mutableListOf<TracerouteHop>()
        var reached = false
        for (ttl in 1..maxHops) {
            currentCoroutineContext().ensureActive()
            var hopIp: String? = null
            var state = HopState.SIN_RESPUESTA
            val latencies = mutableListOf<Long?>()
            for (probeIndex in 0 until probesPerHop) {
                currentCoroutineContext().ensureActive()
                when (val outcome = probeRunner(ttl, destinationIp)) {
                    is ProbeOutcome.Reply -> {
                        if (hopIp == null) hopIp = outcome.ip
                        latencies += outcome.latencyMs
                        state = if (outcome.reachedDestination) HopState.DESTINO else HopState.RESPONDE
                        if (outcome.reachedDestination) reached = true
                    }
                    is ProbeOutcome.Unreachable -> {
                        if (hopIp == null) hopIp = outcome.fromIp
                        latencies += null
                        state = HopState.INALCANZABLE
                    }
                    ProbeOutcome.NoReply -> latencies += null
                    is ProbeOutcome.Error -> {
                        return Result(
                            hops.toList(), reached = false, destinationIp = destinationIp,
                            summary = outcome.message, error = outcome.message,
                        )
                    }
                }
                if (reached) break
            }
            var hop = TracerouteHop(
                number = ttl,
                ip = hopIp,
                latenciesMs = latencies.toList(),
                state = if (hopIp == null) HopState.SIN_RESPUESTA else state,
            )
            // Nombre inverso opcional y acotado: no bloquea la lista si tarda.
            hopIp?.let { ip ->
                val name = withTimeoutOrNull(600) { nameResolver(ip) }
                if (!name.isNullOrBlank() && name != ip) hop = hop.copy(hostname = name)
            }
            hops += hop
            onHop(hop)
            if (reached || hop.state == HopState.INALCANZABLE) break
        }
        return Result(
            hops = hops.toList(),
            reached = reached,
            destinationIp = destinationIp,
            summary = TracerouteSummary.summarize(hops, destination, reached),
        )
    }

    companion object {
        const val MAX_HOPS = 30
        const val PROBES_PER_HOP = 2

        private suspend fun resolveIpv4(host: String): String? = withContext(Dispatchers.IO) {
            runCatching {
                InetAddress.getAllByName(host)
                    .firstOrNull { it is Inet4Address }
                    ?.hostAddress
            }.getOrNull()
        }

        private suspend fun reverseName(ip: String): String? = withContext(Dispatchers.IO) {
            runCatching { InetAddress.getByName(ip).canonicalHostName }.getOrNull()
        }

        /**
         * Una sonda con el ping del sistema. Se intenta primero la ruta
         * absoluta de Android y luego el PATH. El proceso se destruye si la
         * corrutina se cancela o si pasa el límite duro de tiempo.
         */
        suspend fun systemPingProbe(ttl: Int, destinationIp: String): ProbeOutcome =
            withContext(Dispatchers.IO) {
                val started = System.nanoTime()
                var process: Process? = null
                try {
                    process = startPing(ttl, destinationIp)
                        ?: return@withContext ProbeOutcome.Error(
                            "Este teléfono no permite ejecutar el ping del sistema, " +
                                "así que el traceroute no puede medir la ruta aquí.",
                        )
                    val running = process
                    val output = StringBuilder()
                    val reader = Thread {
                        runCatching {
                            BufferedReader(InputStreamReader(running.inputStream)).useLines { lines ->
                                lines.forEach { line -> synchronized(output) { output.appendLine(line) } }
                            }
                        }
                    }.apply { isDaemon = true; start() }
                    val finished = withTimeoutOrNull(PROBE_HARD_TIMEOUT_MS) {
                        // Espera cooperativa: si cancelan, el finally mata el proceso.
                        while (running.isAlive) {
                            currentCoroutineContext().ensureActive()
                            Thread.sleep(25)
                        }
                        true
                    }
                    if (finished == null) {
                        running.destroyForcibly()
                        return@withContext ProbeOutcome.NoReply
                    }
                    reader.join(300)
                    val elapsedMs = (System.nanoTime() - started) / 1_000_000
                    val text = synchronized(output) { output.toString() }
                    TracerouteParser.parse(text, destinationIp, elapsedMs)
                } catch (e: CancellationException) {
                    process?.destroyForcibly()
                    throw e
                } catch (e: Exception) {
                    ProbeOutcome.Error("El ping del sistema falló: ${e.message ?: "error desconocido"}.")
                } finally {
                    process?.destroyForcibly()
                }
            }

        private const val PROBE_HARD_TIMEOUT_MS = 2_500L

        private fun startPing(ttl: Int, destinationIp: String): Process? {
            val args = listOf("-n", "-c", "1", "-W", "1", "-t", ttl.toString(), destinationIp)
            for (binary in listOf("/system/bin/ping", "ping")) {
                runCatching {
                    return ProcessBuilder(listOf(binary) + args)
                        .redirectErrorStream(true)
                        .start()
                }
            }
            return null
        }
    }
}
