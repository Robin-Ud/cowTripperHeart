package br.com.cowdash.heart.pod

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PodLinkStateTest {
    private val clock = FakeClock(ms = 1_000)
    private val log = FakeLog()
    private val s = PodLinkState(clock, log)

    private fun drop(afterMs: Long): Boolean {
        s.resumeSent()
        clock.ms += afterMs
        return s.dropRefusesResume()
    }

    @Test
    fun `comeca desligado`() {
        assertEquals(PodState.OFF, s.get())
    }

    @Test
    fun `tres quedas rapidas recusam o resume`() {
        assertFalse(drop(1_000))
        assertFalse(drop(1_000))
        assertTrue(drop(1_000))
    }

    @Test
    fun `queda lenta zera a contagem`() {
        assertFalse(drop(1_000))
        assertFalse(drop(10_000))
        assertFalse(drop(1_000))
        assertFalse(drop(1_000))
        assertTrue(drop(1_000))
    }

    @Test
    fun `queda sem resume nao zera a contagem`() {
        assertFalse(drop(1_000))
        clock.ms += 1_000
        assertFalse(s.dropRefusesResume())
        assertFalse(drop(1_000))
        assertTrue(drop(1_000))
    }

    @Test
    fun `transicao loga uma vez e o mesmo estado nao loga`() {
        s.set(PodState.SCANNING)
        assertEquals(listOf("Pod: desligado → procurando"), log.lines)
        clock.ms += 5_000
        s.set(PodState.SCANNING)
        assertEquals(1, log.lines.size)
    }

    @Test
    fun `motivos da queda`() {
        assertEquals("sinal perdido: fora de alcance ou moto desligada", PodLinkState.dropReason(8))
        assertEquals("o Tripper fechou", PodLinkState.dropReason(19))
        assertEquals("motivo desconhecido", PodLinkState.dropReason(999))
    }

    @Test
    fun `conectando estoura so depois de 15 s`() {
        clock.ms = 0
        s.set(PodState.CONNECTING)
        clock.ms = 15_000
        assertFalse(s.connectingTimedOut())
        clock.ms = 15_001
        assertTrue(s.connectingTimedOut())
    }

    @Test
    fun `outros estados nunca estouram`() {
        for (st in listOf(PodState.CONNECTED, PodState.WAITING_PIN, PodState.SCANNING)) {
            clock.ms = 0
            s.set(PodState.OFF)
            s.set(st)
            clock.ms = 1_000_000
            assertFalse(s.connectingTimedOut(), st.name)
        }
    }

    @Test
    fun `voltar a conectando reinicia a contagem`() {
        clock.ms = 0
        s.set(PodState.CONNECTING)
        clock.ms = 14_000
        s.set(PodState.SCANNING)
        clock.ms = 20_000
        s.set(PodState.CONNECTING)
        clock.ms = 34_000
        assertFalse(s.connectingTimedOut())
        clock.ms = 35_001
        assertTrue(s.connectingTimedOut())
    }

    @Test
    fun `pin confirma uma vez depois de 3 s conectado`() {
        s.set(PodState.WAITING_PIN)
        s.pinSent()
        s.set(PodState.CONNECTED)
        clock.ms += 2_999
        assertFalse(s.pinConfirmed())
        clock.ms += 1
        assertTrue(s.pinConfirmed())
        assertFalse(s.pinConfirmed())
        assertFalse(s.pinDropped())
    }

    @Test
    fun `queda antes de confirmar descarta o pin`() {
        s.set(PodState.WAITING_PIN)
        s.pinSent()
        s.set(PodState.CONNECTED)
        clock.ms += 1_000
        assertTrue(s.pinDropped())
        assertFalse(s.pinDropped())
        clock.ms += 10_000
        assertFalse(s.pinConfirmed())
    }

    @Test
    fun `pin enviado com o relogio em zero tambem confirma`() {
        clock.ms = 0
        s.set(PodState.CONNECTED)
        s.pinSent()
        clock.ms = 3_000
        assertTrue(s.pinConfirmed())
    }

    @Test
    fun `connectedFor so vale conectado ha tempo suficiente`() {
        assertFalse(s.connectedFor(10_000))
        s.set(PodState.SCANNING)
        clock.ms += 20_000
        assertFalse(s.connectedFor(10_000))
        s.set(PodState.CONNECTED)
        clock.ms += 9_999
        assertFalse(s.connectedFor(10_000))
        clock.ms += 1
        assertTrue(s.connectedFor(10_000))
    }
}
