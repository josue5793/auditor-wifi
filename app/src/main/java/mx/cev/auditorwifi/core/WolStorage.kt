package mx.cev.auditorwifi.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Equipos frecuentes de Wake-on-LAN (#52) en SharedPreferences con JSON,
 * mismo patrón que alias e historial.
 *
 * La MAC es un dato sensible de red: queda solo en el teléfono y su
 * protección en respaldos se cierra con el #22 antes de la 1.0.
 */
class WolStorage(context: Context) {
    private val prefs = context.getSharedPreferences("wol_devices", Context.MODE_PRIVATE)

    fun load(): List<WolDevice> {
        val raw = prefs.getString("items", "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                val mac = WakeOnLanLogic.normalizeMac(o.optString("mac")) ?: return@runCatching null
                WolDevice(
                    name = o.optString("name").ifBlank { "Equipo $mac" },
                    mac = mac,
                    ip = o.optString("ip"),
                    broadcast = o.optString("broadcast"),
                )
            }.getOrNull()
        }
    }

    fun save(devices: List<WolDevice>) {
        val array = JSONArray()
        devices.forEach { device ->
            array.put(JSONObject().apply {
                put("name", device.name)
                put("mac", device.mac)
                put("ip", device.ip)
                put("broadcast", device.broadcast)
            })
        }
        prefs.edit().putString("items", array.toString()).apply()
    }

    /** El aviso de requisitos se muestra antes del primer envío (#54). */
    var requirementsSeen: Boolean
        get() = prefs.getBoolean("requirements_seen", false)
        set(value) = prefs.edit().putBoolean("requirements_seen", value).apply()
}
