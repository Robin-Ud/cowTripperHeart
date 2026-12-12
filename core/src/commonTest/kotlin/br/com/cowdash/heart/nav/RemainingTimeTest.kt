package br.com.cowdash.heart.nav

import br.com.cowdash.heart.platform.TimeOfDay
import kotlin.test.Test
import kotlin.test.assertEquals

class RemainingTimeTest {
    @Test
    fun `campo em horas, minutos e dias`() {
        assertEquals("000000", field(0))
        assertEquals("000500", field(300))
        assertEquals("013000", field(5_400))
        assertEquals("230001", field(86_400 + 23 * 3_600))
    }

    @Test
    fun `dias limitados a 99 e negativo vira zero`() {
        assertEquals("000099", field(150 * 86_400))
        assertEquals("000000", field(-5))
    }

    @Test
    fun `unidade 48 dias, 16 horas, 32 minutos`() {
        assertEquals(32, unit(0))
        assertEquals(32, unit(3_599))
        assertEquals(16, unit(3_600))
        assertEquals(16, unit(86_399))
        assertEquals(48, unit(86_400))
    }

    @Test
    fun `chegada soma ao relógio`() {
        assertEquals("0910", eta(TimeOfDay(9, 5, 7), 300))
        assertEquals("0905", eta(TimeOfDay(9, 5, 7), 0))
    }

    @Test
    fun `chegada passa da meia-noite com módulo de 24 horas`() {
        assertEquals("0010", eta(TimeOfDay(23, 50, 0), 1_200))
        assertEquals("0000", eta(TimeOfDay(23, 59, 59), 1))
        assertEquals("2359", eta(TimeOfDay(23, 59, 0), 5 * 86_400))
    }
}
