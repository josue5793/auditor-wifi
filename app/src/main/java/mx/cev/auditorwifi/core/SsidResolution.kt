package mx.cev.auditorwifi.core

/**
 * Identidad de la red conectada (#27).
 *
 * En Android 12+ el WifiInfo leído por consulta directa
 * (getNetworkCapabilities().transportInfo o wifiManager.connectionInfo)
 * puede venir redactado: SSID "<unknown ssid>" y BSSID 02:00:00:00:00:00,
 * aunque el permiso de ubicación precisa esté concedido. La ruta que sí
 * entrega SSID/BSSID es un NetworkCallback registrado con
 * FLAG_INCLUDE_LOCATION_INFO. Esta lógica pura elige la primera identidad
 * válida entre las fuentes disponibles y, si ninguna la trae, intenta un
 * respaldo inequívoco desde los resultados de escaneo.
 */
data class WifiIdentity(val ssid: String? = null, val bssid: String? = null)

fun cleanSsid(raw: String?): String? =
    raw?.trim()?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }

fun cleanBssid(raw: String?): String? =
    raw?.trim()?.takeIf {
        it.isNotBlank() && it != "02:00:00:00:00:00" && it != "00:00:00:00:00:00"
    }

/** Primera SSID válida y primer BSSID válido, en orden de preferencia. */
fun resolveIdentity(vararg candidates: WifiIdentity): WifiIdentity = WifiIdentity(
    ssid = candidates.firstNotNullOfOrNull { cleanSsid(it.ssid) },
    bssid = candidates.firstNotNullOfOrNull { cleanBssid(it.bssid) },
)

/**
 * Respaldo desde el escaneo cuando la conexión no entrega SSID/BSSID.
 * - Si se conoce el BSSID, manda la radio que coincida.
 * - Si no, solo se acepta cuando las radios compatibles (misma frecuencia
 *   y señal cercana a la de la conexión) comparten un único SSID visible;
 *   el BSSID solo se toma si hay una única radio candidata.
 */
fun scanFallbackIdentity(
    networks: List<WifiNetwork>,
    knownBssid: String?,
    frequency: Int,
    rssi: Int,
): WifiIdentity {
    val bssid = cleanBssid(knownBssid)
    if (bssid != null) {
        networks.firstOrNull { it.bssid.equals(bssid, ignoreCase = true) }?.let {
            return WifiIdentity(ssid = cleanSsid(it.ssid), bssid = cleanBssid(it.bssid))
        }
    }
    val candidates = networks.filter { net ->
        cleanSsid(net.ssid) != null && net.ssid != "(oculta)" &&
            (frequency <= 0 || net.frequency == frequency) &&
            (rssi <= -100 || kotlin.math.abs(net.rssi - rssi) <= 6)
    }
    val ssids = candidates.mapNotNull { cleanSsid(it.ssid) }.distinct()
    if (ssids.size != 1) return WifiIdentity()
    return WifiIdentity(
        ssid = ssids.single(),
        bssid = candidates.singleOrNull()?.let { cleanBssid(it.bssid) },
    )
}

enum class SsidHiddenReason { NONE, NO_PERMISSION, PERMISSION_GRANTED_BUT_REDACTED }

/** Distingue «sin permiso» de «permiso concedido pero Android redactó el SSID». */
fun ssidHiddenReason(hidden: Boolean, permissionGranted: Boolean): SsidHiddenReason = when {
    !hidden -> SsidHiddenReason.NONE
    permissionGranted -> SsidHiddenReason.PERMISSION_GRANTED_BUT_REDACTED
    else -> SsidHiddenReason.NO_PERMISSION
}
