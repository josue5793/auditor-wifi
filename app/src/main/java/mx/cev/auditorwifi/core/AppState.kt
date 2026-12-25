package mx.cev.auditorwifi.core

/**
 * Estado puro que debe sobrevivir a la muerte del proceso (#9).
 *
 * La UI y el ViewModel guardan estos borradores en disco; al volver a
 * abrir la app se restauran sin depender de `remember`.
 */
data class CoverageDraft(
    val ssid: String = "",
    val zoneName: String = "Zona 1",
    val zones: List<CoverageZone> = emptyList(),
    val currentSamples: List<CoverageSample> = emptyList(),
    val roamingEvents: List<RoamingEvent> = emptyList(),
    val running: Boolean = false,
    val startedAt: Long = 0L,
) {
    val lastSample: CoverageSample? get() = currentSamples.lastOrNull()

    /** Nombre sugerido para la zona siguiente a las ya guardadas. */
    fun nextZoneName(): String = "Zona ${zones.size + 1}"

    /**
     * Convierte el borrador en recorrido final, incorporando las muestras
     * de la zona en curso. Devuelve null si todavía no hay ninguna zona.
     */
    fun toWalk(id: Long, timestamp: Long, fallbackSsid: String = ""): CoverageWalk? {
        val allZones = if (currentSamples.isEmpty()) {
            zones
        } else {
            zones + CoverageZone(
                name = zoneName.trim().ifBlank { nextZoneName() },
                samples = currentSamples,
            )
        }
        if (allZones.isEmpty()) return null
        return CoverageWalk(
            id = id,
            timestamp = timestamp,
            ssid = ssid.ifBlank { fallbackSsid },
            zones = allZones,
            roamingEvents = roamingEvents,
        )
    }
}

/** Último estado de auditoría/navegación restaurable tras muerte del proceso. */
data class AuditDraftState(
    val tabName: String = "INICIO",
    val status: String = "Listo para auditar",
    val loading: Boolean = false,
    val info: ConnectionInfo = ConnectionInfo(),
    val networks: List<WifiNetwork> = emptyList(),
    val devices: List<LanDevice> = emptyList(),
    val probe: ProbeResult? = null,
    val score: Int? = null,
    val findings: List<Finding> = emptyList(),
    val warnings: List<String> = emptyList(),
    val updatedAt: Long = 0L,
) {
    /**
     * Si el proceso murió a mitad de una auditoría, no se finge que sigue
     * corriendo: se restauran los datos y se avisa de la interrupción.
     */
    fun restoredStatus(): String = if (loading) {
        "La auditoría anterior se interrumpió al cerrarse la app. Se restauraron los últimos datos; vuelve a auditar cuando quieras."
    } else {
        status
    }
}

object AppStateLogic {
    /** Pestaña restaurada solo si sigue existiendo; si no, la inicial. */
    fun restoredTabName(saved: String?, validNames: Collection<String>, defaultName: String): String =
        saved?.takeIf { it in validNames } ?: defaultName

    /** Un borrador de recorrido solo se restaura si estaba en curso y tenía datos. */
    fun shouldRestoreWalk(draft: CoverageDraft?): Boolean =
        draft != null && draft.running &&
            (draft.zones.isNotEmpty() || draft.currentSamples.isNotEmpty() || draft.startedAt > 0L)
}
