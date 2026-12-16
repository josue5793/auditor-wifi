package mx.cev.auditorwifi.core

object Diagnosis {
    fun evaluate(
        info: ConnectionInfo,
        networks: List<WifiNetwork>,
        probe: ProbeResult?,
        devices: List<LanDevice>,
    ): Pair<Int, List<Finding>> {
        val findings = mutableListOf<Finding>()
        var score = 100

        if (info.ssid == "Sin conexión") {
            findings += Finding(Severity.BAD, "Sin conexión wifi", "El teléfono no está conectado a una red wifi.", "Conéctate a la red que vas a auditar y repite el diagnóstico.")
            return 0 to findings
        }

        when {
            info.rssi >= -55 -> findings += Finding(Severity.OK, "Señal excelente", "${info.ssid} llega con ${info.rssi} dBm.")
            info.rssi >= -67 -> findings += Finding(Severity.OK, "Señal buena", "${info.ssid} llega con ${info.rssi} dBm, suficiente para uso normal.")
            info.rssi >= -75 -> { score -= 15; findings += Finding(Severity.WARN, "Señal débil", "${info.ssid} llega con ${info.rssi} dBm.", "Acerca el AP, revisa obstáculos o agrega un punto de acceso.") }
            else -> { score -= 30; findings += Finding(Severity.BAD, "Señal muy débil", "${info.ssid} llega con ${info.rssi} dBm.", "Reubica el AP o instala uno adicional; a esta intensidad habrá cortes.") }
        }

        val current = networks.firstOrNull { it.bssid.equals(info.bssid, true) }
        if (current != null) {
            val band = current.band
            val scores = channelScores(networks, band)
            val best = scores.minByOrNull { it.value }
            val mine = scores[current.channel] ?: scores.entries.minByOrNull { kotlin.math.abs(it.key - current.channel) }?.value ?: 0
            if (best != null && mine > best.value + 40 && best.key != current.channel) {
                score -= 15
                findings += Finding(
                    Severity.WARN,
                    "Canal saturado en $band",
                    "Estás en el canal ${current.channel} con mucha competencia; el canal ${best.key} está más libre.",
                    "Fija el AP en el canal ${best.key} en vez de dejarlo en automático.",
                )
            } else {
                findings += Finding(Severity.OK, "Canal razonable", "El canal ${current.channel} de $band no muestra saturación grave.")
            }
            if (band == "2.4 GHz" && current.channel !in listOf(1, 6, 11)) {
                score -= 10
                findings += Finding(Severity.WARN, "Canal 2.4 GHz solapado", "El canal ${current.channel} se solapa con los canales vecinos.", "Usa solo 1, 6 u 11 en 2.4 GHz, con ancho de 20 MHz.")
            }
            if (band == "2.4 GHz" && current.channelWidthMhz > 20) {
                score -= 5
                findings += Finding(Severity.WARN, "Ancho de canal excesivo en 2.4 GHz", "El AP usa ${current.channelWidthMhz} MHz en una banda congestionada.", "Déjalo en 20 MHz para reducir interferencia.")
            }
        }

        probe?.let { p ->
            p.gatewayLatencyMs?.let { ms ->
                when {
                    ms <= 10 -> findings += Finding(Severity.OK, "Puerta de enlace rápida", "Latencia local de $ms ms.")
                    ms <= 50 -> { score -= 5; findings += Finding(Severity.WARN, "Latencia local alta", "La puerta de enlace responde en $ms ms.", "Revisa señal, saturación del AP y cableado.") }
                    else -> { score -= 15; findings += Finding(Severity.BAD, "Latencia local muy alta", "La puerta de enlace responde en $ms ms.", "El problema está dentro de la red local, antes de salir a internet.") }
                }
            }
            p.internetLatencyMs?.let { ms ->
                if (ms > 120) { score -= 10; findings += Finding(Severity.WARN, "Latencia a internet alta", "Respuesta de $ms ms.", "Compara por cable y revisa la línea del proveedor.") }
                else findings += Finding(Severity.OK, "Latencia a internet normal", "Respuesta de $ms ms.")
            }
            p.packetLossPercent?.let { loss ->
                if (loss > 0) { score -= loss / 2; findings += Finding(Severity.BAD, "Pérdida de paquetes", "Se perdió $loss % de las pruebas.", "Revisa interferencia, señal y estabilidad de la línea.") }
            }
            p.downloadMbps?.let { mbps ->
                findings += Finding(
                    if (mbps >= 25) Severity.OK else Severity.WARN,
                    "Velocidad de bajada medida",
                    "%.1f Mbps en la prueba.".format(mbps),
                    if (mbps < 25) "Compara contra lo contratado y prueba por cable para aislar el wifi." else "",
                )
                if (mbps < 10) score -= 15 else if (mbps < 25) score -= 5
            }
            p.dnsLatencyMs?.let { ms ->
                if (ms > 300) { score -= 5; findings += Finding(Severity.WARN, "DNS lento", "Resolver un nombre tardó $ms ms.", "Prueba DNS 1.1.1.1 u 8.8.8.8 en el router.") }
            }
        }

        val privateGateway = info.gateway.startsWith("192.168.") || info.gateway.startsWith("10.") ||
            Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(info.gateway)
        if (privateGateway && devices.count { it.vendor == "TP-Link" } >= 2) {
            findings += Finding(
                Severity.INFO,
                "Posible doble NAT o varios routers en cascada",
                "Se detectaron varios equipos de red en la LAN y la puerta de enlace es privada.",
                "Deja un solo equipo como router y los demás como puntos de acceso.",
            )
        }

        findings += securityFindings(networks, info)
        return score.coerceIn(0, 100) to findings
    }

