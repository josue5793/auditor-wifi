package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PingTest {
    private fun ok(ms: Long, method: PingMethod = PingMethod.ICMP, port: Int? = null) =
        PingResult(ms, method, port)

    private val fail = PingResult(null, PingMethod.NONE)

    @Test fun `sin pruebas espera primera respuesta`() {
        val s = PingStats()
        assertEquals(PingState.WAITING, s.state)
        assertEquals(0, s.lossPercent)
        assertNull(s.averageLatencyMs)
        assertEquals("Nunca ha respondido en esta sesión", s.lastAnswerLabel(10_000))
    }

    @Test fun `respuestas cuentan latencia metodo y promedio`() {
        var s = PingStats()
        s = s.record(ok(10), 1_000)
        s = s.record(ok(30, PingMethod.TCP, 443), 2_000)
        assertEquals(2, s.sent); assertEquals(2, s.received); assertEquals(0, s.failures)
        assertEquals(0, s.lossPercent)
        assertEquals(20L, s.averageLatencyMs)
        assertEquals(10L, s.minLatencyMs); assertEquals(30L, s.maxLatencyMs)
        assertEquals(PingState.CONNECTED, s.state)
        assertEquals("TCP puerto 443", PingResult(30, PingMethod.TCP, 443).methodLabel)
        assertEquals("Última respuesta: ahora", s.lastAnswerLabel(2_500))
    }

    @Test fun `un fallo marca intermitente y perdida`() {
        var s = PingStats().record(ok(12), 0).record(fail, 1_000)
        assertEquals(1, s.failures); assertEquals(50, s.lossPercent)
        assertEquals(PingState.INTERMITTENT, s.state)
        assertEquals(1L, s.secondsSinceLastAnswer(1_000))
        s = s.record(ok(9), 2_000)
        assertEquals(0, s.consecutiveFailures)
        assertEquals(PingState.INTERMITTENT, s.state)
        // Tras tres respuestas seguidas el semáforo se recupera; la pérdida histórica se conserva.
        s = s.record(ok(8), 3_000).record(ok(7), 4_000)
        assertEquals(PingState.CONNECTED, s.state)
        assertEquals(1, s.failures)
    }

    @Test fun `tres fallos seguidos sin respuesta y tiempo desde ultima`() {
        var s = PingStats().record(ok(5), 0)
        repeat(3) { s = s.record(fail, (it + 1) * 1_000L) }
        assertEquals(PingState.NO_RESPONSE, s.state)
        assertEquals(75, s.lossPercent)
        assertEquals("Última respuesta: hace 3 s", s.lastAnswerLabel(3_000))
        assertEquals("Última respuesta: hace 1 min 5 s", s.lastAnswerLabel(65_000))
    }

    @Test fun `nunca responde perdida total`() {
        var s = PingStats()
        repeat(4) { s = s.record(fail, it * 1_000L) }
        assertEquals(100, s.lossPercent)
        assertEquals(PingState.NO_RESPONSE, s.state)
        assertNull(s.lastAnsweredAtMs)
    }
}
