package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeOnLanTest {

    @Test
    fun `paquete magico byte a byte`() {
        val packet = WakeOnLanLogic.magicPacket("AA:BB:CC:DD:EE:FF")!!
        assertEquals(102, packet.size)
        for (i in 0 until 6) assertEquals(0xFF, packet[i].toInt() and 0xFF)
        val mac = listOf(0xAA, 0xBB, 0xCC, 0xDD, 0xEE, 0xFF)
        for (repeat in 0 until 16) {
            for (j in 0 until 6) {
                assertEquals(mac[j], packet[6 + repeat * 6 + j].toInt() and 0xFF)
            }
        }
    }

    @Test
    fun `parser de MAC en sus formatos`() {
        assertEquals("AA:BB:CC:DD:EE:FF", WakeOnLanLogic.normalizeMac("aa:bb:cc:dd:ee:ff"))
        assertEquals("AA:BB:CC:DD:EE:FF", WakeOnLanLogic.normalizeMac("AA-BB-CC-DD-EE-FF"))
        assertEquals("AA:BB:CC:DD:EE:FF", WakeOnLanLogic.normalizeMac("aabbccddeeff"))
        assertEquals("00:11:22:33:44:55", WakeOnLanLogic.normalizeMac(" 00:11:22:33:44:55 "))
    }

    @Test
    fun `parser de MAC rechaza invalidas`() {
        assertNull(WakeOnLanLogic.normalizeMac(""))
        assertNull(WakeOnLanLogic.normalizeMac("AA:BB:CC:DD:EE"))
        assertNull(WakeOnLanLogic.normalizeMac("AA:BB:CC:DD:EE:FF:00"))
        assertNull(WakeOnLanLogic.normalizeMac("GG:BB:CC:DD:EE:FF"))
        assertNull(WakeOnLanLogic.normalizeMac("00:00:00:00:00:00"))
        assertNull(WakeOnLanLogic.normalizeMac("FF:FF:FF:FF:FF:FF"))
        assertNull(WakeOnLanLogic.normalizeMac("01:00:5E:00:00:01")) // multicast
        assertNull(WakeOnLanLogic.magicPacket("no-es-mac"))
    }

    @Test
    fun `broadcast dirigido por prefijo`() {
        assertEquals("192.168.1.255", WakeOnLanLogic.directedBroadcast("192.168.1.139", 24))
        assertEquals("192.168.9.255", WakeOnLanLogic.directedBroadcast("192.168.9.4", 24))
        assertEquals("10.0.255.255", WakeOnLanLogic.directedBroadcast("10.0.3.7", 16))
        assertEquals("172.16.5.127", WakeOnLanLogic.directedBroadcast("172.16.5.66", 25))
        assertNull(WakeOnLanLogic.directedBroadcast("192.168.1.139", 32))
        assertNull(WakeOnLanLogic.directedBroadcast("999.168.1.1", 24))
        assertNull(WakeOnLanLogic.directedBroadcast("-", 24))
    }

    @Test
    fun `broadcast dirigido por mascara`() {
        assertEquals(
            "192.168.1.255",
            WakeOnLanLogic.directedBroadcast("192.168.1.139", "255.255.255.0"),
        )
        assertNull(WakeOnLanLogic.directedBroadcast("192.168.1.139", "255.255.0.255"))
        assertNull(WakeOnLanLogic.directedBroadcast("192.168.1.139", "255.255.255.255"))
    }

    @Test
    fun `destinos en orden sin repetir`() {
        val device = WolDevice("PC laboratorio", "AA:BB:CC:DD:EE:FF", "192.168.9.20", "192.168.9.255")
        assertEquals(
            listOf("192.168.9.255", "192.168.1.255", "255.255.255.255"),
            WakeOnLanLogic.targets(device, "192.168.1.139", 24),
        )
        val sinBroadcast = device.copy(broadcast = "")
        assertEquals(
            listOf("192.168.1.255", "255.255.255.255"),
            WakeOnLanLogic.targets(sinBroadcast, "192.168.1.139", 24),
        )
        assertEquals(
            listOf("255.255.255.255"),
            WakeOnLanLogic.targets(sinBroadcast, "-", 24),
        )
    }

    @Test
    fun `validacion de alta con errores en espanol`() {
        val (ok, noError) = WakeOnLanLogic.validateDevice(
            "PC oficina", "aa-bb-cc-dd-ee-ff", "192.168.1.50", "",
        )
        assertNull(noError)
        assertEquals("AA:BB:CC:DD:EE:FF", ok!!.mac)

        val (badMac, macError) = WakeOnLanLogic.validateDevice("PC", "xyz", "", "")
        assertNull(badMac)
        assertTrue(macError!!.contains("MAC"))

        val (_, ipError) = WakeOnLanLogic.validateDevice("PC", "AA:BB:CC:DD:EE:FF", "300.1.1.1", "")
        assertTrue(ipError!!.contains("IP"))

        val (sinNombre, _) = WakeOnLanLogic.validateDevice("", "AA:BB:CC:DD:EE:FF", "", "")
        assertTrue(sinNombre!!.name.contains("AA:BB:CC:DD:EE:FF"))
    }

    @Test
    fun `frecuentes sin duplicar por MAC y borrado`() {
        val a = WolDevice("PC 1", "AA:BB:CC:DD:EE:FF")
        val b = WolDevice("PC 2", "00:11:22:33:44:55")
        var devices = WakeOnLanLogic.upsert(emptyList(), a)
        devices = WakeOnLanLogic.upsert(devices, b)
        devices = WakeOnLanLogic.upsert(devices, a.copy(name = "PC renombrada", ip = "192.168.1.9"))
        assertEquals(2, devices.size)
        assertEquals("PC renombrada", devices.first { it.id == a.id }.name)
        devices = WakeOnLanLogic.remove(devices, "aa:bb:cc:dd:ee:ff")
        assertEquals(listOf(b), devices)
    }

    @Test
    fun `mensajes de vigilancia honestos`() {
        assertTrue(
            WakeOnLanLogic.watchMessage(WolWatchState.AWAKE, "PC laboratorio", 23, "ICMP / isReachable", 4)
                .contains("ya respondió")
        )
        val timeout = WakeOnLanLogic.watchMessage(WolWatchState.TIMEOUT, "PC laboratorio")
        assertTrue(timeout.contains("no respondió"))
        assertTrue(timeout.contains("no confirma nada"))
        assertTrue(
            WakeOnLanLogic.watchMessage(WolWatchState.SENT_NO_IP, "PC")
                .contains("Sin IP guardada")
        )
    }
}
