package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelsTest {
    @Test fun `canal 1 en 2412 MHz`() = assertEquals(1, frequencyToChannel(2412))

    @Test fun `canal 6 en 2437 MHz`() = assertEquals(6, frequencyToChannel(2437))

    @Test fun `canal 11 en 2462 MHz`() = assertEquals(11, frequencyToChannel(2462))

    @Test fun `canal 14 en 2484 MHz`() = assertEquals(14, frequencyToChannel(2484))

    @Test fun `canal 36 en 5180 MHz`() = assertEquals(36, frequencyToChannel(5180))

    @Test fun `canal 149 en 5745 MHz`() = assertEquals(149, frequencyToChannel(5745))

    @Test fun `frecuencia desconocida da canal cero`() = assertEquals(0, frequencyToChannel(900))

    @Test fun `banda 2_4 GHz`() = assertEquals("2.4 GHz", bandOf(2437))

    @Test fun `banda 5 GHz`() = assertEquals("5 GHz", bandOf(5180))

    @Test fun `banda 6 GHz`() = assertEquals("6 GHz", bandOf(5955))

    @Test fun `intToIp orden little endian de Android`() {
        // DhcpInfo entrega la IP como entero little-endian: 192.168.1.1
        val value = 192 or (168 shl 8) or (1 shl 16) or (1 shl 24)
        assertEquals("192.168.1.1", intToIp(value))
    }

    @Test fun `calidad de senal se limita a 0-100`() {
        fun net(rssi: Int) = WifiNetwork("x", "aa", rssi, 2437, 6, "2.4 GHz", "WPA2", "", 20)
        assertEquals(100, net(-30).qualityPercent)
        assertEquals(50, net(-75).qualityPercent)
        assertEquals(0, net(-100).qualityPercent)
    }
}
