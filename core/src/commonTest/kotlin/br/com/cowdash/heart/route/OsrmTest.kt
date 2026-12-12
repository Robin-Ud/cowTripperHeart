package br.com.cowdash.heart.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OsrmTest {
    private fun route(json: String): Route = (Osrm.parse(json) as OsrmReply.Ok).route

    @Test
    fun urlSemRumoNaoTemBearings() {
        val url = Osrm.buildUrl(-22.9, -43.2, -22.8985, -43.1975, null)
        assertEquals(
            "https://router.project-osrm.org/route/v1/driving/-43.200000,-22.900000;-43.197500,-22.898500" +
                "?overview=full&geometries=geojson&steps=true",
            url,
        )
    }

    @Test
    fun urlComRumoNormalizaDe0a359ComToleranciaDe60() {
        assertTrue(Osrm.buildUrl(0.0, 0.0, 1.0, 1.0, 90.0).endsWith("&bearings=90,60;"))
        assertTrue(Osrm.buildUrl(0.0, 0.0, 1.0, 1.0, 359.6).endsWith("&bearings=0,60;"))
        assertTrue(Osrm.buildUrl(0.0, 0.0, 1.0, 1.0, 360.0).endsWith("&bearings=0,60;"))
        assertTrue(Osrm.buildUrl(0.0, 0.0, 1.0, 1.0, 725.0).endsWith("&bearings=5,60;"))
    }

    @Test
    fun urlRumoInvalidoOuNegativoVaiSemBearings() {
        assertFalse(Osrm.buildUrl(0.0, 0.0, 1.0, 1.0, -1.0).contains("bearings"))
        assertFalse(Osrm.buildUrl(0.0, 0.0, 1.0, 1.0, Double.NaN).contains("bearings"))
        assertFalse(Osrm.buildUrl(0.0, 0.0, 1.0, 1.0, Double.POSITIVE_INFINITY).contains("bearings"))
    }

    @Test
    fun urlUsaPontoDecimalSempre() {
        val url = Osrm.buildUrl(-0.5, 179.9999995, 1.25, -3.0, null)
        assertTrue(url.contains("180.000000,-0.500000;-3.000000,1.250000"), url)
    }

    @Test
    fun leRotaCurtaComCurvaERotatoria() {
        val r = route(OSRM_CURTA)
        assertEquals(6, r.lats.size)
        assertEquals(-22.9, r.lats[0])
        assertEquals(-43.2, r.lons[0])
        assertEquals(22.0, r.durationS)
        assertEquals(205.3, r.distanceM)
        assertEquals(listOf("depart", "turn", "roundabout", "arrive"), r.steps.map { it.type })
        assertEquals("left", r.steps[1].modifier)
        assertEquals(-22.9, r.steps[1].lat)
        assertEquals(-43.1995, r.steps[1].lon)
    }

    @Test
    fun saidaDaRotatoriaEDoPassoAusenteEh255() {
        val r = route(OSRM_CURTA)
        assertEquals(2, r.steps[2].exit)
        assertEquals(255, r.steps[1].exit)
        assertEquals("", r.steps[3].modifier)
    }

    @Test
    fun nomeVazioCaiParaARef() {
        val r = route(OSRM_CURTA)
        assertEquals("Rua das Flores", r.steps[0].name)
        assertEquals("BR-116", r.steps[1].name)
    }

    @Test
    fun partidaDosLegsDepoisDoPrimeiroEhDescartada() {
        val r = route(OSRM_DOIS_LEGS)
        assertEquals(listOf("depart", "arrive", "turn", "arrive"), r.steps.map { it.type })
        assertEquals(listOf("A", "A", "B", "B"), r.steps.map { it.name })
        assertEquals(30.5, r.durationS)
    }

    @Test
    fun codigoDiferenteDeOkFalha() {
        val r = Osrm.parse("""{"code":"NoRoute","message":"Impossible route"}""")
        assertTrue(r is OsrmReply.Failed)
        assertTrue(r.reason.contains("NoRoute"))
    }

    @Test
    fun semGeometriaFalha() {
        assertTrue(Osrm.parse("""{"code":"Ok","routes":[]}""") is OsrmReply.Failed)
        assertTrue(Osrm.parse("""{"code":"Ok","routes":[{"legs":[]}]}""") is OsrmReply.Failed)
        assertTrue(
            Osrm.parse("""{"code":"Ok","routes":[{"geometry":{"coordinates":[[-43.2,-22.9]]}}]}""") is OsrmReply.Failed,
        )
    }

    @Test
    fun parseRobustoTruncadoLixoEVazioNuncaLanca() {
        for (n in 0..OSRM_CURTA.length) Osrm.parse(OSRM_CURTA.substring(0, n))
        for (n in 0..OSRM_DOIS_LEGS.length) Osrm.parse(OSRM_DOIS_LEGS.substring(0, n))
        for (lixo in listOf(
            "",
            "   ",
            "null",
            "[]",
            "42",
            "\"x\"",
            "{",
            "<html>502</html>",
            "{\"code\":1,\"routes\":7}",
        )) {
            assertTrue(Osrm.parse(lixo) is OsrmReply.Failed, lixo)
        }
    }

    @Test
    fun coordenadaForaDaFaixaOuTextoNaoDerrubaALeitura() {
        val json =
            """{"routes":[{"geometry":{"coordinates":[[-43.2,-22.9],["x",1],[999,0],[-43.1,-22.8]]},""" +
                """"legs":[{"steps":[{"maneuver":{"location":[0,200],"type":"turn"}},5,""" +
                """{"maneuver":{"location":[-43.1,-22.8],"type":"arrive","exit":9999}}]}],"duration":-4}]}"""
        val r = route(json)
        assertEquals(2, r.lats.size)
        assertEquals(1, r.steps.size)
        assertEquals(255, r.steps[0].exit)
        assertEquals(0.0, r.durationS)
    }

    @Test
    fun `url com paradas passa por todas na ordem e põe um ponto e vírgula por ponto`() {
        val url = Osrm.buildUrl(0.0, 0.0, 3.0, 3.0, 90.0, listOf(1.0 to 1.5, 2.0 to 2.5))
        assertTrue(url.contains("/driving/0.000000,0.000000;1.500000,1.000000;2.500000,2.000000;3.000000,3.000000?"))
        assertTrue(url.endsWith("&bearings=90,60;;;"))
    }

    @Test
    fun `url com paradas e sem rumo não tem bearings`() {
        assertFalse(Osrm.buildUrl(0.0, 0.0, 3.0, 3.0, null, listOf(1.0 to 1.0)).contains("bearings"))
    }
}
