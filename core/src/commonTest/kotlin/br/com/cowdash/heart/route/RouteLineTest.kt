package br.com.cowdash.heart.route

import br.com.cowdash.heart.nav.latOf
import br.com.cowdash.heart.nav.lonOf
import br.com.cowdash.heart.nav.syntheticRoute
import kotlin.test.Test
import kotlin.test.assertEquals

class RouteLineTest {
    private val route = syntheticRoute()
    private val line = RouteLine(route)

    @Test
    fun `acumulado cresce até o comprimento da rota`() {
        assertEquals(0.0, line.cum[0])
        assertEquals(3000.0, line.totalM, 15.0)
        assertEquals(1000.0, line.cum[10], 5.0)
    }

    @Test
    fun `locate acha os metros e a distância à linha`() {
        val hit = line.locate(latOf(300.0), lonOf(10.0))
        assertEquals(300.0, hit.alongM, 3.0)
        assertEquals(10.0, hit.distM, 1.0)
    }

    @Test
    fun `locate na segunda perna soma o trecho anterior`() {
        val hit = line.locate(latOf(1000.0), lonOf(500.0))
        assertEquals(1500.0, hit.alongM, 5.0)
        assertEquals(0.0, hit.distM, 1.0)
    }

    @Test
    fun `locate respeita a janela a partir do índice`() {
        // a rota tem 31 pontos: do índice 0 a janela cobre tudo; longe do fim ainda acha o ponto
        val hit = line.locate(latOf(2000.0), lonOf(1000.0), fromIndex = 25)
        assertEquals(3000.0, hit.alongM, 15.0)
    }

    @Test
    fun `pointAt devolve posição e rumo do trecho`() {
        val norte = line.pointAt(500.0)
        assertEquals(latOf(500.0), norte.lat, 1e-5)
        assertEquals(0.0, norte.bearing, 0.5)
        val leste = line.pointAt(1500.0)
        assertEquals(lonOf(500.0), leste.lon, 1e-5)
        assertEquals(90.0, leste.bearing, 0.5)
    }

    @Test
    fun `pointAt prende nas pontas`() {
        assertEquals(latOf(0.0), line.pointAt(-50.0).lat, 1e-6)
        assertEquals(latOf(2000.0), line.pointAt(99_999.0).lat, 1e-4)
    }

    @Test
    fun `pointAt pula pontos repetidos`() {
        val r =
            Route(
                lats = doubleArrayOf(latOf(0.0), latOf(100.0), latOf(100.0), latOf(200.0)),
                lons = DoubleArray(4) { lonOf(0.0) },
                steps = emptyList(),
                durationS = 10.0,
                distanceM = 200.0,
            )
        val p = RouteLine(r).pointAt(100.0)
        assertEquals(0.0, p.bearing, 0.5)
        assertEquals(latOf(100.0), p.lat, 1e-5)
    }
}
