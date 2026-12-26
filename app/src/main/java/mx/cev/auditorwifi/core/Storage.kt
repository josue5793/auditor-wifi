package mx.cev.auditorwifi.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class AuditStorage(context: Context) {
    private val prefs = context.getSharedPreferences("audits", Context.MODE_PRIVATE)

    fun load(): List<AuditSnapshot> {
        val raw = prefs.getString("items", "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                val findingsArray = o.optJSONArray("findings") ?: JSONArray()
                AuditSnapshot(
                    id = o.optLong("id"),
                    timestamp = o.optLong("timestamp"),
                    ssid = o.optString("ssid"),
                    score = o.optInt("score"),
                    summary = o.optString("summary"),
                    findings = (0 until findingsArray.length()).map { j ->
                        val f = findingsArray.getJSONObject(j)
                        Finding(
                            severity = runCatching { Severity.valueOf(f.optString("severity")) }.getOrDefault(Severity.INFO),
                            title = f.optString("title"),
                            detail = f.optString("detail"),
                            recommendation = f.optString("recommendation"),
                        )
                    },
                    networksCount = o.optInt("networks"),
                    devicesCount = o.optInt("devices"),
                    // Métricas de comparación (#15): ausentes en auditorías
                    // de versiones anteriores, quedan null («sin dato»).
                    rssiDbm = if (o.has("rssi")) o.optInt("rssi") else null,
                    channel = if (o.has("channel")) o.optInt("channel") else null,
                    band = if (o.has("band")) o.optString("band") else null,
                    security = if (o.has("security")) o.optString("security") else null,
                    linkSpeedMbps = if (o.has("linkSpeed")) o.optInt("linkSpeed") else null,
                    neighborNetworks = if (o.has("neighbors")) o.optInt("neighbors") else null,
                    interferingNetworks = if (o.has("interfering")) o.optInt("interfering") else null,
                    gatewayLatencyMs = if (o.has("gatewayLatency")) o.optLong("gatewayLatency") else null,
                    internetLatencyMs = if (o.has("internetLatency")) o.optLong("internetLatency") else null,
                    packetLossPercent = if (o.has("packetLoss")) o.optInt("packetLoss") else null,
                    jitterMs = if (o.has("jitter")) o.optLong("jitter") else null,
                    downloadMbps = if (o.has("download")) o.optDouble("download") else null,
                    uploadMbps = if (o.has("upload")) o.optDouble("upload") else null,
                    securityIssues = if (o.has("securityIssues")) o.optInt("securityIssues") else null,
                    changeNote = o.optString("changeNote"),
                )
            }.getOrNull()
        }.sortedByDescending { it.timestamp }
    }

    fun save(snapshot: AuditSnapshot) {
        writeAll((listOf(snapshot) + load()).take(100))
    }

    /** Guarda la nota del cambio realizado en la auditoría «después» (#15). */
    fun updateChangeNote(id: Long, note: String) {
        writeAll(load().map { if (it.id == id) it.copy(changeNote = note.trim()) else it })
    }

    private fun writeAll(items: List<AuditSnapshot>) {
        val array = JSONArray()
        items.forEach { item ->
            val findings = JSONArray()
            item.findings.forEach { f ->
                findings.put(JSONObject().apply {
                    put("severity", f.severity.name)
                    put("title", f.title)
                    put("detail", f.detail)
                    put("recommendation", f.recommendation)
                })
            }
            array.put(JSONObject().apply {
                put("id", item.id)
                put("timestamp", item.timestamp)
                put("ssid", item.ssid)
                put("score", item.score)
                put("summary", item.summary)
                put("findings", findings)
                put("networks", item.networksCount)
                put("devices", item.devicesCount)
                item.rssiDbm?.let { put("rssi", it) }
                item.channel?.let { put("channel", it) }
                item.band?.let { put("band", it) }
                item.security?.let { put("security", it) }
                item.linkSpeedMbps?.let { put("linkSpeed", it) }
                item.neighborNetworks?.let { put("neighbors", it) }
                item.interferingNetworks?.let { put("interfering", it) }
                item.gatewayLatencyMs?.let { put("gatewayLatency", it) }
                item.internetLatencyMs?.let { put("internetLatency", it) }
                item.packetLossPercent?.let { put("packetLoss", it) }
                item.jitterMs?.let { put("jitter", it) }
                item.downloadMbps?.let { put("download", it) }
                item.uploadMbps?.let { put("upload", it) }
                item.securityIssues?.let { put("securityIssues", it) }
                if (item.changeNote.isNotBlank()) put("changeNote", item.changeNote)
            })
        }
        prefs.edit().putString("items", array.toString()).apply()
    }

    fun clear() = prefs.edit().remove("items").apply()
}

