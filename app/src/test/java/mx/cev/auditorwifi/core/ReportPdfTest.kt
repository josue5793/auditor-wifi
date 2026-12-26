package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportPdfTest {
    // #10: una palabra más ancha que la línea se parte, no se sale del margen.
    @Test fun `palabra larga se parte dentro del ancho`() {
        val lines = ReportPdf.wrapText("x".repeat(25), 100f) { it.length * 10f }
        assertEquals(listOf(10, 10, 5), lines.map { it.length })
        assertTrue(lines.all { it.length * 10f <= 100f })
    }

    @Test fun `texto normal envuelve por palabras`() {
        val lines = ReportPdf.wrapText("uno dos tres", 70f) { it.length * 10f }
        assertEquals(listOf("uno dos", "tres"), lines)
    }
}
