package mx.cev.auditorwifi.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsBenchmarkTest {

    private fun result(name: String, address: String, median: Long, network: Boolean = false) =
        DnsResult(DnsResolver(name, address, network), listOf(median, median, median), failures = 0)

    @Test
    fun `mediana impar y par`() {
        assertEquals(20L, DnsLogic.median(listOf(30, 10, 20)))
        assertEquals(25L, DnsLogic.median(listOf(10, 20, 30, 40)))
        assertEquals(null, DnsLogic.median(emptyList()))
    }

    @Test
    fun `orden intercalado rota resolvedores por ronda`() {
        val resolvers = DnsLogic.resolvers(listOf("192.168.1.254"))
        assertEquals(4, resolvers.size)
        assertTrue(resolvers.first().isNetwork)
        val schedule = DnsLogic.schedule(resolvers, domains = listOf("a.com"), rounds = 2)
        assertEquals(8, schedule.size)
        // Primera ronda empieza con el de la red; la segunda rota.
        assertEquals("DNS de tu red", schedule[0].resolver.name)
        assertEquals("Cloudflare", schedule[4].resolver.name)
    }

    @Test
    fun `resolvedor publico no se duplica si la red ya lo entrega`() {
        val resolvers = DnsLogic.resolvers(listOf("1.1.1.1"))
        assertEquals(3, resolvers.size)
        assertEquals(1, resolvers.count { it.address == "1.1.1.1" })
    }

    @Test
    fun `recomienda solo con diferencia real`() {
        val results = listOf(
            result("DNS de tu red", "192.168.1.254", 40, network = true),
            result("Cloudflare", "1.1.1.1", 15),
            result("Google", "8.8.8.8", 25),
        )
        val text = DnsLogic.recommendation(results)
        assertTrue(text.contains("Cloudflare"))
        assertTrue(text.contains("~25 ms"))
        assertTrue(text.contains("Medido en esta red, ahora"))
    }

    @Test
    fun `sin diferencia importante deja el del router`() {
        val results = listOf(
            result("DNS de tu red", "192.168.1.254", 20, network = true),
            result("Cloudflare", "1.1.1.1", 17),
        )
        assertTrue(DnsLogic.recommendation(results).contains("No hay diferencia importante"))
    }

    @Test
    fun `si el de la red es el mas rapido lo dice`() {
        val results = listOf(
            result("DNS de tu red", "192.168.1.254", 8, network = true),
            result("Cloudflare", "1.1.1.1", 15),
        )
        assertTrue(DnsLogic.recommendation(results).contains("ya es el más rápido"))
    }

    @Test
    fun `aviso de DNS privado activado`() {
        val warnings = DnsLogic.warnings(
            listOf(result("Cloudflare", "1.1.1.1", 15)),
            privateDnsActive = true,
            privateDnsServer = "dns.google",
        )
        assertTrue(warnings.any { it.contains("DNS privado") && it.contains("dns.google") })
    }

    @Test
    fun `interceptacion sospechosa cuando todos responden igual`() {
        fun same(name: String, address: String) = DnsResult(
            DnsResolver(name, address),
            listOf(10, 10, 10),
            failures = 0,
            answersByDomain = mapOf(
                "www.google.com" to setOf("203.0.113.7"),
                "www.wikipedia.org" to setOf("203.0.113.8"),
            ),
        )
        val warnings = DnsLogic.warnings(
            listOf(same("A", "1.1.1.1"), same("B", "8.8.8.8"), same("C", "9.9.9.9")),
            privateDnsActive = false,
        )
        assertTrue(warnings.any { it.contains("intercepte el puerto 53") })
    }

    @Test
    fun `portal cautivo cuando dominios distintos dan la misma IP`() {
        val captive = DnsResult(
            DnsResolver("DNS de tu red", "192.168.1.254", isNetwork = true),
            listOf(5, 5),
            failures = 0,
            answersByDomain = mapOf(
                "www.google.com" to setOf("192.168.1.1"),
                "www.wikipedia.org" to setOf("192.168.1.1"),
            ),
        )
        val warnings = DnsLogic.warnings(listOf(captive), privateDnsActive = false)
        assertTrue(warnings.any { it.contains("portal cautivo") })
    }

    @Test
    fun `ningun resolvedor responde se avisa`() {
        val dead = DnsResult(DnsResolver("Cloudflare", "1.1.1.1"), emptyList(), failures = 15)
        assertTrue(DnsLogic.warnings(listOf(dead), false).any { it.contains("Ningún resolvedor") })
        assertTrue(DnsLogic.recommendation(listOf(dead)).contains("No se pudo medir"))
    }
}
