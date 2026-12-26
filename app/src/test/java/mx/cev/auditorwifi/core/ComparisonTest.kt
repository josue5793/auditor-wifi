package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparisonTest {
    private fun snapshot(
        id: Long = 1,
        timestamp: Long = 1_000,
        ssid: String = "Casa",
        score: Int = 55,
        rssi: Int? = -72,
        channel: Int? = 6,
        band: String? = "2.4 GHz",
        neighbors: Int? = 12,
        interfering: Int? = 5,
        gatewayLatency: Long? = 40,
        internetLatency: Long? = 90,
        loss: Int? = 10,
        download: Double? = 18.0,
        upload: Double? = 6.0,
        devices: Int = 8,
        securityIssues: Int? = 2,
        findings: List<Finding> = listOf(
            Finding(Severity.WARN, "Señal débil", ""),
            Finding(Severity.BAD, "Pérdida de paquetes", ""),
            Finding(Severity.OK, "Cifrado correcto", ""),
        ),
    ) = AuditSnapshot(
        id = id,
        timestamp = timestamp,
        ssid = ssid,
        score = score,
        summary = "",
        findings = findings,
        networksCount = 13,
        devicesCount = devices,
        rssiDbm = rssi,
        channel = channel,
        band = band,
        security = "WPA2",
        neighborNetworks = neighbors,
        interferingNetworks = interfering,
        gatewayLatencyMs = gatewayLatency,
        internetLatencyMs = internetLatency,
        packetLossPercent = loss,
        downloadMbps = download,
        uploadMbps = upload,
        securityIssues = securityIssues,
    )

    private fun row(comparison: AuditComparison, label: String) =
        comparison.rows.first { it.label == label }

    @Test fun `deltas de puntuacion senal latencia y velocidad`() {
        val before = snapshot()
        val after = snapshot(
            id = 2, timestamp = 2_000, score = 85, rssi = -58, channel = 1,
            gatewayLatency = 8, internetLatency = 35, loss = 0,
            download = 64.5, upload = 20.0, interfering = 1, securityIssues = 0,
            findings = listOf(Finding(Severity.OK, "Señal excelente", "")),
        )
        val comparison = AuditComparisonLogic.compare(before, after, "AP movido al pasillo")

        assertEquals("+30/100", row(comparison, "Puntuación").deltaText)
        assertEquals(ChangeDirection.IMPROVED, row(comparison, "Puntuación").direction)
        // Ejemplo del issue: señal −72 → −58 dBm, +14 dB.
        assertEquals("-72 dBm", row(comparison, "Señal").beforeText)
        assertEquals("-58 dBm", row(comparison, "Señal").afterText)
        assertEquals("+14 dB", row(comparison, "Señal").deltaText)
        assertEquals(ChangeDirection.IMPROVED, row(comparison, "Señal").direction)
        assertEquals("−32 ms", row(comparison, "Latencia puerta de enlace").deltaText)
        assertEquals(ChangeDirection.IMPROVED, row(comparison, "Latencia puerta de enlace").direction)
        assertEquals("+46.5 Mbps", row(comparison, "Velocidad de bajada").deltaText)
        assertEquals(ChangeDirection.IMPROVED, row(comparison, "Velocidad de bajada").direction)
        assertEquals("canal 6 → 1", row(comparison, "Canal / banda").deltaText)
        assertEquals("AP movido al pasillo", comparison.note)
        assertTrue(comparison.sameSsid)
        assertTrue(comparison.improvedCount > comparison.worsenedCount)
    }

    @Test fun `empeorar se marca como empeoro`() {
        val before = snapshot(score = 90, rssi = -50, internetLatency = 30, download = 80.0)
        val after = snapshot(id = 2, timestamp = 2_000, score = 60, rssi = -80, internetLatency = 150, download = 12.0)
        val comparison = AuditComparisonLogic.compare(before, after)

        assertEquals(ChangeDirection.WORSENED, row(comparison, "Puntuación").direction)
        assertEquals("−30 dB", row(comparison, "Señal").deltaText)
        assertEquals(ChangeDirection.WORSENED, row(comparison, "Latencia a internet").direction)
        assertEquals(ChangeDirection.WORSENED, row(comparison, "Velocidad de bajada").direction)
    }

    @Test fun `sin cambio se marca igual`() {
        val comparison = AuditComparisonLogic.compare(snapshot(), snapshot(id = 2, timestamp = 2_000))
        assertEquals("sin cambio", row(comparison, "Puntuación").deltaText)
        assertEquals(ChangeDirection.SAME, row(comparison, "Señal").direction)
        assertEquals("mismo canal", row(comparison, "Canal / banda").deltaText)
        assertEquals(0, comparison.worsenedCount)
    }

    @Test fun `auditoria vieja sin metricas muestra sin dato`() {
        // Auditoría guardada por una versión anterior: sin métricas (#15).
        val old = AuditSnapshot(
            id = 1, timestamp = 1_000, ssid = "Casa", score = 55, summary = "",
            findings = emptyList(), networksCount = 10, devicesCount = 5,
        )
        val comparison = AuditComparisonLogic.compare(old, snapshot(id = 2, timestamp = 2_000, score = 85))

        assertEquals("sin dato", row(comparison, "Señal").beforeText)
        assertEquals("sin dato", row(comparison, "Señal").deltaText)
        assertEquals(ChangeDirection.UNKNOWN, row(comparison, "Señal").direction)
        assertEquals("sin dato", row(comparison, "Velocidad de bajada").deltaText)
        // La puntuación sí existe en auditorías viejas y se compara.
        assertEquals("+30/100", row(comparison, "Puntuación").deltaText)
    }

    @Test fun `ssid distinto avisa pero permite comparar`() {
        val comparison = AuditComparisonLogic.compare(
            snapshot(ssid = "Casa"),
            snapshot(id = 2, timestamp = 2_000, ssid = "Oficina"),
        )
        assertFalse(comparison.sameSsid)
        assertTrue(comparison.rows.isNotEmpty())
    }

    @Test fun `el antes es la auditoria mas antigua`() {
        val newer = snapshot(id = 2, timestamp = 2_000)
        val older = snapshot(id = 1, timestamp = 1_000)
        val (before, after) = AuditComparisonLogic.chronological(newer, older)
        assertEquals(1L, before.id)
        assertEquals(2L, after.id)
    }

    @Test fun `interferencia en 2_4 GHz cuenta canales solapados`() {
        fun net(bssid: String, channel: Int, band: String = "2.4 GHz") =
            WifiNetwork("X", bssid, -60, 2437, channel, band, "WPA2", "", 20)
        val info = ConnectionInfo(ssid = "Casa", bssid = "aa", rssi = -55, frequency = 2437)
        val networks = listOf(
            net("aa", 6),
            net("bb", 6),   // mismo canal: interfiere
            net("cc", 3),   // solapado con el 6: interfiere
            net("dd", 11),  // lejos: no interfiere
            net("ee", 6, "5 GHz"), // otra banda: no interfiere
        )
        assertEquals(2, countInterferingNetworks(networks, info))
    }

    @Test fun `interferencia en 5 GHz solo mismo canal`() {
        fun net(bssid: String, channel: Int) =
            WifiNetwork("X", bssid, -60, 5180, channel, "5 GHz", "WPA2", "", 80)
        val info = ConnectionInfo(ssid = "Casa", bssid = "aa", rssi = -55, frequency = 5180)
        val networks = listOf(net("aa", 36), net("bb", 36), net("cc", 40), net("dd", 44))
        assertEquals(1, countInterferingNetworks(networks, info))
    }
}
