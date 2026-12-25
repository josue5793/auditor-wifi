package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverageTest {
    private fun sample(
        rssi: Int?,
        bssid: String = "aa:bb:cc:dd:ee:01",
        timestamp: Long = 1_000L,
        latency: Long? = null,
    ) = CoverageSample(
        timestamp = timestamp,
        connected = rssi != null,
        rssi = rssi,
        ssid = if (rssi != null) "Casa" else "",
        bssid = if (rssi != null) bssid else "-",
        band = "2.4 GHz",
        channel = 6,
        linkSpeedMbps = 72,
        gatewayLatencyMs = latency,
    )

    @Test fun `clasificacion por umbrales`() {
        assertEquals(CoverageLevel.BUENA, CoverageLogic.classifyRssi(-55))
        assertEquals(CoverageLevel.BUENA, CoverageLogic.classifyRssi(-67))
        assertEquals(CoverageLevel.REGULAR, CoverageLogic.classifyRssi(-70))
        assertEquals(CoverageLevel.REGULAR, CoverageLogic.classifyRssi(-75))
        assertEquals(CoverageLevel.DEBIL, CoverageLogic.classifyRssi(-80))
        assertEquals(CoverageLevel.SIN_COBERTURA, CoverageLogic.classifyRssi(-90))
        assertEquals(CoverageLevel.SIN_COBERTURA, CoverageLogic.classifyRssi(null))
    }

    @Test fun `zona calcula promedio minimo y maximo`() {
        val zone = CoverageZone("Sala", listOf(sample(-50), sample(-60), sample(-70)))
        assertEquals(-60, zone.averageRssi)
        assertEquals(-70, zone.minRssi)
        assertEquals(-50, zone.maxRssi)
        assertEquals(CoverageLevel.BUENA, zone.level)
    }

    @Test fun `zona sin mediciones es sin cobertura`() {
        val zone = CoverageZone("Patio", emptyList())
        assertNull(zone.averageRssi)
        assertEquals(CoverageLevel.SIN_COBERTURA, zone.level)
        assertTrue(zone.isProblem)
    }

    @Test fun `mayoria desconectada es sin cobertura aunque conecte una vez`() {
        val zone = CoverageZone("Azotea", listOf(sample(-60), sample(null), sample(null)))
        assertEquals(2, zone.disconnectedCount)
        assertEquals(CoverageLevel.SIN_COBERTURA, zone.level)
    }

    @Test fun `latencia media ignora mediciones sin respuesta`() {
        val zone = CoverageZone("Aula 3", listOf(sample(-60, latency = 4), sample(-62), sample(-61, latency = 8)))
        assertEquals(6L, zone.averageLatencyMs)
    }

    @Test fun `roaming detecta cambio de BSSID`() {
        val event = CoverageLogic.roamingBetween(
            sample(-60, bssid = "aa:01"),
            sample(-58, bssid = "aa:02", timestamp = 2_000L),
            "Pasillo",
        )
        assertEquals("Pasillo", event?.zoneName)
        assertEquals("aa:01", event?.fromBssid)
        assertEquals("aa:02", event?.toBssid)
    }

    @Test fun `sin roaming si el BSSID es el mismo o falta conexion`() {
        assertNull(CoverageLogic.roamingBetween(sample(-60), sample(-61), "Sala"))
        assertNull(CoverageLogic.roamingBetween(sample(-60), sample(null), "Sala"))
        assertNull(CoverageLogic.roamingBetween(null, sample(-60), "Sala"))
    }

    @Test fun `zonas problema y puntuacion del recorrido`() {
        val walk = CoverageWalk(
            id = 1,
            timestamp = 1,
            ssid = "Casa",
            zones = listOf(
                CoverageZone("Sala", listOf(sample(-55))),
                CoverageZone("Recámara", listOf(sample(-72))),
                CoverageZone("Patio", listOf(sample(-82))),
                CoverageZone("Bodega", listOf(sample(null))),
            ),
        )
        assertEquals(listOf("Patio", "Bodega"), walk.problemZones.map { it.name })
        // (100 + 70 + 35 + 0) / 4 = 51.25 -> 51
        assertEquals(51, walk.score)
        assertEquals(4, walk.sampleCount)
    }

    @Test fun `hallazgos del recorrido marcan zonas debiles`() {
        val walk = CoverageWalk(
            id = 1,
            timestamp = 1,
            ssid = "Casa",
            zones = listOf(CoverageZone("Patio", listOf(sample(-82)))),
            roamingEvents = listOf(RoamingEvent(2, "Patio", "aa:01", "aa:02", "Casa")),
        )
        val findings = CoverageLogic.findings(walk)
        assertTrue(findings.any { it.title == "Cobertura débil en Patio" && it.severity == Severity.BAD })
        assertTrue(findings.any { it.title == "Cambio de AP en Patio" })
    }
}
