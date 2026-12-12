package br.com.cowdash.heart.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaceQueryTest {
    @Test
    fun expandAbreviacoes() {
        assertEquals("rua doutor Diogo de Faria 912", PlaceQuery.expand("R. Dr. Diogo de Faria 912"))
        assertEquals("avenida Paulista, 1000", PlaceQuery.expand("Av Paulista, 1000"))
        assertEquals("praça da Sé", PlaceQuery.expand("Pça. da Sé"))
        assertEquals("rua nossa senhora de Fátima", PlaceQuery.expand("R N Sra de Fátima"))
    }

    // regressão 26/11 (SP, versão 1.09): "R. Dr. Diogo de Faria 912" não achava NADA; o mapa guarda o título por extenso
    @Test
    fun drEProfViramPorExtenso() {
        assertEquals("rua doutor Diogo de Faria 912", PlaceQuery.expand("R. Dr. Diogo de Faria 912"))
        assertEquals("rua professor Hélio", PlaceQuery.expand("R. Prof. Hélio"))
        assertEquals(
            "rua professora Ana engenheiro Lima general Osório",
            PlaceQuery.expand("R Profa Ana Eng. Lima Gen Osório"),
        )
        assertEquals("rua santa Rita, santo Amaro", PlaceQuery.expand("R Sta Rita, Sto Amaro"))
        assertEquals("rua nossa senhora Aparecida", PlaceQuery.expand("R. N. Sra. Aparecida"))
    }

    @Test
    fun abreviacaoCurtaSoComPonto() {
        assertEquals("Rua capitão Xavier", PlaceQuery.expand("Rua Cap. Xavier"))
        assertEquals("Rua Cap Xavier", PlaceQuery.expand("Rua Cap Xavier"))
        assertEquals("Avenida Brasil", PlaceQuery.expand("Avenida Brasil"))
        assertEquals("rua padre Pe", PlaceQuery.expand("R Pe. Pe"))
    }

    @Test
    fun abreviacaoEmMaiusculaComAcento() {
        assertEquals("praça Sé", PlaceQuery.expand("PÇA. Sé"))
        assertEquals("avenida Brasil", PlaceQuery.expand("AV. Brasil"))
    }

    // 02/12 (#56): "mercado aqui perto" ia parar em "Aqui Perto" (povoado, 2.300 km)
    @Test
    fun expandTiraAquiPerto() {
        assertEquals("mercado", PlaceQuery.expand("mercado aqui perto"))
        assertEquals("Banco", PlaceQuery.expand("Banco perto de mim"))
        assertEquals("farmácia", PlaceQuery.expand("farmácia aqui por perto"))
        assertEquals("Rua Perto Bom", PlaceQuery.expand("Rua Perto Bom"))
        assertEquals("", PlaceQuery.expand("aqui perto"))
    }

    @Test
    fun expandNormalizaEspacosEPontuacaoEstranha() {
        assertEquals("rua Augusta, 100", PlaceQuery.expand("  r   Augusta,\t100 ​"))
        assertEquals("Rua A B", PlaceQuery.expand("Rua <A> (B)"))
    }

    @Test
    fun nearIntentRegras() {
        assertTrue(PlaceQuery.nearIntent("mercado aqui perto"))
        assertTrue(PlaceQuery.nearIntent("Banco perto de mim"))
        assertTrue(PlaceQuery.nearIntent("farmácia aqui por perto"))
        assertTrue(PlaceQuery.nearIntent("posto mais próximo"))
        assertFalse(PlaceQuery.nearIntent("Rio Sul"))
        assertFalse(PlaceQuery.nearIntent("Rua do Porto"))
        assertFalse(PlaceQuery.nearIntent("mercado"))
    }

    @Test
    fun cleanQueryTiraLinksELinhasVazias() {
        assertEquals("Rio Sul", PlaceQuery.cleanQuery("Rio Sul https://maps.app.goo.gl/x"))
        assertEquals("Shopping, Rua A 10", PlaceQuery.cleanQuery("Shopping\n\n  \nRua A 10\r\nHTTPS://goo.gl/abc"))
        assertEquals("", PlaceQuery.cleanQuery("https://maps.app.goo.gl/abc123"))
    }

    @Test
    fun parseCoordsAceitaTresCasasERejeitaCurtoEForaDaFaixa() {
        val c = assertNotNull(PlaceQuery.parseCoords("-22.90680,-43.17290"))
        assertEquals(-22.9068, c.lat, 1e-9)
        assertEquals(-43.1729, c.lon, 1e-9)
        assertNotNull(PlaceQuery.parseCoords("meu destino -22.906, -43.172 ok"))
        assertNull(PlaceQuery.parseCoords("-22.9,-43.1"))
        assertNull(PlaceQuery.parseCoords("-95.00000,-43.17290"))
        assertNull(PlaceQuery.parseCoords("-22.90000,-190.00000"))
        assertNull(PlaceQuery.parseCoords("Rio Sul"))
    }

    @Test
    fun foldSemAcentoNemCaixa() {
        assertEquals("tubarao", fold("Tubarão"))
        assertEquals("sao joao a", fold("SÃO JOÃO Á"))
        assertEquals("cacao nino", fold("Çacao Niño"))
        assertEquals("tubarao", fold("Tubarão"))
        assertEquals("istanbul", fold("ISTANBUL"))
    }

    @Test
    fun localityMatchesRegras() {
        assertTrue(PlaceQuery.localityMatches("Rio Sul", "qualquer coisa"))
        assertTrue(PlaceQuery.localityMatches("mercado, centro", "Mercado X, Centro, Bauru, São Paulo"))
        assertFalse(PlaceQuery.localityMatches("Rio Sul, Tubarão", "Shopping Rio Sul, Botafogo, Rio de Janeiro"))
        assertTrue(PlaceQuery.localityMatches("Rio Sul, Tubarão", "Rio Sul, Tubarão, Santa Catarina"))
        assertTrue(PlaceQuery.localityMatches("Rio Sul, Tubarão", "Rio Sul, Tubarao, Santa Catarina"))
        assertTrue(
            PlaceQuery.localityMatches(
                "Rua X, 120 - Centro, Recife - PE, 50000-000",
                "Rua X, Centro, Recife, Pernambuco",
            ),
        )
        assertFalse(PlaceQuery.localityMatches("Rio Sul, Rio de Janeiro", "Rio Sul, Rio Claro, São Paulo"))
    }

    @Test
    fun reserveAcceptsFarComVirgulaOuNumero() {
        assertTrue(PlaceQuery.reserveAcceptsFar("Rua X, Recife"))
        assertTrue(PlaceQuery.reserveAcceptsFar("Rua X 120"))
        assertFalse(PlaceQuery.reserveAcceptsFar("Rio Sul"))
    }

    @Test
    fun shortPlaceFicaComOsTresPrimeirosPedacos() {
        assertEquals(
            "Rio Sul, Centro, Tubarão",
            PlaceQuery.shortPlace("Rio Sul, Centro, Tubarão, Santa Catarina, Brasil"),
        )
        assertEquals("Rio Sul", PlaceQuery.shortPlace("Rio Sul"))
    }

    // regressão: texto só com link virava `Não achei ""`
    @Test
    fun queryProblemExplicaTextoSoComLink() {
        val cleaned = PlaceQuery.cleanQuery("https://maps.app.goo.gl/abc")
        val problema = assertNotNull(PlaceQuery.queryProblem(cleaned, PlaceQuery.expand(cleaned)))
        assertTrue(problema.contains("só um link"), problema)
        assertFalse(problema.contains("\"\""), problema)
        assertNotNull(PlaceQuery.queryProblem("aqui perto", ""))
        assertNotNull(PlaceQuery.queryProblem("a", "a"))
        assertNull(PlaceQuery.queryProblem("Rio Sul", "Rio Sul"))
    }

    @Test
    fun formUrlEncodeIgualAoUrlEncoder() {
        assertEquals("Pra%C3%A7a+da+S%C3%A9", formUrlEncode("Praça da Sé"))
        assertEquals("a.b-c_d*e", formUrlEncode("a.b-c_d*e"))
        assertEquals("a%26b%3Dc%2Fd%2C", formUrlEncode("a&b=c/d,"))
    }

    @Test
    fun fixedDecimalSempreComPonto() {
        assertEquals("-22.90680", fixedDecimal(-22.9068, 5))
        assertEquals("0.00000", fixedDecimal(-0.000000001, 5))
        assertEquals("12.346", fixedDecimal(12.3456, 3))
        assertEquals("7", fixedDecimal(6.5, 0))
        assertEquals("0.0", fixedDecimal(Double.NaN, 1))
    }
}
