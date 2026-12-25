package mx.cev.auditorwifi.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import kotlin.random.Random

/**
 * Prueba DNS comparativa (#48 motor, #49 recomendación).
 *
 * Medición justa: rondas intercaladas entre resolvedores para que un pico
 * de red no castigue a uno solo; se reporta la mediana, no el mejor caso.
 * La recomendación solo aparece con diferencia real (>20 % y >10 ms).
 */

data class DnsResolver(val name: String, val address: String, val isNetwork: Boolean = false)

data class DnsResult(
    val resolver: DnsResolver,
    val timesMs: List<Long>,
    val failures: Int,
    /** Respuestas por dominio, para detectar interceptación. */
    val answersByDomain: Map<String, Set<String>> = emptyMap(),
) {
    val successes: Int get() = timesMs.size
    val medianMs: Long? get() = DnsLogic.median(timesMs)
    val bestMs: Long? get() = timesMs.minOrNull()
}

data class DnsReport(
    val results: List<DnsResult>,
    val recommendation: String,
    val warnings: List<String>,
)

object DnsLogic {
    val DOMAINS = listOf("www.google.com", "www.cloudflare.com", "www.wikipedia.org")
    const val ROUNDS = 5
    const val TIMEOUT_MS = 2000

    fun publicResolvers(): List<DnsResolver> = listOf(
        DnsResolver("Cloudflare", "1.1.1.1"),
        DnsResolver("Google", "8.8.8.8"),
        DnsResolver("Quad9", "9.9.9.9"),
    )

    /** Resolvedores a medir: primero el de la red (si existe), luego públicos sin duplicar IP. */
    fun resolvers(networkDns: List<String>): List<DnsResolver> {
        val network = networkDns.firstOrNull { it.isNotBlank() && it != "-" }
        val list = mutableListOf<DnsResolver>()
        if (network != null) list += DnsResolver("DNS de tu red", network, isNetwork = true)
        list += publicResolvers().filter { it.address != network }
        return list
    }

    data class Query(val resolver: DnsResolver, val domain: String, val round: Int)

    /** Orden intercalado: en cada ronda se rota el resolvedor inicial. */
    fun schedule(resolvers: List<DnsResolver>, domains: List<String> = DOMAINS, rounds: Int = ROUNDS): List<Query> {
        if (resolvers.isEmpty()) return emptyList()
        val out = mutableListOf<Query>()
        for (round in 0 until rounds) {
            for (domain in domains) {
                val rotated = resolvers.indices.map { resolvers[(it + round) % resolvers.size] }
                for (resolver in rotated) out += Query(resolver, domain, round)
            }
        }
        return out
    }

