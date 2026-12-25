package mx.cev.auditorwifi.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Fixtures SINTÉTICAS de salida de ping (formato iputils/Android típico).
 * Las salidas reales del teléfono de Josué quedan pendientes del spike #42
 * y deben agregarse aquí cuando se capturen en campo.
 */
class TracerouteTest {
    @Test fun ttlExcedido() {
        val out = """
            PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.
            From 192.168.1.1 icmp_seq=1 Time to live exceeded

            --- 8.8.8.8 ping statistics ---
            1 packets transmitted, 0 received, +1 errors, 100% packet loss
        """.trimIndent()
        val r = TracerouteParser.parse(out, "8.8.8.8")
        assertEquals("192.168.1.1", r.ip)
        assertTrue(r.ttlExceeded)
        assertFalse(r.reachedDestination)
    }

    @Test fun destinoAlcanzado() {
        val out = "64 bytes from 8.8.8.8: icmp_seq=1 ttl=117 time=12.3 ms"
        val r = TracerouteParser.parse(out, "8.8.8.8")
        assertEquals("8.8.8.8", r.ip)
        assertEquals(12L, r.latencyMs)
        assertTrue(r.reachedDestination)
    }

    @Test fun timeoutSinRespuesta() {
        val out = """
            PING 8.8.8.8 (8.8.8.8) 56(84) bytes of data.

            --- 8.8.8.8 ping statistics ---
            1 packets transmitted, 0 received, 100% packet loss
        """.trimIndent()
        val r = TracerouteParser.parse(out, "8.8.8.8")
        assertTrue(r.noResponse)
        assertEquals(null, r.ip)
    }

    @Test fun hostDesconocido() {
        val r = TracerouteParser.parse("ping: unknown host no-existe.local", "no-existe.local")
        assertTrue(r.unknownHost)
    }

    @Test fun salidaLocalizadaPorPatrones() {
        val out = "64 bytes from 10.0.0.1: icmp_seq=1 ttl=64 time=3.1 ms"
        val r = TracerouteParser.parse(out, "ejemplo.com")
        assertEquals("10.0.0.1", r.ip)
        assertEquals(3L, r.latencyMs)
    }

    @Test fun validacionDestino() {
        assertTrue(TracerouteParser.isValidDestination("8.8.8.8"))
        assertTrue(TracerouteParser.isValidDestination("servidor-escuela.local"))
        assertFalse(TracerouteParser.isValidDestination("8.8.8.8; rm -rf"))
        assertFalse(TracerouteParser.isValidDestination("999.1.1.1"))
        assertFalse(TracerouteParser.isValidDestination(""))
        assertFalse(TracerouteParser.isValidDestination("con espacios.com"))
    }

    @Test fun resumenLatenciaFueraDeRed() {
        val hops = listOf(
            TracerouteHop(1, "192.168.1.1", latenciesMs = listOf(2, 3), status = HopStatus.RESPONDE),
            TracerouteHop(2, null, latenciesMs = listOf(null, null), status = HopStatus.SIN_RESPUESTA),
            TracerouteHop(3, "8.8.8.8", latenciesMs = listOf(180, 190), status = HopStatus.DESTINO),
        )
        val summary = TracerouteParser.summarize(hops, "8.8.8.8")
        assertTrue("Destino alcanzado" in summary)
        assertTrue("fuera de tu red" in summary)
        assertTrue("sin respuesta" in summary)
    }

    @Test fun resumenLatenciaDentroDeRed() {
        val hops = listOf(
            TracerouteHop(1, "192.168.1.1", latenciesMs = listOf(150, 160), status = HopStatus.RESPONDE),
            TracerouteHop(2, "8.8.8.8", latenciesMs = listOf(170, 175), status = HopStatus.DESTINO),
        )
        assertTrue("dentro de tu red" in TracerouteParser.summarize(hops, "8.8.8.8"))
    }

    @Test fun motorParaEnDestino() = runBlocking {
        val engine = TracerouteEngine { _, ttl ->
            if (ttl < 3) ProbeParse(ip = "10.0.0.$ttl", ttlExceeded = true)
            else ProbeParse(ip = "8.8.8.8", latencyMs = 10, reachedDestination = true)
        }
        val hops = engine.run("8.8.8.8")
        assertEquals(3, hops.size)
        assertEquals(HopStatus.DESTINO, hops.last().status)
    }

    @Test fun motorMaximo30Saltos() = runBlocking {
        val engine = TracerouteEngine { _, _ -> ProbeParse(noResponse = true) }
        val hops = engine.run("8.8.8.8")
        assertEquals(30, hops.size)
        assertTrue(hops.all { it.status == HopStatus.SIN_RESPUESTA })
    }

    @Test fun motorCancelable() = runBlocking {
        lateinit var engine: TracerouteEngine
        engine = TracerouteEngine { _, ttl ->
            if (ttl == 2) engine.cancel()
            ProbeParse(ip = "10.0.0.$ttl", ttlExceeded = true)
        }
        try {
            engine.run("8.8.8.8")
            fail("Debió cancelar")
        } catch (expected: CancellationException) {
            // esperado
        }
    }
}
