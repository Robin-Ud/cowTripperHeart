package br.com.cowdash.heart.route

import br.com.cowdash.heart.fakes.FakeHttp
import br.com.cowdash.heart.platform.HttpResult
import br.com.cowdash.heart.platform.LocationFix
import br.com.cowdash.heart.search.TimeoutLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteServiceTest {
    private val osrm = "https://router.project-osrm.org/route/v1/driving/"

    private fun fix(bearing: Double) = LocationFix(-22.9, -43.2, bearing, 10.0, 5.0, Double.NaN, 0)

    @Test
    fun rumoDaMotoVaiNoPedidoDoOsrm() {
        val http = FakeHttp()
        http.on(osrm, OSRM_CURTA)
        val r = RouteService.compute(http, fix(90.0), -22.8985, -43.1975)
        assertTrue(r is RouteResult.Success)
        assertEquals(1, http.requested.size)
        assertTrue(http.requested[0].endsWith("&bearings=90,60;"), http.requested[0])
    }

    @Test
    fun paradasVaoNoPedidoDoOsrm() {
        val http = FakeHttp()
        http.on(osrm, OSRM_CURTA)
        val r = RouteService.compute(http, fix(90.0), -22.8985, -43.1975, listOf(-22.899 to -43.198))
        assertTrue(r is RouteResult.Success)
        assertTrue(http.requested[0].contains(";-43.198000,-22.899000;"), http.requested[0])
        assertTrue(http.requested[0].endsWith("&bearings=90,60;;"), http.requested[0])
    }

    @Test
    fun rumoRejeitadoRepeteSemRumo() {
        val http =
            FakeOsrmHttp(
                HttpResult("""{"code":"NoSegment","message":"Could not find a matching segment"}""", null),
                HttpResult(OSRM_CURTA, null),
            )
        val r = RouteService.compute(http, fix(90.0), -22.8985, -43.1975)
        assertTrue(r is RouteResult.Success)
        assertEquals(2, http.requested.size)
        assertTrue(http.requested[0].contains("bearings="))
        assertTrue(!http.requested[1].contains("bearings"))
    }

    @Test
    fun falhaDeRedeComRumoRepeteSemRumo() {
        val http = FakeOsrmHttp(HttpResult(null, "timeout"), HttpResult(OSRM_CURTA, null))
        assertTrue(RouteService.compute(http, fix(10.0), -22.8985, -43.1975) is RouteResult.Success)
        assertEquals(2, http.requested.size)
        assertTrue(!http.requested[1].contains("bearings"))
    }

    @Test
    fun semRumoVaiDiretoSemBearings() {
        val http = FakeHttp()
        http.on(osrm, OSRM_CURTA)
        assertTrue(RouteService.compute(http, fix(-1.0), -22.8985, -43.1975) is RouteResult.Success)
        assertEquals(1, http.requested.size)
        assertTrue(!http.requested[0].contains("bearings"))
    }

    @Test
    fun falhaNasDuasDevolveErroLegivelSemLancar() {
        val http = FakeHttp()
        http.fail(osrm, "sem rede")
        val r = RouteService.compute(http, fix(90.0), -22.8985, -43.1975)
        assertTrue(r is RouteResult.Failure)
        assertTrue(r.message.contains("sem rede"))
        assertEquals(2, http.requested.size)
    }

    @Test
    fun respostaLixoNuncaLanca() {
        val http = FakeHttp()
        http.on(osrm, "<html>502</html>")
        assertTrue(RouteService.compute(http, fix(90.0), -22.8985, -43.1975) is RouteResult.Failure)
    }

    @Test
    fun todaChamadaTemTimeout() {
        val http = FakeOsrmHttp(HttpResult(null, "timeout"), HttpResult(OSRM_CURTA, null))
        val log = TimeoutLog(http)
        RouteService.compute(log, fix(90.0), -22.8985, -43.1975)
        assertEquals(listOf(8000, 8000), log.timeouts)
    }

    @Test
    fun destinoForaDaFaixaNaoChamaARede() {
        val http = FakeHttp()
        assertTrue(RouteService.compute(http, fix(90.0), 91.0, 0.0) is RouteResult.Failure)
        assertTrue(RouteService.compute(http, fix(90.0), Double.NaN, 0.0) is RouteResult.Failure)
        assertTrue(http.requested.isEmpty())
    }
}