    fun securityFindings(networks: List<WifiNetwork>, info: ConnectionInfo): List<Finding> {
        val out = mutableListOf<Finding>()
        val current = networks.firstOrNull { it.bssid.equals(info.bssid, true) }
        if (current != null) {
            when (current.security) {
                "Abierta" -> out += Finding(Severity.BAD, "Red abierta", "${current.ssid} no tiene contraseña.", "Activa WPA2 o WPA3 con clave fuerte.")
                "WEP" -> out += Finding(Severity.BAD, "Cifrado WEP obsoleto", "WEP se rompe en minutos.", "Cambia a WPA2-AES o WPA3.")
                "WPA" -> out += Finding(Severity.WARN, "Cifrado WPA antiguo", "WPA ya no es suficiente.", "Actualiza a WPA2-AES o WPA3.")
                else -> out += Finding(Severity.OK, "Cifrado correcto", "${current.ssid} usa ${current.security}.")
            }
            if (current.capabilities.contains("WPS", true)) {
                out += Finding(Severity.WARN, "WPS activado", "WPS facilita ataques de fuerza bruta al PIN.", "Desactiva WPS en el AP.")
            }
            val defaultNames = listOf("TP-LINK", "TELMEX", "IZZI", "TOTALPLAY", "MEGACABLE", "INFINITUM", "ARRIS", "HUAWEI")
            if (defaultNames.any { current.ssid.uppercase().startsWith(it) }) {
                out += Finding(Severity.WARN, "Nombre de red por defecto", "El SSID ${current.ssid} sugiere clave y configuración de fábrica.", "Cambia SSID y contraseña del wifi y de administración.")
            }
        }
        val twins = networks.groupBy { it.ssid }.filter { (ssid, list) -> ssid != "(oculta)" && list.map { it.bssid }.distinct().size > 1 }
        twins.forEach { (ssid, list) ->
            out += Finding(
                Severity.INFO,
                "Red con varios AP: $ssid",
                "Se ven ${list.size} radios con el mismo nombre. Es normal en redes con varios AP; verifica que todos sean tuyos.",
                "Compara los BSSID contra tu inventario.",
            )
        }
        val open = networks.filter { it.security == "Abierta" && it.ssid != "(oculta)" }
        if (open.isNotEmpty()) {
            out += Finding(Severity.INFO, "Redes abiertas cercanas", open.joinToString(", ") { it.ssid }, "No te conectes a redes abiertas desconocidas.")
        }
        return out
    }
}
