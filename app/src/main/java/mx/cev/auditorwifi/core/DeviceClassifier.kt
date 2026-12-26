package mx.cev.auditorwifi.core

/** Tipo probable de un equipo de la red local (#45). */
enum class DeviceKind(val label: String) {
    PHONE("Teléfono"),
    PC_WINDOWS("PC Windows"),
    MAC("Mac"),
    DVR("DVR / cámara"),
    TV("TV / reproductor"),
    PRINTER("Impresora"),
    ROUTER("Router / puerta de enlace"),
    SERVER("Servidor / Linux"),
    UNKNOWN("Desconocido");

    companion object {
        fun fromNameOrLabel(value: String): DeviceKind? =
            entries.firstOrNull { it.name == value || it.label.equals(value, ignoreCase = true) }
    }
}

data class DeviceClassification(
    val kind: DeviceKind = DeviceKind.UNKNOWN,
    val confidencePercent: Int = 0,
    val signals: List<String> = emptyList(),
    val manual: Boolean = false,
) {
    val label: String
        get() = when {
            manual -> "${kind.label} (corregido a mano)"
            kind == DeviceKind.UNKNOWN -> "Desconocido: señales insuficientes"
            confidencePercent >= 90 -> "${kind.label}, $confidencePercent % de confianza"
            else -> "Probable ${kind.label.lowercase()}, $confidencePercent % de confianza"
        }
}

/** Señales observables sin root que alimentan el clasificador (#45). */
data class DeviceSignals(
    val vendor: String = "",
    val hostname: String = "",
    val factoryName: String = "",
    val services: List<String> = emptyList(),
    val openPorts: List<Int> = emptyList(),
    val mac: String = "",
    val isGateway: Boolean = false,
    val isSelf: Boolean = false,
    val ttl: Int? = null,
)

/**
 * Clasificación por puntaje con evidencia visible. Nunca afirma certeza
 * absoluta: si ninguna señal basta, el resultado es Desconocido.
 */
