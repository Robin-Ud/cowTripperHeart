package br.com.cowdash.heart.search

import br.com.cowdash.heart.fakes.FakeHttp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PlaceSearchTest {
    private fun sg(
        titulo: String,
        detalhe: String,
        lat: Double,
        lon: Double,
        metros: Double?,
        rua: Boolean,
        numero: String,
    ) = Suggestion(titulo, detalhe, lat, lon, metros, rua, numero)

    private fun perto(metros: Double) = sg("T$metros", "d", 0.0, 0.0, metros, false, "")

    private val photonExemplo =
        """{"features":[""" +
            """{"geometry":{"coordinates":[-43.2,-22.9]},"properties":{"name":"Rua A","osm_key":"highway",""" +
            """"countrycode":"BR","city":"Rio"}},""" +
            """{"geometry":{"coordinates":[-58.4,-34.6]},"properties":{"name":"Calle B","countrycode":"AR"}},""" +
            """{"geometry":{"coordinates":[-43.21,-22.91]},"properties":{"street":"Rua C","housenumber":"12",""" +
            """"countrycode":"BR"}}]}"""

    private fun itens(r: SearchResult): List<Suggestion> = (r as SearchResult.Ok).items

    @Test
    fun distanciaDaSugestao() {
        assertEquals("0 m", perto(5.0).distance())
        assertEquals("990 m", perto(999.0).distance())
        assertEquals("1,0 km", perto(1000.0).distance())
        assertEquals("12,3 km", perto(12345.0).distance())
        assertEquals("", sg("x", "", 0.0, 0.0, null, false, "").distance())
    }

    @Test
    fun dropFarTiraOMuitoLongeQuandoHaAlgoPerto() {
        val a = perto(50_000.0)
        val b = perto(400_000.0)
        assertEquals(listOf(a), PlaceSearch.dropFar(listOf(a, b)))
    }

    @Test
    fun dropFarNaoMexeSeNadaEstaPerto() {
        val lista = listOf(perto(150_000.0), perto(400_000.0))
        assertEquals(lista, PlaceSearch.dropFar(lista))
    }

    @Test
    fun dropFarLimites() {
        val semPerto = listOf(perto(100_000.0), perto(400_000.0))
        assertEquals(semPerto, PlaceSearch.dropFar(semPerto))
        val p = perto(99_999.0)
        val lim = perto(300_000.0)
        val fora = perto(300_001.0)
        assertEquals(listOf(p, lim), PlaceSearch.dropFar(listOf(p, lim, fora)))
        assertEquals(2, PlaceSearch.dropFar(listOf(perto(5_000.0), perto(299_000.0), perto(301_000.0))).size)
    }

    @Test
    fun dedupeIgnoraCaixaEAcento() {
        val a = sg("Rua São João", "Centro", 0.0, 0.0, 1.0, true, "")
        val b = sg("RUA SAO JOAO", "centro", 0.0, 0.0, 2.0, true, "")
        assertEquals(listOf(a), PlaceSearch.dedupe(listOf(a, b)))
    }

    // regressão 29/11: ficava o primeiro da lista; agora os repetidos da mesma rua ficam com o mais perto
    @Test
    fun repetidosDaMesmaRuaFicamComOMaisPerto() {
        val a = sg("Rua São João", "Centro", 0.0, 0.0, 2.0, true, "")
        val b = sg("RUA SAO JOAO", "centro", 0.0, 0.0, 1.0, true, "")
        assertEquals(listOf(b), PlaceSearch.dedupe(listOf(a, b)))
    }

    @Test
    fun dedupeMaisPertoMantemAOrdem() {
        val longe = sg("Rua São João", "Centro", 0.0, 0.0, 900.0, true, "")
        val outra = sg("Rua Augusta", "Centro", 0.0, 0.0, 500.0, true, "")
        val perto = sg("Rua São João", "Centro", 0.0, 0.0, 100.0, true, "")
        assertEquals(listOf(perto, outra), PlaceSearch.dedupe(listOf(longe, outra, perto)))
    }

    @Test
    fun dedupeGemeasComNumeroPerto() {
        val a = sg("Rua Augusta, 2690", "Censo", -23.5600, -46.6600, 1.0, false, "2690")
        val b = sg("Rua Augusta, 2690", "Mapa", -23.5600, -46.6603, 1.0, false, "2690") // ~30 m
        assertEquals(listOf(a), PlaceSearch.dedupe(listOf(a, b)))
    }

    @Test
    fun dedupeMesmoTituloAMais80mFicaAsDuas() {
        val a = sg("Rua Augusta, 2690", "Censo", -23.5600, -46.6600, 1.0, false, "2690")
        val b = sg("Rua Augusta, 2690", "Mapa", -23.5618, -46.6600, 1.0, false, "2690") // ~200 m
        assertEquals(2, PlaceSearch.dedupe(listOf(a, b)).size)
    }

    @Test
    fun dedupeSemDistanciaFicaComOPrimeiro() {
        val a = sg("Rua A", "Centro", 0.0, 0.0, null, true, "")
        val b = sg("Rua A", "Centro", 0.0, 0.0, null, true, "")
        assertSame(a, PlaceSearch.dedupe(listOf(a, b)).single())
    }

    @Test
    fun parseDescartaPaisEClassificaRua() {
        val r = PlaceSearch.parse(photonExemplo, fixAt(-22.9, -43.2))
        assertEquals(2, r.size)
        assertEquals("Rua A", r[0].title)
        assertTrue(r[0].isStreet)
        assertEquals("Rio", r[0].detail)
    }

    @Test
    fun parseTituloSemNomeUsaRuaENumero() {
        val r = PlaceSearch.parse(photonExemplo, fixAt(-22.9, -43.2))
        assertEquals("Rua C, 12", r[1].title)
        assertEquals("12", r[1].number)
        assertFalse(r[1].isStreet)
    }

    @Test
    fun parseSemPosicaoNaoTemDistancia() {
        val r = PlaceSearch.parse(photonExemplo, null)
        assertEquals(2, r.size)
        assertNull(r[0].meters)
    }

    @Test
    fun parseMarcaCidadeComoArea() {
        val json =
            """{"features":[{"geometry":{"coordinates":[-43.94,-19.92]},"properties":{"name":"Belo Horizonte",""" +
                """"countrycode":"BR","state":"Minas Gerais","osm_key":"place","osm_value":"city"}}]}"""
        val s = PlaceSearch.parse(json, fixAt()).single()
        assertTrue(s.isArea)
        assertEquals("Minas Gerais", s.detail)
    }

    @Test
    fun parseSemFeaturesOuLixoDevolveVazio() {
        for (lixo in listOf("{}", "", "[]", "null", "{\"features\":5}", "{\"features\":[1,null,{}]}", "<html>")) {
            assertEquals(0, PlaceSearch.parse(lixo, null).size, lixo)
        }
    }

    // parse robusto: nenhum pedaço truncado da resposta lança
    @Test
    fun parseTruncadoNuncaLanca() {
        for (n in 0..photonExemplo.length) PlaceSearch.parse(photonExemplo.substring(0, n), fixAt())
        val nomi = """[{"lat":"-22.95","lon":"-43.18","display_name":"X, Y"},{"lat":"x"}]"""
        for (n in 0..nomi.length) PlaceSearch.parseReserve(nomi.substring(0, n))
    }

    @Test
    fun parseDescartaCoordenadaForaDaFaixa() {
        val json =
            """{"features":[{"geometry":{"coordinates":[-243.2,-22.9]},"properties":{"name":"A"}},""" +
                """{"geometry":{"coordinates":["x",-22.9]},"properties":{"name":"B"}},""" +
                """{"geometry":{"coordinates":[-43.2]},"properties":{"name":"C"}}]}"""
        assertEquals(0, PlaceSearch.parse(json, null).size)
    }

    @Test
    fun parseReserveLeLatLonComoTextoEClasse() {
        val json =
            """[{"lat":"-28.47","lon":"-49.01","class":"boundary","type":"administrative",""" +
                """"display_name":"Tubarão, Santa Catarina, Brasil"},{"lat":"abc","lon":"1"}]"""
        val r = PlaceSearch.parseReserve(json).single()
        assertEquals(-28.47, r.lat, 1e-9)
        assertTrue(r.isArea)
        assertEquals("Tubarão, Santa Catarina, Brasil", r.displayName)
    }

    @Test
    fun buscaCurtaNaoChamaRede() {
        val http = FakeHttp()
        assertEquals(0, itens(PlaceSearch.search(http, "ab", fixAt(-22.9, -43.2))).size)
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun buscaSoComAquiPertoNaoChamaRede() {
        val http = FakeHttp()
        assertEquals(0, itens(PlaceSearch.search(http, "aqui perto", fixAt())).size)
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun buscaMercadoAquiPertoMandaSoMercado() {
        val http = FakeHttp()
        http.on(PHOTON_URL, PHOTON_VAZIO)
        PlaceSearch.search(http, "mercado aqui perto", fixAt(-22.2154, -49.6558))
        assertEquals(
            setOf(
                "https://photon.komoot.io/api/?limit=8&q=mercado&lat=-22.21540&lon=-49.65580&location_bias_scale=0.2&zoom=12",
            ),
            http.requested.toSet(),
        )
    }

    // regressão (bug do Android): sem posição a busca media a distância a partir do Rio e filtrava errado
    @Test
    fun posicaoAusenteNaoInventaORioNemFiltraPorDistancia() {
        val http = FakeHttp()
        // Tubarão (~750 km do Rio) e um ponto no Rio: sem posição, os dois ficam e não há distância
        http.on(
            PHOTON_URL,
            """{"features":[""" +
                """{"geometry":{"coordinates":[-49.01,-28.47]},"properties":{"name":"Rio Sul",""" +
                """"countrycode":"BR","city":"Tubarão"}},""" +
                """{"geometry":{"coordinates":[-43.18,-22.95]},"properties":{"name":"Rio Sul","countrycode":"BR","city":"Rio"}}]}""",
        )
        val r = itens(PlaceSearch.search(http, "Praça da Sé", null))
        assertEquals(2, r.size)
        assertTrue(r.all { it.meters == null })
        val url = http.requested.single()
        assertTrue(url.contains("q=Pra%C3%A7a+da+S%C3%A9"), url)
        assertFalse(url.contains("lat="), url)
        assertFalse(url.contains("lon="), url)
        assertFalse(url.contains("-22.9068"), url)
    }

    @Test
    fun comPosicaoTiraOMuitoLonge() {
        val http = FakeHttp()
        http.on(
            PHOTON_URL,
            """{"features":[""" +
                """{"geometry":{"coordinates":[-49.01,-28.47]},"properties":{"name":"Rio Sul",""" +
                """"countrycode":"BR","city":"Tubarão"}},""" +
                """{"geometry":{"coordinates":[-43.18,-22.95]},"properties":{"name":"Rio Sul","countrycode":"BR","city":"Rio"}}]}""",
        )
        val r = itens(PlaceSearch.search(http, "Rio Sul", fixAt()))
        assertEquals(listOf("Rio"), r.map { it.detail })
    }

    @Test
    fun enderecoComNumeroPedeOMapaEDepoisARuaComNumeroAproximado() {
        val http = FakeHttp()
        http.on(
            "https://photon.komoot.io/api/?limit=8&q=avenida+Paulista+1000",
            PHOTON_VAZIO,
        )
        http.on(
            "https://photon.komoot.io/api/?limit=8&q=avenida+Paulista&",
            """{"features":[{"geometry":{"coordinates":[-46.65,-23.56]},"properties":{"name":"Avenida Paulista",""" +
                """"osm_key":"highway","countrycode":"BR","city":"São Paulo"}}]}""",
        )
        val r = itens(PlaceSearch.search(http, "Av Paulista 1000", fixAt(-23.56, -46.65)))
        assertEquals(2, http.requested.size)
        assertEquals("Avenida Paulista, 1000", r.single().title)
        assertTrue(r.single().detail.startsWith("número aproximado"))
        assertEquals("1000", r.single().number)
    }

    @Test
    fun enderecoComNumeroExatoNoMapaPedeUmaVezSo() {
        val http = FakeHttp()
        http.on(
            PHOTON_URL,
            """{"features":[{"geometry":{"coordinates":[-46.65,-23.56]},"properties":{"street":"Avenida Paulista",""" +
                """"housenumber":"1000","countrycode":"BR","city":"São Paulo"}}]}""",
        )
        val r = itens(PlaceSearch.search(http, "Av Paulista 1000", fixAt(-23.56, -46.65)))
        assertEquals(1, http.requested.size)
        assertEquals("Avenida Paulista, 1000", r.single().title)
    }

    @Test
    fun falhaDeRedeViraFalhaLegivelSemLancar() {
        val http = FakeHttp()
        http.fail(PHOTON_URL, "timeout")
        val r = PlaceSearch.search(http, "Rio Sul", fixAt())
        assertTrue(r is SearchResult.Failure)
        assertEquals("timeout", r.message)
    }

    @Test
    fun respostaLixoDaBuscaDaListaVazia() {
        val http = FakeHttp()
        http.on(PHOTON_URL, "<html>502</html>")
        assertEquals(0, itens(PlaceSearch.search(http, "Rio Sul", fixAt())).size)
    }

    @Test
    fun todaChamadaTemTimeout() {
        val http = FakeHttp()
        http.on(PHOTON_URL, PHOTON_VAZIO)
        val log = TimeoutLog(http)
        PlaceSearch.search(log, "Av Paulista 1000", fixAt())
        assertTrue(log.timeouts.isNotEmpty())
        assertTrue(log.timeouts.all { it == 8000 })
    }

    @Test
    fun reserveUrlComPosicaoLimitaOQuadrado() {
        val url = PlaceSearch.reserveUrl("banco do brasil", fixAt(-22.9, -43.2), true)
        assertTrue(url.contains("&bounded=1&viewbox=-43.45000,-22.65000,-42.95000,-23.15000"), url)
        assertTrue(url.endsWith("&q=banco+do+brasil"), url)
        assertTrue(url.contains("countrycodes=br&"), url)
    }

    @Test
    fun reserveUrlSemLimiteOuSemPosicaoNaoTemViewbox() {
        for (url in listOf(
            PlaceSearch.reserveUrl("Rio Sul", fixAt(), false),
            PlaceSearch.reserveUrl("Rio Sul", null, true),
        )) {
            assertFalse(url.contains("viewbox"), url)
            assertFalse(url.contains("bounded"), url)
            assertTrue(url.endsWith("&q=Rio+Sul"), url)
        }
    }

    @Test
    fun reserveUrlPertoDoAntimeridianoFicaNaFaixa() {
        val url = PlaceSearch.reserveUrl("x", fixAt(89.9, 179.9), true)
        assertTrue(url.contains("viewbox=179.65000,90.00000,180.00000,89.65000"), url)
    }
}
