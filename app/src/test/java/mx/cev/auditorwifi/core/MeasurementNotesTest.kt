package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeasurementNotesTest {
    @Test fun `sin avisos el estado queda igual`() {
        assertEquals("Auditoría completa", MeasurementNotes.statusWithWarnings("Auditoría completa", emptyList()))
    }

    @Test fun `los avisos se acumulan al final y no se duplican`() {
        val status = MeasurementNotes.statusWithWarnings(
            "Auditoría completa",
            listOf("Escaneo cacheado.", "Red muy grande.", "Escaneo cacheado.", "  "),
        )
        assertTrue(status.startsWith("Auditoría completa"))
        assertTrue(status.contains("Escaneo cacheado."))
        assertTrue(status.contains("Red muy grande."))
        assertEquals(1, status.split("Escaneo cacheado.").size - 1)
    }

    @Test fun `velocidad en Mbps desde bytes y segundos`() {
        assertEquals(8.0, MeasurementNotes.speedMbps(1_000_000, 1.0)!!, 0.001)
        assertNull(MeasurementNotes.speedMbps(0, 1.0))
        assertNull(MeasurementNotes.speedMbps(100, 0.0))
    }
}
