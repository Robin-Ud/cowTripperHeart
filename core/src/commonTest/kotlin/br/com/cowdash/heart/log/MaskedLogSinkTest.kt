package br.com.cowdash.heart.log

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeLog
import br.com.cowdash.heart.platform.TimeOfDay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class MaskedLogSinkTest {
    @Test
    fun `mascara carimba grava no anel e repassa`() {
        val ring = LogRing(capacity = 10)
        val next = FakeLog()
        val sink = MaskedLogSink(ring, FakeClock(time = TimeOfDay(9, 5, 7)), next)
        sink.line("Pod AA:BB:CC:DD:5E:6F conectou")
        val esperado = "09:05:07 Pod **:**:**:**:5E:6F conectou"
        assertEquals(listOf(esperado), ring.lines())
        assertEquals(listOf(esperado), next.lines)
    }

    @Test
    fun `o texto bruto nunca chega ao anel nem ao destino`() {
        val ring = LogRing(capacity = 10)
        val next = FakeLog()
        val sink = MaskedLogSink(ring, FakeClock(), next)
        sink.line("10:20:30:40:00:01")
        assertFalse("10:20:30:40:00:01" in ring.history())
        assertFalse(next.lines.any { "10:20:30:40:00:01" in it })
    }

    @Test
    fun `funciona sem destino e com texto vazio`() {
        val ring = LogRing(capacity = 10)
        val sink = MaskedLogSink(ring, FakeClock(time = TimeOfDay(23, 59, 59)))
        sink.line("")
        assertEquals(listOf("23:59:59 "), ring.lines())
    }

    @Test
    fun `carimbo segue o relogio injetado`() {
        val clock = FakeClock(time = TimeOfDay(1, 2, 3))
        val ring = LogRing(capacity = 10)
        val sink = MaskedLogSink(ring, clock)
        sink.line("a")
        clock.time = TimeOfDay(4, 5, 6)
        sink.line("b")
        assertEquals(listOf("01:02:03 a", "04:05:06 b"), ring.lines())
    }
}
