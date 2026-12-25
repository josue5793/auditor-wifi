package mx.cev.auditorwifi.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Motor de traceroute cancelable (#44): TTL creciente con el `ping` del
 * sistema, 2 sondas por salto, timeout 1 s, máximo 30 saltos y parada al
 * llegar al destino. La sonda es inyectable para probar la lógica de
 * parada/cancelación sin red.
 */
class TracerouteEngine(
    private val probe: suspend (destination: String, ttl: Int) -> ProbeParse = SystemPingProbe::probe,
) {
    @Volatile
    private var cancelRequested = false

    fun cancel() {
        cancelRequested = true
        SystemPingProbe.cancelCurrent()
    }

    suspend fun run(
        destination: String,
        maxHops: Int = 30,
        probesPerHop: Int = 2,
        onHop: (List<TracerouteHop>) -> Unit = {},
    ): List<TracerouteHop> {
        cancelRequested = false
        val hops = mutableListOf<TracerouteHop>()
        for (ttl in 1..maxHops.coerceIn(1, 30)) {
            currentCoroutineContext().ensureActive()
            if (cancelRequested) throw CancellationException("Traceroute cancelado")
            val probes = mutableListOf<ProbeParse>()
            repeat(probesPerHop.coerceIn(1, 4)) {
                currentCoroutineContext().ensureActive()
                if (cancelRequested) throw CancellationException("Traceroute cancelado")
                probes += probe(destination, ttl)
                if (probes.last().unknownHost) return@repeat
            }
            val hop = TracerouteParser.mergeProbes(ttl, probes)
            hops += hop
            onHop(hops.toList())
            if (hop.status == HopStatus.DESTINO || hop.status == HopStatus.ERROR) break
        }
        return hops
    }
}

/**
 * Sonda con el binario `ping` del sistema (ruta principal del spike #42;
 * la validación con salidas reales del teléfono de Josué sigue pendiente).
 * Sin root y sin permisos nuevos. Cancelar destruye el proceso en curso.
 */
object SystemPingProbe {
    @Volatile
    private var current: Process? = null

    fun cancelCurrent() {
        runCatching { current?.destroyForcibly() }
    }

    suspend fun probe(destination: String, ttl: Int): ProbeParse = withContext(Dispatchers.IO) {
        val process = try {
            ProcessBuilder("ping", "-c", "1", "-W", "1", "-t", ttl.toString(), destination)
                .redirectErrorStream(true)
                .start()
        } catch (e: Exception) {
            return@withContext ProbeParse(noResponse = true)
        }
        current = process
        try {
            val finished = process.waitFor(1600, TimeUnit.MILLISECONDS)
            if (!finished) process.destroyForcibly()
            val output = runCatching {
                process.inputStream.bufferedReader().readText()
            }.getOrDefault("")
            TracerouteParser.parse(output, destination)
        } catch (e: CancellationException) {
            process.destroyForcibly()
            throw e
        } finally {
            if (current === process) current = null
        }
    }
}
