package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SsidResolutionTest {

    private fun net(ssid: String, bssid: String, rssi: Int, frequency: Int = 5805) = WifiNetwork(
        ssid = ssid, bssid = bssid, rssi = rssi, frequency = frequency,
        channel = 161, band = "5 GHz", security = "WPA2",
        capabilities = "[WPA2-PSK]", channelWidthMhz = 80,
    )

    @Test
    fun `ssid redactado y bssid generico se descartan`() {
        assertNull(cleanSsid("<unknown ssid>"))
        assertNull(cleanSsid(null))
        assertNull(cleanSsid("  "))
        assertEquals("MiRed", cleanSsid("\"MiRed\""))
        assertNull(cleanBssid("02:00:00:00:00:00"))
        assertEquals("AA:BB:CC:DD:EE:FF", cleanBssid("AA:BB:CC:DD:EE:FF"))
    }

    @Test
    fun `resolveIdentity prefiere la primera fuente valida`() {
        val redacted = WifiIdentity("<unknown ssid>", "02:00:00:00:00:00")
        val callback = WifiIdentity("\"Familia\"", "AA:BB:CC:DD:EE:FF")
        val resolved = resolveIdentity(callback, redacted)
        assertEquals("Familia", resolved.ssid)
        assertEquals("AA:BB:CC:DD:EE:FF", resolved.bssid)
        // Si la primera fuente solo trae BSSID, el SSID puede venir de otra.
        val mixed = resolveIdentity(WifiIdentity(null, "AA:BB:CC:DD:EE:FF"), callback)
        assertEquals("Familia", mixed.ssid)
    }

    @Test
    fun `respaldo por bssid conocido manda`() {
        val networks = listOf(
            net("Otra", "11:11:11:11:11:11", -60),
            net("Familia", "AA:BB:CC:DD:EE:FF", -63),
        )
        val id = scanFallbackIdentity(networks, "aa:bb:cc:dd:ee:ff", 5805, -63)
        assertEquals("Familia", id.ssid)
        assertEquals("AA:BB:CC:DD:EE:FF", id.bssid)
    }

    @Test
    fun `respaldo inequivoco con varias radios del mismo ssid`() {
        // Caso de campo #27: 4 radios con el mismo nombre, conexión a -63 dBm en 5805 MHz.
        val networks = listOf(
            net("Familia", "AA:00:00:00:00:01", -63),
            net("Familia", "AA:00:00:00:00:02", -65),
            net("Vecino", "BB:00:00:00:00:01", -90),
            net("Familia", "AA:00:00:00:00:03", -63, frequency = 2412),
        )
        val id = scanFallbackIdentity(networks, null, 5805, -63)
        assertEquals("Familia", id.ssid)
        assertNull(id.bssid) // dos radios candidatas: no se inventa el BSSID
    }

    @Test
    fun `respaldo ambiguo no inventa identidad`() {
        val networks = listOf(
            net("Familia", "AA:00:00:00:00:01", -63),
            net("Vecino", "BB:00:00:00:00:01", -64),
        )
        val id = scanFallbackIdentity(networks, null, 5805, -63)
        assertNull(id.ssid)
        assertNull(id.bssid)
    }

    @Test
    fun `motivo del ssid oculto distingue permiso concedido`() {
        assertEquals(SsidHiddenReason.NONE, ssidHiddenReason(hidden = false, permissionGranted = false))
        assertEquals(SsidHiddenReason.NO_PERMISSION, ssidHiddenReason(hidden = true, permissionGranted = false))
        assertEquals(
            SsidHiddenReason.PERMISSION_GRANTED_BUT_REDACTED,
            ssidHiddenReason(hidden = true, permissionGranted = true),
        )
    }
}
