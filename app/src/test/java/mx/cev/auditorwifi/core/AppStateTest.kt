package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Estado restaurable tras muerte del proceso (#9). */
class AppStateTest {
    private fun sample(rssi: Int = -60) = CoverageSample(
        timestamp = 1_000L, connected = true, rssi = rssi,
        ssid = "Casa", bssid = "AA:BB:CC:DD:EE:FF",
    )

    @Test fun draftIncorporatesCurrentZoneWhenFinished() {
        val draft = CoverageDraft(
            ssid = "Casa", zoneName = "Patio",
            zones = listOf(CoverageZone("Router", listOf(sample(-50)))),
            currentSamples = listOf(sample(-80), sample(-82)),
            running = true, startedAt = 10L,
        )
        val walk = draft.toWalk(id = 99L, timestamp = 100L)
        assertEquals(2, walk?.zones?.size)
        assertEquals("Patio", walk?.zones?.last()?.name)
        assertEquals(2, walk?.zones?.last()?.samples?.size)
        assertEquals("Casa", walk?.ssid)
    }

    @Test fun emptyDraftDoesNotBecomeWalk() {
        assertNull(CoverageDraft(running = true, startedAt = 1L).toWalk(1L, 2L))
    }

    @Test fun nextZoneNameFollowsSavedZones() {
        val draft = CoverageDraft(zones = listOf(CoverageZone("A"), CoverageZone("B")))
        assertEquals("Zona 3", draft.nextZoneName())
    }

    @Test fun onlyRunningDraftWithDataIsRestored() {
        assertFalse(AppStateLogic.shouldRestoreWalk(null))
        assertFalse(AppStateLogic.shouldRestoreWalk(CoverageDraft(running = false, startedAt = 1L)))
        assertTrue(AppStateLogic.shouldRestoreWalk(CoverageDraft(running = true, startedAt = 1L)))
        assertTrue(
            AppStateLogic.shouldRestoreWalk(
                CoverageDraft(running = true, currentSamples = listOf(sample()))
            )
        )
    }

    @Test fun interruptedAuditRestoresDataWithHonestStatus() {
        val draft = AuditDraftState(status = "Escaneando…", loading = true, score = 90)
        assertTrue(draft.restoredStatus().contains("se interrumpió"))
        assertEquals(90, draft.score)
        assertEquals(
            "Auditoría completa",
            AuditDraftState(status = "Auditoría completa").restoredStatus(),
        )
    }

    @Test fun unknownTabFallsBackToDefault() {
        val valid = listOf("INICIO", "RECORRIDO")
        assertEquals("RECORRIDO", AppStateLogic.restoredTabName("RECORRIDO", valid, "INICIO"))
        assertEquals("INICIO", AppStateLogic.restoredTabName("BORRADA", valid, "INICIO"))
        assertEquals("INICIO", AppStateLogic.restoredTabName(null, valid, "INICIO"))
    }
}
