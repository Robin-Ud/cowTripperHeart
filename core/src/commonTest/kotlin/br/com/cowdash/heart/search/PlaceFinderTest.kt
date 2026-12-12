package br.com.cowdash.heart.search

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeHttp
import br.com.cowdash.heart.platform.LocationFix
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Fluxo inteiro da busca do destino em texto (Photon, depois reserva), sem rede. */
class PlaceFinderTest {
    private val c = fixAt(-22.90, -43.20)
    private val http = FakeHttp()
    private val clock = FakeClock()
    private val finder = PlaceFinder(http, ReserveLimiter(clock))

    private val rioSulTubarao =
        """[{"lat":"-28.47","lon":"-49.01","display_name":"Rio Sul, Centro, Tubarão, Santa Catarina, Brasil"}]"""

    private fun find(
        texto: String,
        near: LocationFix? = c,
        fresh: Boolean = true,
    ) = finder.find(texto, near, fresh)

    private fun achou(r: FindResult) = r as FindResult.Found

    private fun problema(r: FindResult) = (r as FindResult.Problem).text

    private fun nominatimUrls() = http.requested.filter { it.contains("nominatim") }

    @Test
    fun photonAchaNaoChamaReserva() {
        http.on(PHOTON_URL, photonCom(-22.95, -43.18, "Shopping Rio Sul"))
        val f = achou(find("Rio Sul"))
        assertEquals(-22.95, f.lat, 1e-9)
        assertEquals(-43.18, f.lon, 1e-9)
        assertEquals("Shopping Rio Sul, Rio de Janeiro", f.name)
        assertTrue(nominatimUrls().isEmpty())
    }

