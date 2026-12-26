package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceClassifierTest {
    @Test fun telefonoAndroid() {
        val r = DeviceClassifier.classify(DeviceSignals(vendor = "Samsung", factoryName = "Galaxy-A54"))
        assertEquals(DeviceKind.PHONE, r.kind)
        assertTrue(r.confidencePercent in 50..95)
        assertTrue(r.signals.isNotEmpty())
    }

    @Test fun iphone() {
        val r = DeviceClassifier.classify(
            DeviceSignals(vendor = "Apple", factoryName = "iPhone-de-Ana", openPorts = listOf(62078)),
        )
        assertEquals(DeviceKind.PHONE, r.kind)
    }

    @Test fun pcWindows() {
        val r = DeviceClassifier.classify(
            DeviceSignals(vendor = "Dell", hostname = "DESKTOP-ABC123", openPorts = listOf(445, 3389), ttl = 128),
        )
        assertEquals(DeviceKind.PC_WINDOWS, r.kind)
        assertTrue(r.signals.any { "445" in it || "3389" in it })
    }

    @Test fun mac() {
        val r = DeviceClassifier.classify(
            DeviceSignals(vendor = "Apple", factoryName = "MacBook-Pro", services = listOf("AirPlay"), openPorts = listOf(548)),
        )
        assertEquals(DeviceKind.MAC, r.kind)
    }

    @Test fun dvrHikvisionYDahua() {
        val hik = DeviceClassifier.classify(
            DeviceSignals(vendor = "Hikvision", openPorts = listOf(554, 8000), services = listOf("Cámara RTSP")),
        )
        assertEquals(DeviceKind.DVR, hik.kind)
        assertTrue(hik.confidencePercent >= 70)
        val dahua = DeviceClassifier.classify(
            DeviceSignals(vendor = "Dahua", openPorts = listOf(37777), services = listOf("DVR Dahua")),
        )
        assertEquals(DeviceKind.DVR, dahua.kind)
    }

    @Test fun tvEImpresora() {
        assertEquals(
            DeviceKind.TV,
            DeviceClassifier.classify(DeviceSignals(factoryName = "Chromecast-Sala", openPorts = listOf(8008))).kind,
        )
        assertEquals(
            DeviceKind.PRINTER,
            DeviceClassifier.classify(DeviceSignals(vendor = "Epson", openPorts = listOf(9100, 631))).kind,
        )
    }

    @Test fun desconocidoSinSenales() {
        val r = DeviceClassifier.classify(DeviceSignals())
        assertEquals(DeviceKind.UNKNOWN, r.kind)
        assertTrue(r.signals.isNotEmpty())
    }

    @Test fun macAleatoriaIgnoraFabricante() {
        // Segundo dígito hex '2' = MAC localmente administrada/aleatoria.
        val r = DeviceClassifier.classify(DeviceSignals(vendor = "Hikvision", mac = "02:11:22:33:44:55"))
        assertEquals(DeviceKind.UNKNOWN, r.kind)
        assertTrue(r.signals.any { "aleatoria" in it })
    }

    @Test fun correccionManualPrevalece() {
        val r = DeviceClassifier.classify(
            DeviceSignals(vendor = "Samsung", factoryName = "Galaxy-A54"),
            manualKind = DeviceKind.DVR,
        )
        assertEquals(DeviceKind.DVR, r.kind)
        assertTrue(r.manual)
        assertEquals(100, r.confidencePercent)
    }

    @Test fun puertaDeEnlaceYEsteTelefono() {
        assertEquals(DeviceKind.ROUTER, DeviceClassifier.classify(DeviceSignals(isGateway = true)).kind)
        assertEquals(DeviceKind.PHONE, DeviceClassifier.classify(DeviceSignals(isSelf = true)).kind)
    }

    @Test fun parsePingTtl() {
        assertEquals(64, DeviceClassifier.parsePingTtl("64 bytes from 192.168.1.5: icmp_seq=1 ttl=64 time=3.1 ms"))
        assertEquals(128, DeviceClassifier.parsePingTtl("Respuesta desde 192.168.1.9: bytes=32 tiempo=2ms TTL=128"))
        assertNull(DeviceClassifier.parsePingTtl("Destination Host Unreachable"))
        assertNull(DeviceClassifier.parsePingTtl(""))
    }

    @Test fun senalesMdnsPorTipoDeServicio() {
        assertEquals(
            DeviceKind.PRINTER,
            DeviceClassifier.classify(DeviceSignals(services = listOf("_ipp._tcp."))).kind,
        )
        assertEquals(
            DeviceKind.PHONE,
            DeviceClassifier.classify(DeviceSignals(services = listOf("_companion-link._tcp."), vendor = "Apple")).kind,
        )
        // El servicio «AirPlay» del puerto 7000 también cuenta, no solo _airplay.
        val tv = DeviceClassifier.classify(DeviceSignals(services = listOf("AirPlay"), openPorts = listOf(7000)))
        assertEquals(DeviceKind.TV, tv.kind)
    }
}
