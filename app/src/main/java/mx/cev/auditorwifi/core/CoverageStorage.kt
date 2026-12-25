package mx.cev.auditorwifi.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Historial local de recorridos de cobertura (#16). Todo queda en el
 * teléfono: funciona sin internet y no se sube a ningún servidor.
 */
class CoverageStorage(context: Context) {
    private val prefs = context.getSharedPreferences("coverage_walks", Context.MODE_PRIVATE)

    fun load(): List<CoverageWalk> {
        val raw = prefs.getString("items", "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            runCatching { walkFromJson(array.getJSONObject(i)) }.getOrNull()
        }.sortedByDescending { it.timestamp }
    }

    fun save(walk: CoverageWalk) {
        val items = (listOf(walk) + load()).take(100)
        val array = JSONArray()
        items.forEach { array.put(walkToJson(it)) }
        prefs.edit().putString("items", array.toString()).apply()
    }

    fun clear() = prefs.edit().remove("items").apply()

    /**
     * Borrador incremental del recorrido en curso (#9): se guarda en cada
     * muestra/zona para restaurarlo si Android mata el proceso.
     */
    fun saveDraft(draft: CoverageDraft) {
        val walk = CoverageWalk(
            id = draft.startedAt,
            timestamp = draft.startedAt,
            ssid = draft.ssid,
            zones = draft.zones,
            roamingEvents = draft.roamingEvents,
        )
        val json = walkToJson(walk).apply {
            put("draft", true)
            put("running", draft.running)
            put("zoneName", draft.zoneName)
            put("startedAt", draft.startedAt)
            put("currentSamples", JSONArray().apply {
                draft.currentSamples.forEach { put(sampleToJson(it)) }
            })
        }
        prefs.edit().putString("draft", json.toString()).apply()
    }

    fun loadDraft(): CoverageDraft? {
        val raw = prefs.getString("draft", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val walk = walkFromJson(o)
            val current = o.optJSONArray("currentSamples") ?: JSONArray()
            CoverageDraft(
                ssid = walk.ssid,
                zoneName = o.optString("zoneName", "Zona 1"),
                zones = walk.zones,
                currentSamples = (0 until current.length()).map { sampleFromJson(current.getJSONObject(it)) },
                roamingEvents = walk.roamingEvents,
                running = o.optBoolean("running"),
                startedAt = o.optLong("startedAt", walk.timestamp),
            )
        }.getOrNull()
    }

    fun clearDraft() = prefs.edit().remove("draft").apply()

    private fun walkToJson(walk: CoverageWalk): JSONObject = JSONObject().apply {
        put("id", walk.id)
        put("timestamp", walk.timestamp)
        put("ssid", walk.ssid)
        put("zones", JSONArray().apply {
            walk.zones.forEach { zone ->
                put(JSONObject().apply {
                    put("name", zone.name)
                    put("samples", JSONArray().apply {
                        zone.samples.forEach { sample -> put(sampleToJson(sample)) }
                    })
                })
            }
        })
        put("roaming", JSONArray().apply {
            walk.roamingEvents.forEach { event ->
                put(JSONObject().apply {
                    put("timestamp", event.timestamp)
                    put("zone", event.zoneName)
                    put("from", event.fromBssid)
                    put("to", event.toBssid)
                    put("ssid", event.ssid)
                })
            }
        })
    }

    private fun sampleToJson(sample: CoverageSample): JSONObject = JSONObject().apply {
        put("timestamp", sample.timestamp)
        put("connected", sample.connected)
        sample.rssi?.let { put("rssi", it) }
        put("ssid", sample.ssid)
        put("bssid", sample.bssid)
        put("band", sample.band)
        put("channel", sample.channel)
        put("linkSpeed", sample.linkSpeedMbps)
        sample.gatewayLatencyMs?.let { put("latency", it) }
    }

    private fun walkFromJson(o: JSONObject): CoverageWalk {
        val zonesArray = o.optJSONArray("zones") ?: JSONArray()
        val zones = (0 until zonesArray.length()).map { i ->
            val z = zonesArray.getJSONObject(i)
            val samplesArray = z.optJSONArray("samples") ?: JSONArray()
            CoverageZone(
                name = z.optString("name", "Zona ${i + 1}"),
                samples = (0 until samplesArray.length()).map { j ->
                    sampleFromJson(samplesArray.getJSONObject(j))
                },
            )
        }
        val roamingArray = o.optJSONArray("roaming") ?: JSONArray()
        val roaming = (0 until roamingArray.length()).map { i ->
            val e = roamingArray.getJSONObject(i)
            RoamingEvent(
                timestamp = e.optLong("timestamp"),
                zoneName = e.optString("zone"),
                fromBssid = e.optString("from"),
                toBssid = e.optString("to"),
                ssid = e.optString("ssid"),
            )
        }
        return CoverageWalk(
            id = o.optLong("id"),
            timestamp = o.optLong("timestamp"),
            ssid = o.optString("ssid"),
            zones = zones,
            roamingEvents = roaming,
        )
    }

    private fun sampleFromJson(o: JSONObject): CoverageSample = CoverageSample(
        timestamp = o.optLong("timestamp"),
        connected = o.optBoolean("connected"),
        rssi = if (o.has("rssi")) o.optInt("rssi") else null,
        ssid = o.optString("ssid"),
        bssid = o.optString("bssid", "-"),
        band = o.optString("band"),
        channel = o.optInt("channel"),
        linkSpeedMbps = o.optInt("linkSpeed"),
        gatewayLatencyMs = if (o.has("latency")) o.optLong("latency") else null,
    )
}