    // consulta normalizada: o mesmo texto limpo vai para o Photon e para a reserva
    @Test
    fun photonVazioVaiParaReservaComConsultaNormalizada() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_URL, nominatimCom(-22.95, -43.18, "Shopping Rio Sul, Botafogo, Rio de Janeiro"))
        val f = achou(find("Rio Sul aqui perto"))
        assertEquals(-22.95, f.lat, 1e-9)
        assertTrue(http.requested.none { it.contains("perto") }, http.requested.toString())
        val reserva = nominatimUrls()
        assertTrue(reserva.isNotEmpty())
        assertTrue(reserva.all { it.endsWith("&q=Rio+Sul") }, reserva.toString())
    }

    @Test
    fun coordenadasColadasNaoChamamARede() {
        val f = achou(find("-22.90680,-43.17290"))
        assertEquals(-22.9068, f.lat, 1e-9)
        assertEquals(-43.1729, f.lon, 1e-9)
        assertEquals("-22.90680,-43.17290", f.name)
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun coordenadasNoMeioDoLinkDoMapas() {
        val f = achou(find("Meu ponto\nhttps://maps.google.com/?q=-22.95123,-43.18456"))
        assertEquals(-22.95123, f.lat, 1e-9)
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun soProximidadeNaoChamaARede() {
        assertTrue(find("aqui perto") is FindResult.Problem)
        assertTrue(http.requested.isEmpty())
    }

    // regressão: texto só com link virava `Não achei ""`
    @Test
    fun textoSoComLinkNaoViraNaoAcheiVazio() {
        val p = problema(find("https://maps.app.goo.gl/abc123"))
        assertTrue(p.contains("só um link"), p)
        assertFalse(p.contains("\"\""), p)
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun semGpsPosicaoGravadaNaoServePraPerto() {
        http.on(PHOTON_URL, photonCom(-22.95, -43.18, "Mercado X"))
        val p = problema(find("mercado aqui perto", fresh = false))
        assertTrue(p.contains("GPS"), p)
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun posicaoGravadaSemPertoContinuaBuscando() {
        http.on(PHOTON_URL, photonCom(-22.95, -43.18, "Shopping Rio Sul"))
        assertTrue(find("Rio Sul", fresh = false) is FindResult.Found)
    }

    @Test
    fun nadaEmLugarNenhumMensagemNaoAchei() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_URL, "[]")
        val p = problema(find("Rio Sul"))
        assertTrue(p.startsWith("Não achei"), p)
    }

    // regressão: "Rio Sul, Tubarão" ficava com o Rio Sul do Rio (homônimo perto)
    @Test
    fun cidadeDigitadaNaoCaiEmHomonimoPerto() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_PERTO, nominatimCom(-22.95, -43.18, "Rio Sul, Botafogo, Rio de Janeiro"))
        http.on(NOMINATIM_URL, nominatimCom(-28.47, -49.01, "Rio Sul, Tubarão, Santa Catarina"))
        val f = achou(find("Rio Sul, Tubarão"))
        assertEquals(-28.47, f.lat, 1e-9)
        val n = nominatimUrls()
        assertEquals(2, n.size)
        assertEquals(1, n.count { it.contains("bounded=1") })
    }

    @Test
    fun bairroDigitadoBateAceitaPertoComUmaChamada() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_PERTO, nominatimCom(-22.91, -43.19, "Mercado X, Centro, Rio de Janeiro"))
        val f = achou(find("mercado, centro"))
        assertEquals(-22.91, f.lat, 1e-9)
        assertEquals(1, nominatimUrls().size)
    }

    @Test
    fun numeroSemCidadeComecaPerto() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_PERTO, nominatimCom(-22.92, -43.23, "Rua das Flores, 120, Tijuca, Rio de Janeiro"))
        val f = achou(find("Rua das Flores 120"))
        assertEquals(-22.92, f.lat, 1e-9)
        assertTrue(nominatimUrls().first().contains("bounded=1"))
    }

    @Test
    fun photonComCidadeEscolheODaCidade() {
        http.on(
            PHOTON_URL,
            """{"features":[""" +
                """{"geometry":{"coordinates":[-48.78,-28.48]},"properties":{"name":"Rio Sul",""" +
                """"countrycode":"BR","city":"Laguna"}},""" +
                """{"geometry":{"coordinates":[-49.01,-28.47]},"properties":{"name":"Rio Sul","countrycode":"BR",""" +
                """"city":"Tubarão","state":"Santa Catarina"}}]}""",
        )
        val f = achou(find("Rio Sul, Tubarão", fixAt(-28.0, -49.0)))
        assertEquals(-49.01, f.lon, 1e-9)
        assertTrue(nominatimUrls().isEmpty())
    }

    // regressão: "mercado aqui perto" com o mapa só achando longe não pode levar para outra cidade
    @Test
    fun aquiPertoFicaPertoNaoLongeDemais() {
        http.on(PHOTON_URL, photonCom(-28.47, -49.01, "Mercado X"))
        http.on(NOMINATIM_PERTO, "[]")
        http.on(NOMINATIM_URL, nominatimCom(-28.47, -49.01, "Mercado X, Centro, Tubarão, Santa Catarina"))
        val p = problema(find("mercado aqui perto"))
        assertTrue(p.contains("perto daqui"), p)
        val n = nominatimUrls()
        assertEquals(1, n.size)
        assertTrue(n[0].contains("bounded=1"), n[0])
    }

    @Test
    fun aquiPertoSemPosicaoPedeSinal() {
        val p = problema(find("mercado aqui perto", near = null))
        assertTrue(p.contains("sem posição"), p)
        assertTrue(http.requested.isEmpty())
    }

    @Test
    fun pertoAchaAceita() {
        http.on(PHOTON_URL, photonCom(-22.91, -43.21, "Mercado Y"))
        assertEquals(-22.91, achou(find("mercado aqui perto")).lat, 1e-9)
    }

    @Test
    fun homonimoLongePedeACidade() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_PERTO, "[]")
        http.on(NOMINATIM_URL, rioSulTubarao)
        val p = problema(find("Rio Sul"))
        assertTrue(p.contains("só longe daqui"), p)
        assertTrue(p.contains("Rio Sul, Centro, Tubarão"), p)
        assertTrue(p.contains("vírgula"), p)
        assertFalse(p.contains("Santa Catarina"), p)
        assertTrue(Regex("a [0-9.]+ km\\.").containsMatchIn(p), p)
    }

    @Test
    fun posicaoAntigaMensagemDiz() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_PERTO, "[]")
        http.on(NOMINATIM_URL, rioSulTubarao)
        assertTrue(problema(find("Rio Sul", fresh = false)).contains("da última posição do GPS"))
    }

    @Test
    fun photonSoLongeTambemPedeACidade() {
        http.on(PHOTON_URL, photonCom(-28.47, -49.01, "Rio Sul"))
        // com algo perto o Photon filtraria; aqui só há o longe, então chega até a conferência de distância
        val p = problema(find("Rio Sul"))
        assertTrue(p.contains("só longe"), p)
        assertTrue(nominatimUrls().isEmpty())
    }

    // regressão (bug do Android): sem posição nenhuma não se inventa o Rio nem se conta distância
    @Test
    fun semPosicaoAceitaOQueOMapaAchouSemDistancia() {
        http.on(PHOTON_URL, photonCom(-28.47, -49.01, "Rio Sul", "Tubarão"))
        val f = achou(find("Rio Sul", near = null))
        assertEquals(-28.47, f.lat, 1e-9)
        assertFalse(http.requested.single().contains("lat="), http.requested.single())
    }

    @Test
    fun semPosicaoReservaVaiSoAoBrasilTodo() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_URL, rioSulTubarao)
        val f = achou(find("Rio Sul", near = null))
        assertEquals(-28.47, f.lat, 1e-9)
        val n = nominatimUrls()
        assertEquals(1, n.size)
        assertFalse(n[0].contains("bounded"), n[0])
    }

    @Test
    fun cidadeLongePeloMapaAceita() {
        http.on(
            PHOTON_URL,
            """{"features":[{"geometry":{"coordinates":[-43.94,-19.92]},"properties":{"name":"Belo Horizonte",""" +
                """"countrycode":"BR","state":"Minas Gerais","osm_key":"place","osm_value":"city"}}]}""",
        )
        assertEquals(-19.92, achou(find("Belo Horizonte")).lat, 1e-9)
    }

    @Test
    fun cidadeLongePelaReservaAceita() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_PERTO, "[]")
        http.on(
            NOMINATIM_URL,
            """[{"lat":"-28.47","lon":"-49.01","class":"boundary","type":"administrative",""" +
                """"display_name":"Tubarão, Santa Catarina, Brasil"}]""",
        )
        assertEquals(-28.47, achou(find("Tubarão")).lat, 1e-9)
    }

    @Test
    fun cidadeDigitadaLongeAceita() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_PERTO, "[]")
        http.on(NOMINATIM_URL, rioSulTubarao)
        assertEquals(-28.47, achou(find("Rio Sul, Tubarão")).lat, 1e-9)
    }

    @Test
    fun enderecoComNumeroLongeAceita() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_PERTO, "[]")
        http.on(NOMINATIM_URL, nominatimCom(-28.47, -49.01, "Rua das Flores, 120, Centro, Tubarão"))
        assertEquals(-28.47, achou(find("Rua das Flores 120")).lat, 1e-9)
    }

    // regressão (revisão do #64): duas buscas seguidas à reserva esperam 1 s entre as consultas
    @Test
    fun buscasSeguidasEsperamUmSegundoNaReserva() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_URL, "[]")
        find("Rio Sul")
        find("Rio Sul")
        // 4 consultas à reserva (perto e larga, duas vezes): 3 esperas de 1 s, a 1ª não espera
        assertEquals(4, nominatimUrls().size)
        assertEquals(listOf(1000L, 1000L, 1000L), clock.sleeps)
    }

    @Test
    fun redeCaindoNoMapaViraProblemaLegivel() {
        http.fail(PHOTON_URL, "timeout")
        val p = problema(find("Rio Sul"))
        assertTrue(p.contains("Sem internet"), p)
        assertTrue(p.contains("timeout"), p)
    }

    @Test
    fun redeCaindoNaReservaViraProblemaLegivel() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.fail(NOMINATIM_URL, "sem sinal")
        val p = problema(find("Rio Sul"))
        assertTrue(p.contains("sem sinal"), p)
    }

    @Test
    fun respostaLixoDaReservaNaoLanca() {
        http.on(PHOTON_URL, "###")
        http.on(NOMINATIM_URL, "<html>")
        assertTrue(problema(find("Rio Sul")).startsWith("Não achei"))
    }

    @Test
    fun todaChamadaTemTimeout() {
        http.on(PHOTON_URL, PHOTON_VAZIO)
        http.on(NOMINATIM_URL, "[]")
        val log = TimeoutLog(http)
        PlaceFinder(log, ReserveLimiter(clock)).find("Rio Sul", c, true)
        assertTrue(log.timeouts.size >= 3)
        assertTrue(log.timeouts.all { it == 8000 })
    }
}