object DeviceClassifier {
    fun classify(signals: DeviceSignals, manualKind: DeviceKind? = null): DeviceClassification {
        if (manualKind != null && manualKind != DeviceKind.UNKNOWN) {
            return DeviceClassification(manualKind, 100, listOf("Tipo corregido manualmente"), manual = true)
        }
        if (signals.isSelf) {
            return DeviceClassification(DeviceKind.PHONE, 100, listOf("Es este teléfono"))
        }
        if (signals.isGateway) {
            return DeviceClassification(DeviceKind.ROUTER, 95, listOf("Es la puerta de enlace de la red"))
        }

        val scores = mutableMapOf<DeviceKind, Int>()
        val evidence = mutableMapOf<DeviceKind, MutableList<String>>()
        fun add(kind: DeviceKind, points: Int, signal: String) {
            scores[kind] = (scores[kind] ?: 0) + points
            evidence.getOrPut(kind) { mutableListOf() } += signal
        }

        val randomizedMac = isRandomizedMac(signals.mac)
        val vendor = if (randomizedMac) "" else signals.vendor.lowercase()
        when {
            vendor.contains("hikvision") || vendor.contains("dahua") ->
                add(DeviceKind.DVR, 40, "Fabricante de videovigilancia: ${signals.vendor}")
            vendor.contains("epson") || vendor.contains("brother") ->
                add(DeviceKind.PRINTER, 40, "Fabricante de impresoras: ${signals.vendor}")
            vendor.contains("hp") -> {
                add(DeviceKind.PRINTER, 18, "Fabricante HP (impresora o PC)")
                add(DeviceKind.PC_WINDOWS, 12, "Fabricante HP (impresora o PC)")
            }
            vendor.contains("samsung") || vendor.contains("xiaomi") || vendor.contains("motorola") -> {
                add(DeviceKind.PHONE, 30, "Fabricante de teléfonos: ${signals.vendor}")
                add(DeviceKind.TV, 8, "También fabrica televisores: ${signals.vendor}")
            }
            vendor.contains("apple") -> {
                add(DeviceKind.PHONE, 16, "Fabricante Apple (iPhone o Mac)")
                add(DeviceKind.MAC, 16, "Fabricante Apple (iPhone o Mac)")
            }
            vendor.contains("dell") || vendor.contains("lenovo") || vendor.contains("intel") ||
                vendor.contains("asus") || vendor.contains("realtek") ->
                add(DeviceKind.PC_WINDOWS, 28, "Fabricante de computadoras: ${signals.vendor}")
            vendor.contains("tp-link") || vendor.contains("ubiquiti") || vendor.contains("cisco") ||
                vendor.contains("mikrotik") || vendor.contains("netgear") || vendor.contains("d-link") ||
                vendor.contains("linksys") || vendor.contains("huawei") || vendor.contains("zte") ->
                add(DeviceKind.ROUTER, 28, "Fabricante de equipos de red: ${signals.vendor}")
            vendor.contains("sony") || vendor.contains("lg") ->
                add(DeviceKind.TV, 24, "Fabricante de televisores: ${signals.vendor}")
            vendor.contains("google") || vendor.contains("amazon") -> {
                add(DeviceKind.TV, 18, "Fabricante de reproductores/TV: ${signals.vendor}")
                add(DeviceKind.PHONE, 8, "También fabrica teléfonos: ${signals.vendor}")
            }
            vendor.contains("espressif") ->
                add(DeviceKind.UNKNOWN, 5, "Módulo IoT Espressif (ESP32/ESP8266)")
        }

        val name = "${signals.factoryName} ${signals.hostname}".lowercase()
        when {
            listOf("iphone", "galaxy", "redmi", "pixel", "moto-", "motorola", "android").any { it in name } ->
                add(DeviceKind.PHONE, 45, "Nombre de teléfono: ${signals.factoryName.ifBlank { signals.hostname }}")
            listOf("macbook", "imac", "mac-mini", "macmini").any { it in name } ->
                add(DeviceKind.MAC, 50, "Nombre de Mac: ${signals.factoryName.ifBlank { signals.hostname }}")
            listOf("desktop-", "laptop", "pc-", "informatica", "laboratorio").any { it in name } ->
                add(DeviceKind.PC_WINDOWS, 40, "Nombre de computadora: ${signals.factoryName.ifBlank { signals.hostname }}")
            listOf("dvr", "nvr", "hikvision", "dahua", "camera", "camara", "cámara").any { it in name } ->
                add(DeviceKind.DVR, 45, "Nombre de DVR/cámara: ${signals.factoryName.ifBlank { signals.hostname }}")
            listOf("chromecast", "roku", "bravia", "smart-tv", "smarttv", "-tv", " tv").any { it in name } ->
                add(DeviceKind.TV, 45, "Nombre de TV/reproductor: ${signals.factoryName.ifBlank { signals.hostname }}")
            listOf("printer", "impresora", "epson", "brother", "officejet", "laserjet").any { it in name } ->
                add(DeviceKind.PRINTER, 45, "Nombre de impresora: ${signals.factoryName.ifBlank { signals.hostname }}")
            listOf("router", "archer", "tp-link", "access-point", "punto de acceso").any { it in name } ->
                add(DeviceKind.ROUTER, 40, "Nombre de router/AP: ${signals.factoryName.ifBlank { signals.hostname }}")
            listOf("server", "servidor", "nas").any { it in name } ->
                add(DeviceKind.SERVER, 35, "Nombre de servidor: ${signals.factoryName.ifBlank { signals.hostname }}")
        }

        val services = signals.services.joinToString(" ").lowercase()
        if ("dvr" in services || "rtsp" in services) add(DeviceKind.DVR, 45, "Servicio de video/DVR anunciado")
        if ("impresora" in services || "_ipp" in services) add(DeviceKind.PRINTER, 45, "Servicio de impresión anunciado")
        if ("escritorio remoto" in services || "archivos windows" in services) {
            add(DeviceKind.PC_WINDOWS, 35, "Servicios Windows (SMB/RDP)")
        }
        if ("ssh" in services) {
            add(DeviceKind.SERVER, 25, "SSH abierto (Linux/servidor o Mac)")
            add(DeviceKind.MAC, 10, "SSH abierto (Linux/servidor o Mac)")
        }
        if ("iphone" in services || "_companion-link" in services) add(DeviceKind.PHONE, 35, "Servicio de iPhone anunciado")
        if ("airplay" in services) {
            add(DeviceKind.TV, 25, "AirPlay anunciado (TV o Apple TV)")
            add(DeviceKind.MAC, 12, "AirPlay anunciado (TV o Apple TV)")
        }
        if ("chromecast" in services || "_googlecast" in services) add(DeviceKind.TV, 40, "Chromecast anunciado")
        if ("_smb" in services) add(DeviceKind.PC_WINDOWS, 22, "Servicio SMB anunciado (Windows o NAS)")
        if ("_raop" in services) add(DeviceKind.TV, 18, "Audio AirPlay anunciado")
        if ("_printer" in services || "_pdl-datastream" in services) add(DeviceKind.PRINTER, 40, "Servicio de impresora anunciado")

        signals.openPorts.distinct().forEach { port ->
            when (port) {
                554, 8000, 37777 -> add(DeviceKind.DVR, 30, "Puerto $port abierto (video/DVR)")
                9100, 631, 515 -> add(DeviceKind.PRINTER, 35, "Puerto $port abierto (impresión)")
                445, 3389, 139 -> add(DeviceKind.PC_WINDOWS, 25, "Puerto $port abierto (Windows SMB/RDP)")
                22 -> add(DeviceKind.SERVER, 18, "Puerto 22 abierto (SSH)")
                548, 5900 -> add(DeviceKind.MAC, 25, "Puerto $port abierto (AFP/pantalla Mac)")
                62078 -> add(DeviceKind.PHONE, 35, "Puerto 62078 abierto (iPhone)")
                8008, 8009, 7000 -> add(DeviceKind.TV, 22, "Puerto $port abierto (reproductor/TV)")
            }
        }

        when (signals.ttl) {
            128 -> add(DeviceKind.PC_WINDOWS, 18, "TTL de respuesta 128 (típico de Windows)")
            64 -> {
                add(DeviceKind.PHONE, 7, "TTL 64 (Android/Linux/Mac)")
                add(DeviceKind.MAC, 7, "TTL 64 (Android/Linux/Mac)")
                add(DeviceKind.SERVER, 7, "TTL 64 (Android/Linux/Mac)")
            }
            255 -> {
                add(DeviceKind.ROUTER, 10, "TTL 255 (equipo de red)")
                add(DeviceKind.DVR, 8, "TTL 255 (equipo de red/DVR)")
            }
        }

        val ranked = scores.entries.filter { it.key != DeviceKind.UNKNOWN }.sortedByDescending { it.value }
        val top = ranked.firstOrNull()
        if (top == null || top.value < 25) {
            val notes = buildList {
                if (randomizedMac) add("MAC aleatoria: el fabricante no es confiable")
                addAll(evidence[DeviceKind.UNKNOWN].orEmpty())
                if (isEmpty()) add("Sin señales suficientes para clasificar")
            }
            return DeviceClassification(DeviceKind.UNKNOWN, top?.value?.coerceAtMost(24) ?: 0, notes)
        }
        val runnerUp = ranked.getOrNull(1)?.value ?: 0
        val marginPenalty = if (top.value - runnerUp < 10) 12 else 0
        val confidence = (42 + top.value / 2 - marginPenalty).coerceIn(35, 95)
        val notes = buildList {
            addAll(evidence[top.key].orEmpty().distinct())
            if (randomizedMac) add("MAC aleatoria: fabricante ignorado")
        }
        return DeviceClassification(top.key, confidence, notes)
    }

    /** Extrae el TTL de la salida del ping del sistema (`ttl=64` / `TTL=128`). */
    fun parsePingTtl(output: String): Int? =
        Regex("""(?i)ttl[= ]\s*(\d{1,3})""").find(output)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 1..255 }

    /** MAC localmente administrada (aleatoria): segundo dígito hex en 2, 6, A o E. */
    fun isRandomizedMac(mac: String): Boolean {
        val hex = mac.replace(":", "").replace("-", "").trim().uppercase()
        return hex.length >= 2 && hex[1] in charArrayOf('2', '6', 'A', 'E')
    }

    fun classify(device: LanDevice, manualKind: DeviceKind? = null): DeviceClassification = classify(
        DeviceSignals(
            vendor = device.vendor,
            hostname = device.hostname,
            factoryName = device.factoryName,
            services = device.services,
            openPorts = device.openPorts,
            mac = device.mac,
            isGateway = device.isGateway,
            isSelf = device.isSelf,
        ),
        manualKind ?: DeviceKind.fromNameOrLabel(device.manualType),
    )
}
