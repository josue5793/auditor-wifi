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
                )
            }.getOrNull()
        }.sortedByDescending { it.timestamp }
    }

    fun save(snapshot: AuditSnapshot) {
        val items = (listOf(snapshot) + load()).take(100)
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
            })
        }
        prefs.edit().putString("items", array.toString()).apply()
    }

    fun clear() = prefs.edit().remove("items").apply()
}
