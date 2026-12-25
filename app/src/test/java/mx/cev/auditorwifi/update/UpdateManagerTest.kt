package mx.cev.auditorwifi.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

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

    // #35: el timeout nunca se muestra crudo ni en inglés.
    @Test fun `timeout se comunica en espanol sin alarma`() =
        assertEquals(
            "No se pudo buscar actualización; revisa tu conexión e inténtalo de nuevo.",
            UpdateManager.friendlyError(SocketTimeoutException("timeout")),
        )

    @Test fun `sin red al descargar se comunica en espanol`() =
        assertEquals(
            "No se pudo descargar la actualización; revisa tu conexión e inténtalo de nuevo.",
            UpdateManager.friendlyError(UnknownHostException("api.github.com"), downloading = true),
        )

    @Test fun `error con mensaje claro se conserva`() =
        assertEquals(
            "GitHub respondió 403",
            UpdateManager.friendlyError(IllegalStateException("GitHub respondió 403")),
        )
}
