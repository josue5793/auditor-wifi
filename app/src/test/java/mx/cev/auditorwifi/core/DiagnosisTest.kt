package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosisTest {
    private fun network(
        ssid: String = "Casa",
        bssid: String = "aa:bb:cc:dd:ee:01",
        rssi: Int = -50,
        channel: Int = 6,
        security: String = "WPA2",
        capabilities: String = "[WPA2-PSK-CCMP]",
        width: Int = 20,
    ) = WifiNetwork(ssid, bssid, rssi, 2437, channel, "2.4 GHz", security, capabilities, width)

    private fun info(rssi: Int = -50, ssid: String = "Casa") = ConnectionInfo(
        ssid = ssid,
        bssid = "aa:bb:cc:dd:ee:01",
        rssi = rssi,
        gateway = "192.168.1.1",
    )

    @Test fun `red buena puntua alto`() {
        val (score, findings) = Diagnosis.evaluate(info(), listOf(network()), null, emptyList())
        assertEquals(100, score)
        assertTrue(findings.any { it.title == "Señal excelente" })
    }

    @Test fun `sin conexion puntua cero`() {
        val (score, findings) = Diagnosis.evaluate(
            info(ssid = "Sin conexión"), emptyList(), null, emptyList(),
        )
        assertEquals(0, score)
        assertTrue(findings.any { it.severity == Severity.BAD })
    }

    @Test fun `senal muy debil resta 30`() {
        val (score, _) = Diagnosis.evaluate(info(rssi = -85), listOf(network(rssi = -85)), null, emptyList())
        assertEquals(70, score)
    }

    @Test fun `red abierta resta 40 por seguridad`() {
        val open = network(security = "Abierta", capabilities = "[ESS]")
        assertEquals(40, Diagnosis.securityPenalty(listOf(open), info()))
        val (score, findings) = Diagnosis.evaluate(info(), listOf(open), null, emptyList())
        assertEquals(60, score)
        assertTrue(findings.any { it.title == "Red abierta" })
    }

    @Test fun `WEP resta igual que abierta`() {
        val wep = network(security = "WEP", capabilities = "[WEP]")
        assertEquals(40, Diagnosis.securityPenalty(listOf(wep), info()))
    }

    @Test fun `WPA antiguo WPS y SSID por defecto suman`() {
        val old = network(
            ssid = "INFINITUM1234",
            security = "WPA",
            capabilities = "[WPA-PSK-TKIP][WPS]",
        )
        // 15 WPA + 10 WPS + 10 SSID por defecto
        assertEquals(35, Diagnosis.securityPenalty(listOf(old), info()))
    }

    @Test fun `canal solapado y ancho excesivo restan`() {
        val bad = network(channel = 3, width = 40)
        // Vecinos fuertes en 1 y 6: el canal propio está saturado y el 11 libre.
        val neighbors = listOf(
            network(bssid = "aa:bb:cc:dd:ee:02", channel = 1, rssi = -40),
            network(bssid = "aa:bb:cc:dd:ee:03", channel = 6, rssi = -40),
        )
        val (score, findings) = Diagnosis.evaluate(info(), listOf(bad) + neighbors, null, emptyList())
        // -15 canal saturado frente al 11 libre, -10 solapado, -5 ancho
        assertEquals(70, score)
        assertTrue(findings.any { it.title.contains("solapado") })
        assertTrue(findings.any { it.title.contains("Ancho") })
    }

    @Test fun `perdida grave y latencia alta restan`() {
        val probe = ProbeResult(
            gatewayLatencyMs = 80,
            internetLatencyMs = 200,
            packetLossPercent = 40,
            downloadMbps = 5.0,
            dnsLatencyMs = 500,
            jitterMs = 50,
        )
        val (score, _) = Diagnosis.evaluate(info(), listOf(network()), probe, emptyList())
        // 100 -15 gateway -10 internet -25 pérdida -5 jitter -15 bajada -5 DNS
        assertEquals(25, score)
    }

    @Test fun `channelScores recomienda canal libre`() {
        val networks = listOf(
            network(bssid = "01", channel = 1, rssi = -40),
            network(bssid = "02", channel = 1, rssi = -45),
            network(bssid = "03", channel = 6, rssi = -80),
        )
        val scores = channelScores(networks, "2.4 GHz")
        assertEquals(setOf(1, 6, 11), scores.keys)
        assertTrue(scores.getValue(1) > scores.getValue(11))
        assertEquals(11, scores.minByOrNull { it.value }?.key)
    }

    @Test fun `channelScores 5 GHz solo penaliza mismo canal`() {
        val net5 = WifiNetwork("Casa5", "aa", -50, 5180, 36, "5 GHz", "WPA2", "", 20)
        val scores = channelScores(listOf(net5), "5 GHz")
        assertTrue(scores.getValue(36) > 0)
        assertEquals(0, scores.getValue(149))
    }
}
