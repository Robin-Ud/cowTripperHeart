package br.com.cowdash.heart.nav

import br.com.cowdash.heart.fakes.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteTrackerTest {
    private val clock = FakeClock()
    private val tracker = RouteTracker(clock)

    private fun comRota() {
        tracker.setDestination(latOf(2000.0), lonOf(1000.0))
        assertTrue(tracker.deliver(tracker.newRequestId(), syntheticRoute()))
    }

    @Test
    fun `sem destino não faz nada`() {
        val r = tracker.onPosition(latOf(0.0), lonOf(0.0))
        assertEquals(TrackResult(arrived = false, needsRoute = false, navState = null), r)
    }

    @Test
    fun `sem rota pede cálculo, uma vez por espera`() {
        tracker.setDestination(latOf(2000.0), lonOf(1000.0))
        val primeira = tracker.onPosition(latOf(0.0), lonOf(0.0))
        assertTrue(primeira.needsRoute)
        assertNull(primeira.navState)
        clock.ms += 1_000
        assertFalse(tracker.onPosition(latOf(0.0), lonOf(0.0)).needsRoute)
        clock.ms += 8_000
        assertTrue(tracker.onPosition(latOf(0.0), lonOf(0.0)).needsRoute)
    }

    @Test
    fun `com rota na linha entrega o passo e não pede cálculo`() {
        comRota()
        clock.ms = 20_000
        val r = tracker.onPosition(latOf(300.0), lonOf(0.0))
        assertFalse(r.arrived)
        assertFalse(r.needsRoute)
        assertEquals(21, assertNotNull(r.navState).maneuver)
    }

    @Test
    fun `chegou ao destino a menos de 40 m e limpa tudo`() {
        comRota()
        val r = tracker.onPosition(latOf(1970.0), lonOf(1000.0))
        assertTrue(r.arrived)
        assertFalse(r.needsRoute)
        assertNull(r.navState)
        // depois de chegar não há mais destino
        assertEquals(TrackResult(false, false, null), tracker.onPosition(latOf(0.0), lonOf(0.0)))
    }

    @Test
    fun `chegou pelo fim do traçado quando o destino cai longe da rua`() {
        tracker.setDestination(latOf(2100.0), lonOf(1000.0))
        assertTrue(tracker.deliver(tracker.newRequestId(), syntheticRoute()))
        // a 110 m do destino (longe dos 40 m), mas a 10 m do fim da linha
        val r = tracker.onPosition(latOf(1990.0), lonOf(1000.0))
        assertTrue(r.arrived)
    }

    @Test
    fun `perto do fim mas fora da linha não conta como chegada`() {
        tracker.setDestination(latOf(2300.0), lonOf(1000.0))
        assertTrue(tracker.deliver(tracker.newRequestId(), syntheticRoute()))
        // restam ~10 m pelo traçado, mas a moto está a 80 m da linha
        assertFalse(tracker.onPosition(latOf(1990.0), lonOf(1080.0)).arrived)
    }

    // bug do histórico: retorno velho do OSRM sobrescrevia a rota nova
    @Test
    fun `retorno velho é ignorado e só a última requisição vale`() {
        tracker.setDestination(latOf(2000.0), lonOf(1000.0))
        val velha = tracker.newRequestId()
        val nova = tracker.newRequestId()
        assertTrue(tracker.deliver(nova, syntheticRoute()))
        assertFalse(tracker.deliver(velha, syntheticRoute(withSteps = false)))
        clock.ms = 20_000
        // a rota nova (com passos) continua valendo
        assertNotNull(tracker.onPosition(latOf(300.0), lonOf(0.0)).navState)
    }

    @Test
    fun `retorno velho não altera nada nem se chega primeiro`() {
        tracker.setDestination(latOf(2000.0), lonOf(1000.0))
        val velha = tracker.newRequestId()
        tracker.newRequestId()
        assertFalse(tracker.deliver(velha, syntheticRoute()))
        // continua sem rota: pede cálculo
        assertTrue(tracker.onPosition(latOf(0.0), lonOf(0.0)).needsRoute)
    }

    @Test
    fun `retorno depois de trocar o destino ou limpar é ignorado`() {
        tracker.setDestination(latOf(2000.0), lonOf(1000.0))
        val antes = tracker.newRequestId()
        tracker.setDestination(latOf(500.0), lonOf(0.0))
        assertFalse(tracker.deliver(antes, syntheticRoute()))
        val id = tracker.newRequestId()
        tracker.clear()
        assertFalse(tracker.deliver(id, syntheticRoute()))
    }

    // bug do histórico: recálculo lento depois de errar o caminho
    @Test
    fun `saiu da linha pede recálculo em cerca de 4 s`() {
        comRota()
        clock.ms = 20_000
        val fora = latOf(500.0) to lonOf(300.0)
        assertFalse(tracker.onPosition(fora.first, fora.second).needsRoute)
        var pediu = 0L
        for (s in 1..10) {
            clock.ms += 1_000
            if (tracker.onPosition(fora.first, fora.second).needsRoute) {
                pediu = clock.ms - 20_000
                break
            }
        }
        assertEquals(4_000L, pediu)
    }

    @Test
    fun `cada instância tem estado próprio`() {
        comRota()
        val outro = RouteTracker(clock)
        assertEquals(TrackResult(false, false, null), outro.onPosition(latOf(0.0), lonOf(0.0)))
    }

    @Test
    fun `posição inválida é ignorada`() {
        comRota()
        assertEquals(TrackResult(false, false, null), tracker.onPosition(Double.NaN, 0.0))
    }
}
