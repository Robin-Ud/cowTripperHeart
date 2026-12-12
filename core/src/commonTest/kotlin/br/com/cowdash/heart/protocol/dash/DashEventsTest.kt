package br.com.cowdash.heart.protocol.dash

import br.com.cowdash.heart.fakes.FakeCrypto
import br.com.cowdash.heart.fakes.FakeLog
import br.com.cowdash.heart.fakes.FakeTransport
import br.com.cowdash.heart.platform.TimeOfDay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DashEventsTest {
    private class Recorder : DashSessionEvents {
        val buttons = mutableListOf<Int>()
        val modes = mutableListOf<Boolean>()
        val pois = mutableListOf<Pair<Int, Int>>()

        override fun onAuthenticated() = Unit

        override fun onAuthRejected(
            code: Int,
            attempt: Int,
            retrying: Boolean,
        ) = Unit

        override fun onButton(code: Int) {
            buttons.add(code)
        }

        override fun onScreenMode(digital: Boolean) {
            modes.add(digital)
        }

        override fun onPoi(
            first: Int,
            type: Int,
        ) {
            pois.add(first to type)
        }
    }

    private val transport = FakeTransport()
    private val log = FakeLog()
    private val events = Recorder()
    private val session = DashSession(FakeCrypto(), DashSender(transport, log), log, events)

    private fun event(
        id: Int,
        vararg data: Int,
    ) = session.handle(Tlv(9, id, ByteArray(data.size) { data[it].toByte() }), TimeOfDay(9, 5, 7))

    private fun sentTlvs() = transport.sent.map { f -> DashFrame.parse(f).drop(1).map { it.toString() } }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `botao com eco manda 06 80 com o codigo e avisa`() {
        event(0, 5)
        assertEquals(listOf(listOf("06 80 [05]")), sentTlvs())
        assertEquals(listOf(5), events.buttons)
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `todos os botoes do conjunto de eco sao ecoados`() {
        for (code in ECHO_BUTTONS) event(0, code)
        assertEquals(ECHO_BUTTONS.size, transport.sent.size)
    }

    // comportamento atual; não mudar sem testar na moto (23 atender e 24 música não têm eco)
    @Test
    fun `botao sem eco avisa mas nao responde`() {
        event(0, 23)
        event(0, 24)
        assertTrue(transport.sent.isEmpty())
        assertEquals(listOf(23, 24), events.buttons)
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `sincronia id 4 manda 06 12 e depois 06 11`() {
        event(4, 0x55)
        assertEquals(listOf(listOf("06 12 [55]"), listOf("06 11 [55]")), sentTlvs())
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `sincronia id 6 manda 06 11 e depois 06 12`() {
        event(6, 0x55)
        assertEquals(listOf(listOf("06 11 [55]"), listOf("06 12 [55]")), sentTlvs())
    }

    @Test
    fun `sincronia com valor diferente de 55 e ignorada`() {
        event(4, 0xAA)
        event(6, 0)
        assertTrue(transport.sent.isEmpty())
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `id 5 com valor 1 manda 06 0E`() {
        event(5, 1)
        event(5, 2)
        assertEquals(listOf(listOf("06 0E [55]")), sentTlvs())
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `id 10 manda 06 80 igual a 10`() {
        event(10, 0x55)
        assertEquals(listOf(listOf("06 80 [0A]")), sentTlvs())
    }

    // comportamento atual; não mudar sem testar na moto (09 07 = AA digital, 55 analógico)
    @Test
    fun `modo de tela digital e analogico`() {
        event(7, 0xAA)
        event(7, 0x55)
        assertEquals(listOf(true, false), events.modes)
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `poi avisa com primeiro byte e tipo`() {
        event(3, 0xAA, 2)
        event(3, 4, 7)
        assertEquals(listOf(0xAA to 2, 4 to 7), events.pois)
    }

    @Test
    fun `poi truncado e ignorado`() {
        event(3, 0xAA)
        event(3)
        assertTrue(events.pois.isEmpty())
    }

    @Test
    fun `id desconhecido e evento vazio nao quebram`() {
        event(99, 1)
        event(0)
        event(4)
        event(200)
        assertTrue(transport.sent.isEmpty())
        assertTrue(log.lines.any { it.contains("evento 09 63") })
        assertEquals(listOf(-1), events.buttons)
    }

    @Test
    fun `eventos de outros grupos nao disparam nada`() {
        session.handle(Tlv.ofByte(5, 0, 5), TimeOfDay(9, 5, 7))
        assertTrue(transport.sent.isEmpty())
        assertTrue(events.buttons.isEmpty())
    }
}
