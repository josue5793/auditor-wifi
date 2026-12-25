package mx.cev.auditorwifi.core

/**
 * Paquete DNS por UDP (#47): constructor de consulta A y parser de
 * respuesta como lógica pura, sin Android ni librerías nuevas.
 * Se mide el DNS que usa la red: sin DoH/DoT ni VPN.
 */
object DnsPacket {
    const val TYPE_A = 1
    const val CLASS_IN = 1

    /** Consulta registro A con el ID de transacción dado. */
    fun buildQuery(domain: String, id: Int): ByteArray {
        val labels = domain.trim().trimEnd('.').split('.').filter { it.isNotEmpty() }
        require(labels.isNotEmpty()) { "Dominio vacío" }
        require(labels.all { it.length in 1..63 }) { "Etiqueta DNS inválida en $domain" }
        val size = 12 + labels.sumOf { it.length + 1 } + 1 + 4
        val out = ByteArray(size)
        out[0] = (id ushr 8).toByte()
        out[1] = id.toByte()
        out[2] = 0x01 // RD: recursión deseada
        out[3] = 0x00
        out[4] = 0x00; out[5] = 0x01 // QDCOUNT = 1
        var pos = 12
        for (label in labels) {
            out[pos++] = label.length.toByte()
            for (c in label) out[pos++] = c.code.toByte()
        }
        out[pos++] = 0
        out[pos++] = 0; out[pos++] = TYPE_A.toByte()
        out[pos++] = 0; out[pos] = CLASS_IN.toByte()
        return out
    }

    sealed interface ParseResult {
        data class Ok(val answers: List<String>, val rcode: Int) : ParseResult
        data class Error(val reason: String) : ParseResult
    }

    /**
     * Parsea una respuesta validando el ID de transacción. Nunca lanza:
     * truncada, ID distinto, error del servidor o corrupta devuelven Error.
     */
    fun parseResponse(bytes: ByteArray, length: Int, expectedId: Int): ParseResult {
        if (length < 12 || length > bytes.size) return ParseResult.Error("respuesta truncada")
        val id = u16(bytes, 0)
        if (id != (expectedId and 0xFFFF)) return ParseResult.Error("ID de transacción distinto")
        val flags = u16(bytes, 2)
        if (flags and 0x8000 == 0) return ParseResult.Error("no es una respuesta DNS")
        if (flags and 0x0200 != 0) return ParseResult.Error("respuesta truncada (TC); se necesitaría TCP")
        val rcode = flags and 0x000F
        if (rcode != 0) return ParseResult.Error("error del servidor DNS (código $rcode)")
        val qd = u16(bytes, 4)
        val an = u16(bytes, 6)
        var pos = 12
        repeat(qd) {
            pos = skipName(bytes, length, pos) ?: return ParseResult.Error("pregunta corrupta")
            if (pos + 4 > length) return ParseResult.Error("pregunta truncada")
            pos += 4
        }
        val answers = mutableListOf<String>()
        repeat(an) {
            pos = skipName(bytes, length, pos) ?: return ParseResult.Error("respuesta corrupta")
            if (pos + 10 > length) return ParseResult.Error("respuesta truncada")
            val type = u16(bytes, pos)
            val rdLength = u16(bytes, pos + 8)
            pos += 10
            if (pos + rdLength > length) return ParseResult.Error("datos truncados")
            if (type == TYPE_A && rdLength == 4) {
                answers += (0..3).joinToString(".") { (bytes[pos + it].toInt() and 0xFF).toString() }
            }
            pos += rdLength
        }
        if (answers.isEmpty()) return ParseResult.Error("sin registros A en la respuesta")
        return ParseResult.Ok(answers, rcode)
    }

    private fun u16(bytes: ByteArray, pos: Int): Int =
        ((bytes[pos].toInt() and 0xFF) shl 8) or (bytes[pos + 1].toInt() and 0xFF)

    /** Salta un nombre DNS, siguiendo punteros de compresión solo para medir. */
    private fun skipName(bytes: ByteArray, length: Int, start: Int): Int? {
        var pos = start
        var jumps = 0
        while (true) {
            if (pos >= length) return null
            val len = bytes[pos].toInt() and 0xFF
            when {
                len == 0 -> return pos + 1
                len and 0xC0 == 0xC0 -> {
                    if (pos + 1 >= length) return null
                    // El puntero ocupa 2 bytes en el paquete actual.
                    if (jumps == 0) return pos + 2
                    return pos + 2
                }
                len and 0xC0 != 0 -> return null
                else -> {
                    pos += 1 + len
                    if (pos > length) return null
                }
            }
            if (++jumps > 20) return null
        }
    }
}