/**
 * Persistencia local de alias personalizados para dispositivos de la red LAN,
 * indexados por dirección MAC normalizada con respaldo por dirección IP
 * cuando Android 10+ restringe el acceso a la MAC real.
 */
class DeviceAliasStorage(context: Context) {
    private val prefs = context.getSharedPreferences("device_aliases", Context.MODE_PRIVATE)

    private fun normalizeMac(mac: String): String = mac.trim().uppercase()

    private fun isValidMac(mac: String): Boolean {
        val normalized = normalizeMac(mac)
        return normalized.isNotEmpty() &&
            normalized != "00:00:00:00:00:00" &&
            normalized != "02:00:00:00:00:00"
    }

    private fun keyFor(mac: String, ip: String): String =
        if (isValidMac(mac)) "mac:${normalizeMac(mac)}" else "ip:${ip.trim()}"

    /**
     * Obtiene el alias guardado buscando primero por MAC válida y luego por IP.
     * Devuelve cadena vacía si no existe alias registrado.
     */
    fun getAlias(mac: String, ip: String): String {
        if (isValidMac(mac)) {
            val byMac = prefs.getString("mac:${normalizeMac(mac)}", null)
            if (!byMac.isNullOrBlank()) return byMac
        }
        val cleanIp = ip.trim()
        if (cleanIp.isNotEmpty()) {
            val byIp = prefs.getString("ip:$cleanIp", null)
            if (!byIp.isNullOrBlank()) return byIp
        }
        return ""
    }

    /**
     * Guarda un alias limpio para el dispositivo o lo elimina si el alias está vacío
     * (incluyendo el respaldo por IP cuando corresponda).
     */
    fun setAlias(mac: String, ip: String, alias: String) {
        val cleanAlias = alias.trim()
        val key = keyFor(mac, ip)
        val cleanIp = ip.trim()
        val ipKey = if (cleanIp.isNotEmpty()) "ip:$cleanIp" else null
        val editor = prefs.edit()
        if (cleanAlias.isEmpty()) {
            editor.remove(key)
            if (ipKey != null && ipKey != key) {
                editor.remove(ipKey)
            }
        } else {
            editor.putString(key, cleanAlias)
        }
        editor.apply()
    }

    /** Tipo corregido a mano (#45), por MAC con respaldo por IP. */
    fun getManualType(mac: String, ip: String): String {
        if (isValidMac(mac)) {
            prefs.getString("type:mac:${normalizeMac(mac)}", null)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        val cleanIp = ip.trim()
        if (cleanIp.isNotEmpty()) {
            prefs.getString("type:ip:$cleanIp", null)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return ""
    }

    /** Guarda el tipo manual o lo limpia si [kindName] está vacío (vuelve a automático). */
    fun setManualType(mac: String, ip: String, kindName: String) {
        val editor = prefs.edit()
        val macKey = if (isValidMac(mac)) "type:mac:${normalizeMac(mac)}" else null
        val ipKey = ip.trim().takeIf { it.isNotEmpty() }?.let { "type:ip:$it" }
        if (kindName.isBlank()) {
            macKey?.let { editor.remove(it) }
            ipKey?.let { editor.remove(it) }
        } else {
            val key = macKey ?: ipKey
            if (key != null) editor.putString(key, kindName)
        }
        editor.apply()
    }

    /**
     * Devuelve todos los alias persistidos con sus claves internas.
     */
    fun loadAll(): Map<String, String> =
        prefs.all.mapNotNull { (k, v) ->
            val value = v as? String
            if (!value.isNullOrBlank()) k to value else null
        }.toMap()

    /**
     * Elimina todos los alias almacenados.
     */
    fun clear() = prefs.edit().clear().apply()
}
