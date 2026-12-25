package mx.cev.auditorwifi.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Equipo frecuente de Wake-on-LAN (#52).
 *
 * La MAC es un dato sensible de red: vive solo en el teléfono y su
 * protección en respaldos queda atada al cierre de privacidad #22.
 */
data class WolDevice(
    val name: String,
    val mac: String,
    val ip: String = "",
    val broadcast: String = "",
) {
    val id: String get() = mac.uppercase()
}

/** Estados de la vigilancia con ping tras enviar (#53). */
enum class WolWatchState(val label: String) {
    IDLE("Sin enviar"),
    SENDING("Enviando paquete mágico…"),
    WAITING("Esperando que responda…"),
    AWAKE("Ya respondió"),
    TIMEOUT("Sin respuesta tras 2 minutos"),
    SENT_NO_IP("Paquete enviado; sin IP guardada no se puede vigilar"),
    ERROR("No se pudo enviar"),
    CANCELLED("Vigilancia cancelada"),
}

/**
 * Lógica pura de Wake-on-LAN (#51): paquete mágico, MAC y broadcast.
 * Sin Android ni red, para probarla byte a byte en tests unitarios.
 */
object WakeOnLanLogic {
    const val PORT = 9
    const val SEND_TIMES = 3
    const val WATCH_TIMEOUT_MS = 120_000L
    const val GLOBAL_BROADCAST = "255.255.255.255"

    /**
     * Parsea una MAC en formato AA:BB:…, AA-BB-… o sin separadores.
     * Devuelve los 6 bytes o null si no es una MAC unicast válida
     * (rechaza vacía, ceros, broadcast y multicast).
     */
    fun parseMac(raw: String): ByteArray? {
        val clean = raw.trim().replace(":", "").replace("-", "").replace(".", "")
        if (clean.length != 12) return null
        val bytes = ByteArray(6)
        for (i in 0 until 6) {
            val value = clean.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            bytes[i] = value.toByte()
        }
        if (bytes.all { it == 0.toByte() }) return null
        if (bytes.all { it == 0xFF.toByte() }) return null
        if (bytes[0].toInt() and 1 == 1) return null // multicast, no es un equipo
        return bytes
    }

    fun isValidMac(raw: String): Boolean = parseMac(raw) != null

    /** MAC normalizada AA:BB:CC:DD:EE:FF, o null si no es válida. */
    fun normalizeMac(raw: String): String? =
        parseMac(raw)?.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }

    /**
     * Paquete mágico estándar: 6 bytes 0xFF + la MAC repetida 16 veces.
     * Null si la MAC no es válida.
     */
    fun magicPacket(rawMac: String): ByteArray? {
        val mac = parseMac(rawMac) ?: return null
        val packet = ByteArray(102)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (repeat in 0 until 16) {
            mac.copyInto(packet, destinationOffset = 6 + repeat * 6)
        }
        return packet
    }

    /** IPv4 válida en notación decimal, sin ceros a la izquierda ambiguos. */
    fun parseIpv4(raw: String): Long? {
        val parts = raw.trim().split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (part in parts) {
            if (part.isEmpty() || (part.length > 1 && part.startsWith("0"))) return null
            val octet = part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null
            value = (value shl 8) or octet.toLong()
        }
        return value
    }

    fun isValidIpv4(raw: String): Boolean = parseIpv4(raw) != null

    private fun longToIp(value: Long): String =
        listOf(24, 16, 8, 0).joinToString(".") { ((value ushr it) and 0xFF).toString() }

    /**
     * Broadcast dirigido de la subred de [ip] con prefijo [prefixLength]
     * (p. ej. 192.168.1.139/24 → 192.168.1.255). Null si la IP no es
     * válida o el prefijo está fuera de 1..30.
     */
    fun directedBroadcast(ip: String, prefixLength: Int): String? {
        val address = parseIpv4(ip) ?: return null
        if (prefixLength !in 1..30) return null
        val hostMask = (1L shl (32 - prefixLength)) - 1
        return longToIp(address or hostMask)
    }

    /** Broadcast dirigido desde IP y máscara decimal (255.255.255.0). */
    fun directedBroadcast(ip: String, netmask: String): String? {
        val address = parseIpv4(ip) ?: return null
        val mask = parseIpv4(netmask) ?: return null
        // La máscara debe ser contigua: unos y luego ceros.
        val inverted = mask.inv() and 0xFFFFFFFFL
        if (inverted and (inverted + 1) != 0L) return null
        if (mask == 0L || mask == 0xFFFFFFFFL) return null
        return longToIp(address or inverted)
    }

    /**
     * Destinos del paquete, en orden y sin repetir: broadcast propio del
     * equipo guardado, broadcast dirigido de la red actual y respaldo
     * global. Solo destinos IPv4 válidos.
     */
    fun targets(device: WolDevice, currentIp: String, prefixLength: Int): List<String> =
        listOfNotNull(
            device.broadcast.trim().takeIf { isValidIpv4(it) },
            directedBroadcast(currentIp, prefixLength),
            GLOBAL_BROADCAST,
        ).distinct()

    /**
     * Valida el alta/edición de un frecuente. Devuelve el equipo limpio
     * o un mensaje de error en español listo para mostrar.
     */
    fun validateDevice(
        name: String,
        mac: String,
        ip: String,
        broadcast: String,
    ): Pair<WolDevice?, String?> {
        val normalizedMac = normalizeMac(mac)
            ?: return null to "La MAC no es válida. Escríbela como AA:BB:CC:DD:EE:FF."
        val cleanIp = ip.trim()
        if (cleanIp.isNotEmpty() && !isValidIpv4(cleanIp)) {
            return null to "La IP no es válida. Déjala vacía si no la conoces; sin IP no habrá vigilancia con ping."
        }
        val cleanBroadcast = broadcast.trim()
        if (cleanBroadcast.isNotEmpty() && !isValidIpv4(cleanBroadcast)) {
            return null to "El broadcast no es válido. Déjalo vacío para usar el de la red actual."
        }
        val cleanName = name.trim().ifBlank { "Equipo $normalizedMac" }
        return WolDevice(cleanName, normalizedMac, cleanIp, cleanBroadcast) to null
    }

    /** Alta o actualización por MAC: la misma MAC no se duplica. */
    fun upsert(devices: List<WolDevice>, device: WolDevice): List<WolDevice> {
        val existing = devices.indexOfFirst { it.id == device.id }
        return if (existing >= 0) {
            devices.toMutableList().also { it[existing] = device }
        } else {
            devices + device
        }
    }

    fun remove(devices: List<WolDevice>, mac: String): List<WolDevice> =
        devices.filterNot { it.id == mac.uppercase() }

    /** Mensaje honesto de la vigilancia según estado y evidencia (#53). */
    fun watchMessage(
        state: WolWatchState,
        deviceName: String,
        elapsedSeconds: Long = 0,
        methodLabel: String = "",
        latencyMs: Long? = null,
    ): String = when (state) {
        WolWatchState.IDLE -> ""
        WolWatchState.SENDING -> "Enviando paquete mágico a $deviceName…"
        WolWatchState.WAITING ->
            "Paquete enviado a $deviceName. Esperando que responda al ping… ${elapsedSeconds} s de 120 s."
        WolWatchState.AWAKE ->
            "«$deviceName» ya respondió" +
                (latencyMs?.let { " en $it ms" } ?: "") +
                (if (methodLabel.isNotBlank()) " por $methodLabel" else "") +
                " tras ${elapsedSeconds} s. Ya despertó."
        WolWatchState.TIMEOUT ->
            "«$deviceName» no respondió en 2 minutos. Puede que Wake-on-LAN no esté activado " +
                "en BIOS/tarjeta, que esté por WiFi o que el inicio rápido de Windows lo impida. " +
                "Enviar el paquete no confirma nada."
        WolWatchState.SENT_NO_IP ->
            "Paquete enviado a $deviceName. Sin IP guardada no se puede vigilar con ping; " +
                "revisa el equipo en persona o agrega su IP."
        WolWatchState.ERROR -> "No se pudo enviar el paquete a $deviceName. Revisa que estés en la misma red local."
        WolWatchState.CANCELLED -> "Vigilancia de $deviceName cancelada. El paquete ya se había enviado."
    }
}

/**
 * Envío UDP del paquete mágico (#52): puerto 9, 3 veces a cada destino.
 * Devuelve a cuántos destinos salió; lanza si no salió a ninguno.
 */
class WakeOnLanSender {
    suspend fun send(device: WolDevice, targets: List<String>): Int = withContext(Dispatchers.IO) {
        val packet = WakeOnLanLogic.magicPacket(device.mac)
            ?: throw IllegalArgumentException("MAC no válida: ${device.mac}")
        var sent = 0
        var lastError: Exception? = null
        DatagramSocket().use { socket ->
            socket.broadcast = true
            for (target in targets) {
                try {
                    val address = InetAddress.getByName(target)
                    repeat(WakeOnLanLogic.SEND_TIMES) {
                        socket.send(
                            DatagramPacket(packet, packet.size, address, WakeOnLanLogic.PORT)
                        )
                        delay(120)
                    }
                    sent++
                } catch (e: Exception) {
                    lastError = e
                }
            }
        }
        if (sent == 0) throw lastError ?: IllegalStateException("Sin destinos de broadcast")
        sent
    }
}
