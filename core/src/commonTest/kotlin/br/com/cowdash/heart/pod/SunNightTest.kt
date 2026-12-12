package br.com.cowdash.heart.pod

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SunNightTest {
    private val hour = 3_600_000L

    // 2026-06-01 00:00 UTC
    private val day0 = 20_605L * 86_400_000L

    @Test
    fun `meio dia utc na linha de greenwich é dia`() {
        assertFalse(SunNight.isNight(day0 + 12 * hour, 0.0, 0.0))
    }

    @Test
    fun `meia noite utc na linha de greenwich é noite`() {
        assertTrue(SunNight.isNight(day0, 0.0, 0.0))
    }

    @Test
    fun `rio ao meio dia local é dia e de madrugada é noite`() {
        assertFalse(SunNight.isNight(day0 + 15 * hour, -23.0, -43.0))
        assertTrue(SunNight.isNight(day0 + 3 * hour, -23.0, -43.0))
    }

    @Test
    fun `fuso muda o resultado na mesma hora utc`() {
        // 03:00 UTC: noite no Rio, dia em Tóquio (12h local)
        assertTrue(SunNight.isNight(day0 + 3 * hour, -23.0, -43.0))
        assertFalse(SunNight.isNight(day0 + 3 * hour, 35.7, 139.7))
    }

    @Test
    fun `instante antes de 1970 também funciona`() {
        assertTrue(SunNight.isNight(-hour, 0.0, 0.0))
        assertFalse(SunNight.isNight(-12 * hour, 0.0, 0.0))
    }

    @Test
    fun `dia do ano em datas conhecidas`() {
        assertEquals(1, SunNight.dayOfYear(20_454)) // 2026-01-01
        assertEquals(365, SunNight.dayOfYear(20_818)) // 2026-12-31
        assertEquals(1, SunNight.dayOfYear(0)) // 1970-01-01
        assertEquals(60, SunNight.dayOfYear(18_993 + 59)) // 2022-03-01, ano comum
    }

    @Test
    fun `dia do ano em ano bissexto`() {
        // 2028-01-01 = 21_184 dias; 2028-03-01 é o dia 61 (jan 31 + fev 29 + 1)
        assertEquals(1, SunNight.dayOfYear(21_184))
        assertEquals(61, SunNight.dayOfYear(21_184 + 60))
        assertEquals(366, SunNight.dayOfYear(21_184 + 365))
    }

    @Test
    fun `sem gps vale a hora local`() {
        assertTrue(SunNight.isNightByClock(18))
        assertTrue(SunNight.isNightByClock(23))
        assertTrue(SunNight.isNightByClock(0))
        assertTrue(SunNight.isNightByClock(5))
        assertFalse(SunNight.isNightByClock(6))
        assertFalse(SunNight.isNightByClock(12))
        assertFalse(SunNight.isNightByClock(17))
    }
}
