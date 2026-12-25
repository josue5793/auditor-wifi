package mx.cev.auditorwifi.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Borrador local del último estado de auditoría (#9): permite restaurar
 * pestaña, resultado y datos si Android mata el proceso. Todo queda en
 * el teléfono, en las mismas preferencias privadas de la app.
 */
class AuditDraftStorage(context: Context) {
    private val prefs = context.getSharedPreferences("audit_draft", Context.MODE_PRIVATE)

    fun save(state: AuditDraftState) {
        prefs.edit().putString(KEY, encode(state).toString()).apply()
    }

    fun load(): AuditDraftState? {
        val raw = prefs.getString(KEY, null) ?: return null
        return runCatching { decode(JSONObject(raw)) }.getOrNull()
    }

    fun clear() = prefs.edit().remove(KEY).apply()

    private fun encode(s: AuditDraftState): JSONObject = JSONObject().apply {
        put("tab", s.tabName)
        put("status", s.status)
        put("loading", s.loading)
        put("updatedAt", s.updatedAt)
        s.score?.let { put("score", it) }
        put("warnings", JSONArray(s.warnings))
        put("info", JSONObject().apply {
            put("ssid", s.info.ssid); put("bssid", s.info.bssid); put("rssi", s.info.rssi)
            put("linkSpeed", s.info.linkSpeedMbps); put("frequency", s.info.frequency)
            put("ip", s.info.ip); put("gateway", s.info.gateway); put("dns", s.info.dns)
            put("netmask", s.info.netmask); put("dhcp", s.info.dhcpServer)
            put("lease", s.info.leaseSeconds); put("ssidHidden", s.info.ssidHiddenByPermission)
            put("ssidPermission", s.info.ssidPermissionGranted); put("prefix", s.info.prefixLength)
        })
        put("networks", JSONArray().apply {
            s.networks.forEach { n ->
                put(JSONObject().apply {
                    put("ssid", n.ssid); put("bssid", n.bssid); put("rssi", n.rssi)
                    put("frequency", n.frequency); put("channel", n.channel); put("band", n.band)
                    put("security", n.security); put("capabilities", n.capabilities)
                    put("width", n.channelWidthMhz)
                })
            }
        })
        put("devices", JSONArray().apply {
            s.devices.forEach { d ->
                put(JSONObject().apply {
                    put("ip", d.ip); put("hostname", d.hostname); put("mac", d.mac)
                    put("vendor", d.vendor); d.latencyMs?.let { put("latency", it) }
                    put("gateway", d.isGateway); put("self", d.isSelf); put("type", d.deviceType)
                    put("services", JSONArray(d.services)); put("alias", d.customAlias)
                    put("source", d.discoverySource); put("factory", d.factoryName)
                    put("ports", JSONArray(d.openPorts)); put("manualType", d.manualType)
                    put("kind", d.classification.kind.name)
                    put("confidence", d.classification.confidencePercent)
                    put("signals", JSONArray(d.classification.signals))
                    put("manual", d.classification.manual)
                })
            }
        })
        s.probe?.let { p ->
            put("probe", JSONObject().apply {
                p.gatewayLatencyMs?.let { put("gatewayLatency", it) }
                p.internetLatencyMs?.let { put("internetLatency", it) }
                p.packetLossPercent?.let { put("loss", it) }
                p.downloadMbps?.let { put("download", it) }
                p.uploadMbps?.let { put("upload", it) }
                p.dnsLatencyMs?.let { put("dnsLatency", it) }
                p.jitterMs?.let { put("jitter", it) }
                p.internetLatencyMinMs?.let { put("internetMin", it) }
            })
        }
        put("findings", JSONArray().apply {
            s.findings.forEach { f ->
                put(JSONObject().apply {
                    put("severity", f.severity.name); put("title", f.title)
                    put("detail", f.detail); put("recommendation", f.recommendation)
                })
            }
        })
    }

    private fun decode(o: JSONObject): AuditDraftState {
        val info = o.optJSONObject("info")?.let { i ->
            ConnectionInfo(
                ssid = i.optString("ssid", "Sin conexión"), bssid = i.optString("bssid", "-"),
                rssi = i.optInt("rssi", -100), linkSpeedMbps = i.optInt("linkSpeed"),
                frequency = i.optInt("frequency"), ip = i.optString("ip", "-"),
                gateway = i.optString("gateway", "-"), dns = i.optString("dns", "-"),
                netmask = i.optString("netmask", "-"), dhcpServer = i.optString("dhcp", "-"),
                leaseSeconds = i.optInt("lease"), ssidHiddenByPermission = i.optBoolean("ssidHidden"),
                ssidPermissionGranted = i.optBoolean("ssidPermission"),
                prefixLength = i.optInt("prefix", 24),
            )
        } ?: ConnectionInfo()
        fun objects(key: String): List<JSONObject> {
            val a = o.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
        }
        fun strings(a: JSONArray?): List<String> =
            if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }
        return AuditDraftState(
            tabName = o.optString("tab", "INICIO"),
            status = o.optString("status", "Listo para auditar"),
            loading = o.optBoolean("loading"),
            info = info,
            networks = objects("networks").map { n ->
                WifiNetwork(
                    ssid = n.optString("ssid"), bssid = n.optString("bssid"), rssi = n.optInt("rssi"),
                    frequency = n.optInt("frequency"), channel = n.optInt("channel"),
                    band = n.optString("band"), security = n.optString("security"),
                    capabilities = n.optString("capabilities"), channelWidthMhz = n.optInt("width"),
                )
            },
            devices = objects("devices").map { d ->
                LanDevice(
                    ip = d.optString("ip"), hostname = d.optString("hostname"), mac = d.optString("mac"),
                    vendor = d.optString("vendor"),
                    latencyMs = if (d.has("latency")) d.optLong("latency") else null,
                    isGateway = d.optBoolean("gateway"), isSelf = d.optBoolean("self"),
                    deviceType = d.optString("type", "Desconocido"),
                    services = strings(d.optJSONArray("services")),
                    customAlias = d.optString("alias"), discoverySource = d.optString("source"),
                    factoryName = d.optString("factory"),
                    openPorts = d.optJSONArray("ports")?.let { a -> (0 until a.length()).map { a.optInt(it) } } ?: emptyList(),
                    manualType = d.optString("manualType"),
                    classification = DeviceClassification(
                        kind = DeviceKind.fromNameOrLabel(d.optString("kind")) ?: DeviceKind.UNKNOWN,
                        confidencePercent = d.optInt("confidence"),
                        signals = strings(d.optJSONArray("signals")),
                        manual = d.optBoolean("manual"),
                    ),
                )
            },
            probe = o.optJSONObject("probe")?.let { p ->
                ProbeResult(
                    gatewayLatencyMs = if (p.has("gatewayLatency")) p.optLong("gatewayLatency") else null,
                    internetLatencyMs = if (p.has("internetLatency")) p.optLong("internetLatency") else null,
                    packetLossPercent = if (p.has("loss")) p.optInt("loss") else null,
                    downloadMbps = if (p.has("download")) p.optDouble("download") else null,
                    uploadMbps = if (p.has("upload")) p.optDouble("upload") else null,
                    dnsLatencyMs = if (p.has("dnsLatency")) p.optLong("dnsLatency") else null,
                    jitterMs = if (p.has("jitter")) p.optLong("jitter") else null,
                    internetLatencyMinMs = if (p.has("internetMin")) p.optLong("internetMin") else null,
                )
            },
            score = if (o.has("score")) o.optInt("score") else null,
            findings = objects("findings").map { f ->
                Finding(
                    severity = runCatching { Severity.valueOf(f.optString("severity")) }
                        .getOrDefault(Severity.INFO),
                    title = f.optString("title"), detail = f.optString("detail"),
                    recommendation = f.optString("recommendation"),
                )
            },
            warnings = strings(o.optJSONArray("warnings")),
            updatedAt = o.optLong("updatedAt"),
        )
    }

    private companion object { const val KEY = "state" }
}
