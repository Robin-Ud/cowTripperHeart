package br.com.cowdash.heart.poi

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeHttp
import br.com.cowdash.heart.search.ReserveLimiter
import br.com.cowdash.heart.search.fixAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PoiSearchTest {
    private val prefix = "https://nominatim.openstreetmap.org/search?format=jsonv2"
    private val http = FakeHttp()
    private val clock = FakeClock()
    private val limiter = ReserveLimiter(clock)
    private val near = fixAt(-20.0, -45.0)

    private fun item(
        lat: Double?,
        lon: Double?,
        name: String? = null,
    ): String {
        val parts = mutableListOf<String>()
        if (lat != null) parts += """"lat":"$lat""""
        if (lon != null) parts += """"lon":"$lon""""
        if (name != null) parts += """"name":"$name""""
        return "{${parts.joinToString(",")}}"
    }

    private fun list(vararg items: String) = "[${items.joinToString(",")}]"

    /** Cinco itens a 100 m, 200 m... ao norte do ponto de teste. */
    private fun five() = list(*Array(5) { item(-20.0 + (it + 1) * 105.0 / 110_540, -45.0, "Lugar${5 - it}") })

    @Test
    fun `url do posto tem viewbox com cinco casas`() {
        assertEquals(
            "$prefix&limit=40&bounded=1&countrycodes=br&amenity=fuel&viewbox=-45.01500,-19.98500,-44.98500,-20.01500",
            PoiSearch.buildUrl(10, -20.0, -45.0, 0.015),
        )
    }

    @Test
    fun `url por tipo usa o parametro certo`() {
        assertTrue(PoiSearch.buildUrl(11, 0.0, 0.0, 1.0)!!.contains("&amenity=restaurant&"))
        assertTrue(PoiSearch.buildUrl(13, 0.0, 0.0, 1.0)!!.contains("&amenity=parking&"))
        assertTrue(PoiSearch.buildUrl(12, 0.0, 0.0, 1.0)!!.contains("&q=Royal+Enfield&"))
        assertNull(PoiSearch.buildUrl(99, 0.0, 0.0, 1.0))
    }

    @Test
    fun `quadrados do tipo 12 sao maiores`() {
        assertEquals(listOf(0.6, 2.5), PoiSearch.spansFor(12))
        assertEquals(listOf(0.015, 0.035, 0.08), PoiSearch.spansFor(10))
    }

    @Test
    fun `parse ignora sem posicao e poe nome padrao`() {
        val json =
            list(item(-20.001, -45.0, "Meu Posto"), item(null, -45.0, "X"), item(-20.002, -45.0), item(-20.003, null))
        val posto = PoiSearch.parse(json, 10, -20.0, -45.0)
        assertEquals(listOf("Meu Posto", "Posto"), posto.map { it.name })
        assertEquals("Estacionamento", PoiSearch.parse(json, 13, -20.0, -45.0)[1].name)
        assertEquals("Sem nome", PoiSearch.parse(json, 11, -20.0, -45.0)[1].name)
        assertEquals(111.0, posto[0].meters, 1.0)
    }

    @Test
    fun `parse de resposta quebrada da lista vazia`() {
        assertTrue(PoiSearch.parse("<html>", 10, 0.0, 0.0).isEmpty())
        assertTrue(PoiSearch.parse("{}", 10, 0.0, 0.0).isEmpty())
    }

    @Test
    fun `top ordena por distancia e corta em cinco`() {
        val c = List(7) { PoiCandidate(0.0, 0.0, "n$it", (7 - it) * 10.0) }
        assertEquals(listOf("n6", "n5", "n4", "n3", "n2"), PoiSearch.top(c).map { it.name })
        assertEquals(listOf("n6"), PoiSearch.top(c, 1).map { it.name })
    }

    @Test
    fun `rotulo em metros arredonda para baixo de dez em dez`() {
        assertEquals("Posto Central 990m", PoiSearch.label("Posto Central", 999.0))
        assertEquals("Posto 120m", PoiSearch.label("Posto", 129.9))
        assertEquals("Posto 0m", PoiSearch.label("Posto", 5.0))
    }

    @Test
    fun `rotulo em km tem uma casa com ponto`() {
        assertEquals("Posto 1.2km", PoiSearch.label("Posto", 1234.0))
        assertEquals("Posto 12.0km", PoiSearch.label("  Posto ", 11_950.0))
    }

    @Test
    fun `rotulo corta o nome para caber em 19 caracteres`() {
        val r = PoiSearch.label("Auto Posto Muito Comprido Ltda", 1234.0)
        assertEquals("Auto Posto Mu 1.2km", r)
        assertTrue(r.length <= 19)
        assertEquals("Abcdefghijklmn 990m", PoiSearch.label("Abcdefghijklmnopqrs", 999.0))
    }

    @Test
    fun `find para no primeiro quadrado com cinco achados`() {
        http.on(prefix, five())
        val r = PoiSearch.find(http, limiter, 10, near) as PoiFindResult.Found
        assertEquals(1, http.requested.size)
        assertEquals(5, r.places.size)
        assertEquals("Lugar5 100m", r.places[0].label)
    }

    @Test
    fun `find tenta o quadrado seguinte quando acha pouco e espera 1 segundo`() {
        http.on(
            "$prefix&limit=40&bounded=1&countrycodes=br&amenity=fuel&viewbox=-45.01500",
            list(item(-20.001, -45.0, "A")),
        )
        http.on("$prefix&limit=40&bounded=1&countrycodes=br&amenity=fuel&viewbox=-45.03500", five())
        val r = PoiSearch.find(http, limiter, 10, near) as PoiFindResult.Found
        assertEquals(2, http.requested.size)
        assertEquals(5, r.places.size)
        assertEquals(listOf(1000L), clock.sleeps)
    }

    @Test
    fun `find com tudo vazio devolve lista vazia depois dos tres quadrados`() {
        http.on(prefix, "[]")
        val r = PoiSearch.find(http, limiter, 10, near) as PoiFindResult.Found
        assertEquals(3, http.requested.size)
        assertTrue(r.places.isEmpty())
    }

    @Test
    fun `find sem posicao explica`() {
        val r = PoiSearch.find(http, limiter, 10, null) as PoiFindResult.Problem
        assertEquals("Sem GPS para procurar por perto.", r.text)
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun `find com falha de rede explica`() {
        http.fail(prefix, "tempo esgotado")
        val r = PoiSearch.find(http, limiter, 11, near) as PoiFindResult.Problem
        assertTrue(r.text.contains("tempo esgotado"), r.text)
    }

    @Test
    fun `find de tipo desconhecido nao chama a rede`() {
        val r = PoiSearch.find(http, limiter, 99, near) as PoiFindResult.Found
        assertTrue(r.places.isEmpty())
        assertTrue(http.requested.isEmpty())
    }
}
