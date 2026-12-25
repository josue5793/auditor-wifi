package mx.cev.auditorwifi.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManagerTest {
    @Test fun `version mayor simple`() = assertTrue(UpdateManager.isNewer("0.2.1", "0.2.0"))

    @Test fun `prefijo v minuscula`() = assertTrue(UpdateManager.isNewer("v1.0.0", "0.2.0"))

    @Test fun `prefijo V mayuscula`() = assertTrue(UpdateManager.isNewer("V1.0.0", "0.2.0"))

    @Test fun `misma version no es nueva`() = assertFalse(UpdateManager.isNewer("v0.2.0", "0.2.0"))

    @Test fun `version menor no es nueva`() = assertFalse(UpdateManager.isNewer("0.1.9", "0.2.0"))

    @Test fun `comparacion numerica no lexicografica`() =
        assertTrue(UpdateManager.isNewer("0.10.0", "0.9.9"))

    @Test fun `sufijo beta se ignora como antes`() =
        assertFalse(UpdateManager.isNewer("0.2.0-beta", "0.2.0"))
}
