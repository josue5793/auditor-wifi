package mx.cev.auditorwifi.core

/**
 * Ayudas puras para que lo mostrado corresponda a lo medido (#21):
 * avisos de auditoría que no se pierden y cálculo de velocidad.
 */
object MeasurementNotes {
    /** Une el estado final con todos los avisos acumulados, sin duplicados. */
    fun statusWithWarnings(base: String, warnings: List<String>): String {
        val clean = warnings.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return base
        return base + "\nAvisos: " + clean.joinToString(" ")
    }

    /** Mbps a partir de bytes efectivamente transferidos y segundos medidos. */
    fun speedMbps(bytes: Long, seconds: Double): Double? =
        if (bytes > 0 && seconds > 0) bytes * 8.0 / seconds / 1_000_000.0 else null
}
