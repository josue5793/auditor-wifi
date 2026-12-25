package mx.cev.auditorwifi.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Parser, resumen y motor de traceroute (#43/#44) con fixtures de salida
 * iputils (el ping de Android); ver docs/TRACEROUTE-SPIKE.md.
 */
class TracerouteTest {

    // --- Parser (#43) ---

    @Test
    fun `ttl excedido identifica al router intermedio`() {
        val output = """
            PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.
            From 192.168.1.254 icmp_seq=1 Time to live exceeded

            --- 8.8.8.8 ping statistics ---
            1 packets transmitted, 0 received, +1 errors, 100% packet loss, time 0ms
        """.trimIndent()
        val outcome = TracerouteParser.parse(output, "8.8.8.8", elapsedMs = 4)
        assertEquals(ProbeOutcome.Reply("192.168.1.254", 4L, reachedDestination = false), outcome)
    }

    @Test
    fun `respuesta del destino marca llegada y usa time`() {
        val output = """
            PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.
            64 bytes from 8.8.8.8: icmp_seq=1 ttl=57 time=9.84 ms

            --- 8.8.8.8 ping statistics ---
            1 packets transmitted, 1 received, 0% packet loss, time 0ms
        """.trimIndent()
        val outcome = TracerouteParser.parse(output, "8.8.8.8", elapsedMs = 30)
        assertEquals(ProbeOutcome.Reply("8.8.8.8", 9L, reachedDestination = true), outcome)
    }

    @Test
    fun `respuesta con nombre entre parentesis`() {
        val output = "64 bytes from dns.google (8.8.8.8): icmp_seq=1 ttl=57 time=12.1 ms"
        val outcome = TracerouteParser.parse(output, "8.8.8.8")
        assertEquals(ProbeOutcome.Reply("8.8.8.8", 12L, reachedDestination = true), outcome)
    }

    @Test
    fun `timeout sin lineas de respuesta es sin respuesta`() {
        val output = """
            PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.

            --- 8.8.8.8 ping statistics ---
            1 packets transmitted, 0 received, 100% packet loss, time 1000ms
        """.trimIndent()
        assertEquals(ProbeOutcome.NoReply, TracerouteParser.parse(output, "8.8.8.8", 1001))
    }

    @Test
    fun `destino inalcanzable se distingue`() {
        val output = "From 192.168.1.254 icmp_seq=1 Destination Host Unreachable"
        assertEquals(
            ProbeOutcome.Unreachable("192.168.1.254"),
            TracerouteParser.parse(output, "10.0.0.9", 3),
        )
    }

    @Test
    fun `host desconocido es error claro`() {
        val output = "ping: noexiste.invalid: Name or service not known"
        val outcome = TracerouteParser.parse(output, null)
        assertTrue(outcome is ProbeOutcome.Error)
    }

    @Test
    fun `salida localizada se parsea por ip y numeros`() {
        // Variante con texto no inglés: la IP y el patrón From bastan.
        val output = "From 10.20.30.1 icmp_seq=1 TTL expirado en tránsito"
        val outcome = TracerouteParser.parse(output, "8.8.8.8", elapsedMs = 18)
        assertEquals(ProbeOutcome.Reply("10.20.30.1", 18L, reachedDestination = false), outcome)
    }

    // --- Validación de destino ---

    @Test
    fun `validacion de destino`() {
        assertNull(TracerouteParser.validateDestination("8.8.8.8"))
        assertNull(TracerouteParser.validateDestination("dns.google"))
        assertTrue(TracerouteParser.validateDestination("") != null)
        assertTrue(TracerouteParser.validateDestination("999.1.1.1") != null)
        assertTrue(TracerouteParser.validateDestination("2001:db8::1") != null)
        assertTrue(TracerouteParser.validateDestination("con espacios.com") != null)
    }

    // --- Resumen (#43) ---

    private fun hop(n: Int, ip: String?, ms: Long?, state: HopState = HopState.RESPONDE) =
        TracerouteHop(number = n, ip = ip, latenciesMs = listOf(ms, ms), state = state)

    @Test
    fun `resumen de ruta sana`() {
        val hops = listOf(
            hop(1, "192.168.1.254", 3),
            hop(2, "10.0.0.1", 12),
            hop(3, "8.8.8.8", 20, HopState.DESTINO),
        )
        val summary = TracerouteSummary.summarize(hops, "8.8.8.8", reached = true)
        assertTrue(summary.contains("Destino alcanzado en 3"))
        assertTrue(summary.contains("sana"))
    }

    @Test
    fun `resumen distingue lentitud dentro y fuera de la red`() {
        val dentro = TracerouteSummary.summarize(
            listOf(hop(1, "192.168.1.254", 240), hop(2, "8.8.8.8", 260, HopState.DESTINO)),
            "8.8.8.8", reached = true,
        )
        assertTrue(dentro.contains("dentro de tu red"))
        val fuera = TracerouteSummary.summarize(
            listOf(
                hop(1, "192.168.1.254", 3), hop(2, "10.0.0.1", 10),
                hop(3, "203.0.113.1", 180), hop(4, "8.8.8.8", 190, HopState.DESTINO),
            ),
            "8.8.8.8", reached = true,
        )
        assertTrue(fuera.contains("fuera de tu red"))
        assertTrue(fuera.contains("salto 3"))
    }

    @Test
    fun `resumen no inventa datos en saltos sin respuesta`() {
        val hops = listOf(
            hop(1, "192.168.1.254", 3),
            TracerouteHop(number = 2, ip = null, latenciesMs = listOf(null, null)),
            hop(3, "8.8.8.8", 25, HopState.DESTINO),
        )
        val summary = TracerouteSummary.summarize(hops, "8.8.8.8", reached = true)
        assertTrue(summary.contains("no respondieron"))
        assertTrue(summary.contains("no significa caída"))
    }

    // --- Motor (#44) con sondas falsas ---

    private fun engineWith(probes: Map<Int, ProbeOutcome>) = TracerouteEngine(
        probeRunner = { ttl, _ -> probes[ttl] ?: ProbeOutcome.NoReply },
        resolver = { "8.8.8.8" },
        nameResolver = { null },
    )

    @Test
    fun `motor para al llegar al destino y emite saltos en vivo`() = runBlocking {
        val engine = engineWith(
            mapOf(
                1 to ProbeOutcome.Reply("192.168.1.254", 3, reachedDestination = false),
                2 to ProbeOutcome.NoReply,
                3 to ProbeOutcome.Reply("8.8.8.8", 20, reachedDestination = true),
            )
        )
        val live = mutableListOf<TracerouteHop>()
        val result = engine.run("8.8.8.8") { live += it }
        assertTrue(result.reached)
        assertEquals(3, result.hops.size)
        assertEquals(result.hops, live)
        assertEquals(HopState.SIN_RESPUESTA, result.hops[1].state)
        assertEquals(HopState.DESTINO, result.hops[2].state)
    }

    @Test
    fun `motor respeta el maximo de saltos`() = runBlocking {
        val engine = engineWith(emptyMap())
        val result = engine.run("8.8.8.8", maxHops = 5)
        assertEquals(5, result.hops.size)
        assertTrue(!result.reached)
    }

    @Test
    fun `motor para si el destino es inalcanzable`() = runBlocking {
        val engine = engineWith(
            mapOf(1 to ProbeOutcome.Unreachable("192.168.1.254"))
        )
        val result = engine.run("8.8.8.8")
        assertEquals(1, result.hops.size)
        assertEquals(HopState.INALCANZABLE, result.hops[0].state)
    }

    @Test
    fun `motor rechaza destino invalido sin sondas`() = runBlocking {
        var probes = 0
        val engine = TracerouteEngine(
            probeRunner = { _, _ -> probes++; ProbeOutcome.NoReply },
            resolver = { "8.8.8.8" },
            nameResolver = { null },
        )
        val result = engine.run("999.1.1.1")
        assertTrue(result.error != null)
        assertEquals(0, probes)
    }

    @Test
    fun `cancelar detiene el motor`() = runBlocking {
        val engine = TracerouteEngine(
            probeRunner = { _, _ -> delay(10_000); ProbeOutcome.NoReply },
            resolver = { "8.8.8.8" },
            nameResolver = { null },
        )
        val job = async { engine.run("8.8.8.8") }
        delay(100)
        job.cancel()
        try {
            job.await()
            fail("Debió lanzar CancellationException")
        } catch (expected: CancellationException) {
            // Cancelación efectiva.
        }
    }
}
