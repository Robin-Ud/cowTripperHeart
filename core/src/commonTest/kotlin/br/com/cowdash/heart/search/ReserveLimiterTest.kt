package br.com.cowdash.heart.search

import br.com.cowdash.heart.fakes.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReserveLimiterTest {
    @Test
    fun primeiraConsultaNaoEspera() {
        val clock = FakeClock()
        ReserveLimiter(clock).waitTurn()
        assertTrue(clock.sleeps.isEmpty())
    }

    // revisão do #64: a pausa só separava as duas chamadas de uma busca; duas buscas seguidas também esperam
    @Test
    fun consultasSeguidasRespeitamOIntervaloDeUmSegundo() {
        val clock = FakeClock()
        val limiter = ReserveLimiter(clock)
        limiter.waitTurn()
        limiter.waitTurn()
        limiter.waitTurn()
        assertEquals(listOf(1000L, 1000L), clock.sleeps)
        assertEquals(2000L, clock.ms)
    }

    @Test
    fun soEsperaOQueFalta() {
        val clock = FakeClock()
        val limiter = ReserveLimiter(clock)
        limiter.waitTurn()
        clock.ms += 400
        limiter.waitTurn()
        assertEquals(listOf(600L), clock.sleeps)
    }

    @Test
    fun passadoOIntervaloNaoEspera() {
        val clock = FakeClock()
        val limiter = ReserveLimiter(clock)
        limiter.waitTurn()
        clock.ms += 5000
        limiter.waitTurn()
        assertTrue(clock.sleeps.isEmpty())
    }

    @Test
    fun relogioQueVoltaNaoDormeMaisQueOIntervalo() {
        val clock = FakeClock(ms = 10_000)
        val limiter = ReserveLimiter(clock)
        limiter.waitTurn()
        clock.ms = 0
        limiter.waitTurn()
        assertEquals(listOf(1000L), clock.sleeps)
    }

    @Test
    fun instanciasNaoDividemEstado() {
        val clock = FakeClock()
        ReserveLimiter(clock).waitTurn()
        ReserveLimiter(clock).waitTurn()
        assertTrue(clock.sleeps.isEmpty())
    }
}