    fun median(times: List<Long>): Long? {
        if (times.isEmpty()) return null
        val sorted = times.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    /**
     * Avisos de trampas: DNS privado (DoT) e interceptación sospechosa
     * (todos responden lo mismo para todo, o la misma IP para dominios
     * distintos, típico de portal cautivo).
     */
    fun warnings(
        results: List<DnsResult>,
        privateDnsActive: Boolean,
        privateDnsServer: String? = null,
    ): List<String> {
        val out = mutableListOf<String>()
        if (privateDnsActive) {
            out += "Tu teléfono tiene DNS privado activado" +
                (privateDnsServer?.let { " ($it)" } ?: "") +
                ": el teléfono no usa el DNS de la red aunque esta medición salga bien. " +
                "La comparación sigue siendo válida para el router y otros equipos."
        }
        val withAnswers = results.filter { it.answersByDomain.isNotEmpty() }
        if (withAnswers.size >= 3) {
            val domains = withAnswers.first().answersByDomain.keys
            val identicalEverywhere = domains.isNotEmpty() && domains.all { domain ->
                withAnswers.mapNotNull { it.answersByDomain[domain] }.distinct().size == 1
            }
            val medians = withAnswers.mapNotNull { it.medianMs }
            val mediansAlike = medians.size >= 3 && (medians.max() - medians.min()) <= 2
            if (identicalEverywhere && mediansAlike) {
                out += "Todos los resolvedores responden igual y en el mismo tiempo: " +
                    "es posible que el proveedor intercepte el puerto 53 y responda él mismo. " +
                    "No tomes la recomendación como definitiva en esta red."
            }
        }
        val captive = results.any { result ->
            val all = result.answersByDomain.values.flatten().toSet()
            result.answersByDomain.size >= 2 && all.size == 1
        }
        if (captive) {
            out += "Dominios distintos devuelven la misma IP: huele a portal cautivo. " +
                "Inicia sesión en la red y repite la prueba."
        }
        if (results.isNotEmpty() && results.all { it.successes == 0 }) {
            out += "Ningún resolvedor respondió por UDP/53. Puede que la red bloquee el puerto 53 " +
                "o que no haya salida a internet en este momento."
        }
        return out
    }

    /** Recomendación con evidencia (#49): umbral >20 % y >10 ms de mediana. */
    fun recommendation(results: List<DnsResult>): String {
        val measured = results.filter { it.medianMs != null }
        if (measured.isEmpty()) {
            return "No se pudo medir ningún resolvedor en esta red, ahora. " +
                "Revisa la conexión y repite la prueba."
        }
        val network = measured.firstOrNull { it.resolver.isNetwork }
        val fastest = measured.minByOrNull { it.medianMs!! }!!
        val stamp = "Medido en esta red, ahora; en otra red u otro momento puede cambiar. " +
            "La app no cambia el DNS: se cambia en el router o en los ajustes del teléfono."
        if (network == null) {
            return "En esta red, ${fastest.resolver.name} (${fastest.resolver.address}) fue el más rápido, " +
                "con mediana de ${fastest.medianMs} ms. No pude leer el DNS que entrega la red para comparar. $stamp"
        }
        if (fastest.resolver.isNetwork) {
            return "El DNS de tu red (${network.resolver.address}) ya es el más rápido aquí, " +
                "con mediana de ${network.medianMs} ms. No hay diferencia importante; deja el del router. $stamp"
        }
        val networkMedian = network.medianMs!!
        val gainMs = networkMedian - fastest.medianMs!!
        val gainPct = if (networkMedian > 0) gainMs * 100 / networkMedian else 0
        return if (gainMs > 10 && gainPct > 20) {
            "En esta red, ${fastest.resolver.name} (${fastest.resolver.address}) responde ~$gainMs ms " +
                "más rápido que el DNS de tu router (mediana ${fastest.medianMs} ms contra ${network.medianMs} ms). " +
                "Vale la pena probarlo en el router. $stamp"
        } else {
            "No hay diferencia importante entre el DNS de tu red (mediana ${network.medianMs} ms) " +
                "y el más rápido, ${fastest.resolver.name} (${fastest.medianMs} ms). Deja el del router. $stamp"
        }
    }

    fun report(
        results: List<DnsResult>,
        privateDnsActive: Boolean,
        privateDnsServer: String? = null,
    ): DnsReport = DnsReport(
        results = results,
        recommendation = recommendation(results),
        warnings = warnings(results, privateDnsActive, privateDnsServer),
    )
}

/** Motor de medición (#48): consultas UDP reales, cancelable, con progreso. */
class DnsBenchmarkEngine(
    private val timeoutMs: Int = DnsLogic.TIMEOUT_MS,
    private val random: Random = Random.Default,
) {
    suspend fun run(
        resolvers: List<DnsResolver>,
        domains: List<String> = DnsLogic.DOMAINS,
        rounds: Int = DnsLogic.ROUNDS,
        onProgress: (done: Int, total: Int, partial: List<DnsResult>) -> Unit = { _, _, _ -> },
    ): List<DnsResult> = withContext(Dispatchers.IO) {
        val schedule = DnsLogic.schedule(resolvers, domains, rounds)
        val times = resolvers.associateWith { mutableListOf<Long>() }
        val failures = resolvers.associateWith { 0 }.toMutableMap()
        val answers = resolvers.associateWith { mutableMapOf<String, MutableSet<String>>() }
        var done = 0
        for (query in schedule) {
            currentCoroutineContext().ensureActive()
            val outcome = queryOnce(query.resolver, query.domain)
            if (outcome == null) {
                failures[query.resolver] = (failures[query.resolver] ?: 0) + 1
            } else {
                times[query.resolver]?.add(outcome.first)
                answers[query.resolver]?.getOrPut(query.domain) { mutableSetOf() }
                    ?.addAll(outcome.second)
            }
            done++
            onProgress(done, schedule.size, snapshot(resolvers, times, failures, answers))
        }
        snapshot(resolvers, times, failures, answers)
    }

    private fun snapshot(
        resolvers: List<DnsResolver>,
        times: Map<DnsResolver, List<Long>>,
        failures: Map<DnsResolver, Int>,
        answers: Map<DnsResolver, Map<String, Set<String>>>,
    ): List<DnsResult> = resolvers.map { resolver ->
        DnsResult(
            resolver = resolver,
            timesMs = times[resolver]?.toList() ?: emptyList(),
            failures = failures[resolver] ?: 0,
            answersByDomain = answers[resolver]?.mapValues { it.value.toSet() } ?: emptyMap(),
        )
    }

    /** Una consulta; null si timeout, error o respuesta inválida. */
    private fun queryOnce(resolver: DnsResolver, domain: String): Pair<Long, List<String>>? {
        val id = random.nextInt(0, 65536)
        val query = runCatching { DnsPacket.buildQuery(domain, id) }.getOrNull() ?: return null
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            socket.soTimeout = timeoutMs
            val address = InetAddress.getByName(resolver.address)
            val start = System.nanoTime()
            socket.send(DatagramPacket(query, query.size, address, 53))
            val buffer = ByteArray(512)
            val response = DatagramPacket(buffer, buffer.size)
            socket.receive(response)
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            when (val parsed = DnsPacket.parseResponse(buffer, response.length, id)) {
                is DnsPacket.ParseResult.Ok -> elapsedMs to parsed.answers
                is DnsPacket.ParseResult.Error -> null
            }
        } catch (e: SocketTimeoutException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } finally {
            socket?.close()
        }
    }
}
