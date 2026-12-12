package br.com.cowdash.heart.nav

import br.com.cowdash.heart.fakes.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReroutingTest {
    private val clock = FakeClock()
    private val rerouting = Rerouting(clock)
    private val off = 200.0
    private val on = 5.0

    private fun leitura(dist: Double?): Boolean {
        clock.ms += 1_000
        return rerouting.shouldReroute(dist)
    }

    /** Anda fora da linha até pedir recálculo; devolve o tempo gasto em ms. */
    private fun ateRecalcular(): Long {
        val inicio = clock.ms
        repeat(200) {
            if (leitura(off)) return clock.ms - inicio
        }
        error("nunca pediu recálculo")
    }

    @Test
    fun `fora da linha só vale com 3 leituras e 4 s`() {
        rerouting.routeArrived()
        clock.ms = 20_000
        assertFalse(rerouting.shouldReroute(off))
        assertFalse(leitura(off))
        assertFalse(leitura(off)) // 3 leituras, só 2 s
        assertFalse(leitura(off)) // 3 s
        assertTrue(leitura(off)) // 4 s
    }

    @Test
    fun `um pulo de gps isolado não recalcula`() {
        rerouting.routeArrived()
        clock.ms = 20_000
        assertFalse(rerouting.shouldReroute(off))
        repeat(30) {
            assertFalse(leitura(on))
            assertFalse(leitura(off))
        }
    }

    @Test
    fun `leituras rápidas demais não bastam, mesmo passando de 4 s`() {
        rerouting.routeArrived()
        clock.ms = 20_000
        assertFalse(rerouting.shouldReroute(off))
        clock.ms += 5_000
        assertFalse(rerouting.shouldReroute(off)) // 2 leituras apenas
    }

    @Test
    fun `espera cresce 8, 16, 32, 60 s a cada desvio seguido`() {
        rerouting.routeArrived()
        clock.ms = 20_000
        ateRecalcular() // primeiro: confirma em 4 s
        for (esperaS in listOf(8L, 16L, 32L, 60L, 60L)) {
            assertEquals((esperaS + 1) * 1_000, ateRecalcular(), "espera de $esperaS s")
        }
    }

    @Test
    fun `espera zera depois de 30 s seguidos na linha`() {
        rerouting.routeArrived()
        clock.ms = 20_000
        repeat(5) { ateRecalcular() }
        repeat(33) { assertFalse(leitura(on)) }
        // zerou: de volta a 4 s de confirmação (5 leituras) e espera de 8 s, já vencida
        assertEquals(5_000L, ateRecalcular())
    }

    @Test
    fun `20 s na linha não zeram a espera`() {
        rerouting.routeArrived()
        clock.ms = 20_000
        repeat(5) { ateRecalcular() }
        repeat(20) { assertFalse(leitura(on)) }
        // ainda esperando 60 s desde o último recálculo (20 s na linha + 41 s fora)
        assertEquals(41_000L, ateRecalcular())
    }

    @Test
    fun `sem linha pede cálculo na hora e depois respeita a espera`() {
        assertTrue(rerouting.shouldReroute(null))
        assertFalse(leitura(null))
        clock.ms += 7_000
        assertFalse(rerouting.shouldReroute(null))
        clock.ms += 2_000
        assertTrue(rerouting.shouldReroute(null))
    }
}
