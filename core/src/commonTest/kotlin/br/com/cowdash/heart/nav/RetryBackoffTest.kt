package br.com.cowdash.heart.nav

import kotlin.test.Test
import kotlin.test.assertEquals

class RetryBackoffTest {
    private fun esperaSequencia(
        b: RetryBackoff,
        base: Long,
        vararg esperado: Long,
    ) {
        for (e in esperado) assertEquals(e, b.next(base))
    }

    @Test
    fun `base de um segundo dobra até o limite`() {
        esperaSequencia(RetryBackoff(), 1_000, 1_000, 2_000, 4_000, 8_000, 16_000, 30_000, 30_000)
    }

    @Test
    fun `base de três segundos dobra até o limite`() {
        esperaSequencia(RetryBackoff(), 3_000, 3_000, 6_000, 12_000, 24_000, 30_000)
    }

    @Test
    fun `reset volta para a base`() {
        val b = RetryBackoff()
        esperaSequencia(b, 1_000, 1_000, 2_000, 4_000)
        b.reset()
        assertEquals(0, b.failures)
        assertEquals(1_000, b.next(1_000))
    }

    @Test
    fun `conta as falhas`() {
        val b = RetryBackoff()
        assertEquals(0, b.failures)
        b.next(1_000)
        b.next(1_000)
        assertEquals(2, b.failures)
    }

    @Test
    fun `muitas falhas não estouram`() {
        val b = RetryBackoff()
        for (i in 0 until 100) {
            assertEquals(if (i == 0) 3_000L else minOf(30_000L, 3_000L shl minOf(i, 20)), b.next(3_000))
        }
    }
}
