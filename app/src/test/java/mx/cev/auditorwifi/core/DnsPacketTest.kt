package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsPacketTest {

    @Test
    fun `constructor de consulta A con ID y etiquetas`() {
        val query = DnsPacket.buildQuery("www.google.com", 0x1234)
        assertEquals(0x12, query[0].toInt() and 0xFF)
        assertEquals(0x34, query[1].toInt() and 0xFF)
        assertEquals(1, query[5].toInt()) // QDCOUNT
        assertEquals(3, query[12].toInt()) // "www"
        assertEquals('w'.code, query[13].toInt())
        // QTYPE A, QCLASS IN al final
        assertEquals(1, query[query.size - 3].toInt())
        assertEquals(1, query[query.size - 1].toInt())
    }

    private fun response(id: Int, answers: List<String>, flags: Int = 0x8180): ByteArray {
        val query = DnsPacket.buildQuery("www.google.com", id)
        val header = ByteArray(12)
        header[0] = (id ushr 8).toByte(); header[1] = id.toByte()
        header[2] = (flags ushr 8).toByte(); header[3] = flags.toByte()
        header[5] = 1 // QDCOUNT
        header[7] = answers.size.toByte() // ANCOUNT
        val question = query.copyOfRange(12, query.size)
        val answerBytes = answers.flatMap { ip ->
            val parts = ip.split('.').map { it.toInt().toByte() }
            listOf(0xC0.toByte(), 0x0C, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4) + parts
        }.toByteArray()
        return header + question + answerBytes
    }

    @Test
    fun `parser de respuesta valida con puntero de compresion`() {
        val bytes = response(0x1234, listOf("142.250.80.4", "142.250.80.5"))
        val parsed = DnsPacket.parseResponse(bytes, bytes.size, 0x1234)
        assertTrue(parsed is DnsPacket.ParseResult.Ok)
        assertEquals(listOf("142.250.80.4", "142.250.80.5"), (parsed as DnsPacket.ParseResult.Ok).answers)
    }

    @Test
    fun `ID distinto se rechaza`() {
        val bytes = response(0x1234, listOf("1.2.3.4"))
        assertTrue(DnsPacket.parseResponse(bytes, bytes.size, 0x9999) is DnsPacket.ParseResult.Error)
    }

    @Test
    fun `respuesta truncada no crashea`() {
        val bytes = response(0x1234, listOf("1.2.3.4"))
        assertTrue(DnsPacket.parseResponse(bytes, 10, 0x1234) is DnsPacket.ParseResult.Error)
        assertTrue(DnsPacket.parseResponse(bytes, bytes.size - 2, 0x1234) is DnsPacket.ParseResult.Error)
        assertTrue(DnsPacket.parseResponse(ByteArray(0), 0, 0x1234) is DnsPacket.ParseResult.Error)
    }

    @Test
    fun `error del servidor se reporta`() {
        val bytes = response(0x1234, emptyList(), flags = 0x8183) // NXDOMAIN
        val parsed = DnsPacket.parseResponse(bytes, bytes.size, 0x1234)
        assertTrue(parsed is DnsPacket.ParseResult.Error)
        assertTrue((parsed as DnsPacket.ParseResult.Error).reason.contains("código 3"))
    }

    @Test
    fun `paquete corrupto no crashea`() {
        val garbage = ByteArray(64) { (it * 37 % 256).toByte() }
        garbage[0] = 0x12; garbage[1] = 0x34
        garbage[2] = 0x81.toByte(); garbage[3] = 0x80.toByte()
        DnsPacket.parseResponse(garbage, garbage.size, 0x1234) // no debe lanzar
    }
}
