package br.com.cowdash.heart.nav

import br.com.cowdash.heart.platform.TimeOfDay
import br.com.cowdash.heart.route.Route
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteGuideTest {
    private val now = TimeOfDay(9, 5, 7)

    private fun at(
        guide: RouteGuide,
        x: Double,
        y: Double,
    ): GuideUpdate = assertNotNull(guide.update(latOf(y), lonOf(x), now))

    @Test
    fun `no começo o próximo passo é a curva à direita, com os totais da rota`() {
        val u = at(RouteGuide(syntheticRoute()), 0.0, 0.0)
        val s = u.navState
        assertEquals(21, s.maneuver)
        assertEquals(255, s.roundaboutExit)
        assertEquals(1000.0, s.metersToTurn.toDouble(), 3.0)
        assertEquals(3000.0, s.metersLeft.toDouble(), 5.0)
        assertEquals("Rua B", s.street)
        assertEquals(3000.0, u.remainingM, 5.0)
        assertEquals(0.0, u.lineDistM, 0.5)
    }

    @Test
    fun `tempo restante e chegada saem da duração da rota`() {
        val s = at(RouteGuide(syntheticRoute()), 0.0, 0.0).navState
        // 3000 m em 300 s: começo = 5 min; 09:05:07 + 5 min = 09:10
        // o traçado mede ~3000 m e os segundos são truncados (299 s dá 4 min); o campo não tem segundos
        assertTrue(s.remaining == "000500" || s.remaining == "000400", s.remaining)
        assertEquals(32, s.remainingUnit)
        assertEquals("0910", s.eta)
        // restando 1000 m = 100 s: o campo mostra 1 min; 09:05:07 + 100 s = 09:06
        val meio = at(RouteGuide(syntheticRoute()), 1000.0, 1000.0).navState
        assertEquals("000100", meio.remaining)
        assertEquals("0906", meio.eta)
    }

    @Test
    fun `distância até a manobra diminui ao andar`() {
        val guide = RouteGuide(syntheticRoute())
        var anterior = Int.MAX_VALUE
        for (y in listOf(0.0, 200.0, 500.0, 800.0, 950.0)) {
            val s = at(guide, 0.0, y).navState
            assertEquals(21, s.maneuver)
            assertTrue(s.metersToTurn < anterior, "y=$y: ${s.metersToTurn} não é menor que $anterior")
            anterior = s.metersToTurn
        }
        assertEquals(50.0, anterior.toDouble(), 3.0)
    }

    @Test
    fun `passa da curva e o passo avança para a rotatória, com saída`() {
        val guide = RouteGuide(syntheticRoute())
        at(guide, 0.0, 900.0)
        val s = at(guide, 0.0, 1000.0).navState
        assertEquals(49, s.maneuver)
        assertEquals(2, s.roundaboutExit)
        assertEquals("Praça", s.street)
        assertEquals(500.0, s.metersToTurn.toDouble(), 5.0)
        val depois = at(guide, 700.0, 1000.0).navState
        assertEquals(20, depois.maneuver)
        assertEquals(255, depois.roundaboutExit)
        assertEquals(300.0, depois.metersToTurn.toDouble(), 5.0)
    }

    @Test
    fun `saída só vale para rotatória, nunca para curva`() {
        // a curva à direita do exemplo traz exit=3 no passo; o código 21 não pode levar a saída
        assertEquals(255, at(RouteGuide(syntheticRoute()), 0.0, 100.0).navState.roundaboutExit)
    }

    @Test
    fun `perto do fim o passo é a chegada e o restante nunca é negativo`() {
        val guide = RouteGuide(syntheticRoute())
        val u = at(guide, 1000.0, 1995.0)
        assertEquals(0, u.navState.maneuver)
        assertTrue(u.remainingM < 25)
        // além do fim da linha
        val alem = at(guide, 1000.0, 2500.0)
        assertTrue(alem.navState.metersToTurn >= 0)
        assertTrue(alem.navState.metersLeft >= 0)
        assertTrue(alem.remainingM >= 0.0)
        assertEquals("000000", alem.navState.remaining)
    }

    @Test
    fun `fora da linha informa a distância`() {
        val u = at(RouteGuide(syntheticRoute()), 200.0, 500.0)
        assertEquals(200.0, u.lineDistM, 3.0)
    }

    @Test
    fun `rota sem passos não lança e devolve nulo`() {
        assertNull(RouteGuide(syntheticRoute(withSteps = false)).update(latOf(0.0), lonOf(0.0), now))
    }

    @Test
    fun `posição inválida devolve nulo`() {
        assertNull(RouteGuide(syntheticRoute()).update(Double.NaN, lonOf(0.0), now))
    }

    @Test
    fun `linha de dois pontos funciona`() {
        val r =
            Route(
                lats = doubleArrayOf(latOf(0.0), latOf(100.0)),
                lons = doubleArrayOf(lonOf(0.0), lonOf(0.0)),
                steps = syntheticRoute().steps.take(1),
                durationS = 10.0,
                distanceM = 100.0,
            )
        val u = RouteGuide(r).update(latOf(10.0), lonOf(0.0), now)
        assertNotNull(u)
        assertEquals(60, u.navState.maneuver)
    }
}
