package br.com.cowdash.heart.pod

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeLog
import br.com.cowdash.heart.fakes.FakePodTransport
import br.com.cowdash.heart.fakes.FakeScheduler
import br.com.cowdash.heart.nav.NavState
import br.com.cowdash.heart.platform.PodWrite
import br.com.cowdash.heart.platform.TimeOfDay
import br.com.cowdash.heart.protocol.pod.PodProtocol
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private class Events : PodEvents {
    val states = mutableListOf<Int>()
    var needPin = 0
    var paired = 0
    var lost = 0
    val reconnects = mutableListOf<String>()

    override fun onState(state: Int) {
        states.add(state)
    }

    override fun onNeedPin() {
        needPin++
    }

    override fun onPaired() {
        paired++
    }

    override fun onPairingLost() {
        lost++
    }

    override fun onReconnect(reason: String) {
        reconnects.add(reason)
    }
}

class PodLinkTest {
    private val transport = FakePodTransport()
    private val scheduler = FakeScheduler()
    private val clock = FakeClock(ms = 100_000)
    private val log = FakeLog()
    private val events = Events()
    private val link = PodLink(transport, scheduler, clock, log, events)
    private var conn = 0

    private val nav =
        NavState(
            maneuver = 20,
            roundaboutExit = 255,
            metersToTurn = 300,
            metersLeft = 5000,
            eta = "1030",
            remaining = "000100",
            remainingUnit = 48,
            street = null,
        )

    /** Devolve o retorno de cada escrita até a fila esvaziar. */
    private fun drain() {
        var seen = -1
        while (transport.written.size != seen) {
            seen = transport.written.size
            link.writeDone(conn, 0)
        }
    }

    private fun pass(ms: Long) {
        clock.ms += ms
        scheduler.advance(ms)
        drain()
    }

    private fun heads() = transport.written.map { it[0].toInt() and 0xFF }

    private fun connectPaired() {
        conn = link.connected(paired = true)
        pass(700)
    }

    @Test
    fun `entrada sem pin manda resume relogio e pings e fica conectado`() {
        connectPaired()
        assertEquals(listOf(0x21, 0x50, 0x03, 0x03, 0x03), heads())
        assertContentEquals(PodProtocol.resume(), transport.written[0])
        assertContentEquals(PodProtocol.clock(9, 5), transport.written[1])
        assertEquals(PodState.CONNECTED, link.state)
        assertEquals(listOf(PodState.CONNECTING.ordinal, PodState.CONNECTED.ordinal), events.states)
    }

    @Test
    fun `tripper novo mostra o pin e espera`() {
        conn = link.connected(paired = false)
        drain()
        assertContentEquals(PodProtocol.showPin(), transport.written[0])
        assertEquals(PodState.WAITING_PIN, link.state)
        assertEquals(1, events.needPin)
    }

    @Test
    fun `pin enviado conecta e so pareia depois de 3 s`() {
        conn = link.connected(paired = false)
        drain()
        link.sendPin("12 34a56")
        pass(300)
        assertContentEquals(PodProtocol.pin("123456"), transport.written[1])
        assertEquals(PodState.CONNECTED, link.state)
        assertEquals(0, events.paired)
        pass(2_800)
        link.tick()
        assertEquals(1, events.paired)
        link.tick()
        assertEquals(1, events.paired)
    }

    @Test
    fun `pin vazio ou fora de hora e ignorado`() {
        conn = link.connected(paired = false)
        drain()
        link.sendPin("  ")
        assertEquals(1, transport.written.size)
        connectPaired()
        val n = transport.written.size
        link.sendPin("1234")
        assertEquals(n, transport.written.size)
    }

    @Test
    fun `queda antes de confirmar o pin nao pareia`() {
        conn = link.connected(paired = false)
        drain()
        link.sendPin("1234")
        pass(300)
        pass(1_000)
        link.disconnected(19, podDropped = true)
        pass(5_000)
        assertEquals(0, events.paired)
        assertTrue(log.lines.any { it.contains("antes de confirmar o PIN") })
    }

    @Test
    fun `tres quedas rapidas depois do resume perdem o pareamento`() {
        repeat(2) {
            conn = link.connected(paired = true)
            pass(1_000)
            link.disconnected(19, podDropped = true)
            assertEquals(0, events.lost)
        }
        conn = link.connected(paired = true)
        pass(1_000)
        link.disconnected(19, podDropped = true)
        assertEquals(1, events.lost)
    }

    @Test
    fun `espera pela nova busca dobra a cada falha e zera depois de 10 s conectado`() {
        conn = link.connected(paired = true)
        assertEquals(1_000L, link.disconnected(19, podDropped = true))
        conn = link.connected(paired = true)
        assertEquals(2_000L, link.disconnected(8, podDropped = true))
        assertEquals(4_000L, link.disconnected(8, podDropped = true))
        connectPaired()
        pass(10_000)
        link.tick()
        conn = link.connected(paired = true)
        assertEquals(3_000L, link.disconnected(8, podDropped = false))
    }

    @Test
    fun `em repouso manda o ping a cada 2 s e o relogio so na troca de minuto`() {
        connectPaired()
        transport.written.clear()
        pass(2_000)
        link.tick()
        drain()
        assertEquals(listOf(0x03), heads())
        clock.time = TimeOfDay(9, 6, 0)
        pass(2_000)
        link.tick()
        drain()
        assertEquals(listOf(0x03, 0x50, 0x03), heads())
        assertContentEquals(PodProtocol.clock(9, 6), transport.written[1])
    }

    @Test
    fun `com a bussola ligada em repouso manda a bussola em vez do relogio`() {
        link.setCompassWhenIdle(true)
        connectPaired()
        link.setBearing(90f)
        drain()
        val last = transport.written.last()
        assertEquals(0x41, last[2].toInt() and 0xFF)
        assertContentEquals(PodProtocol.compass(90f, false), last)
    }

    @Test
    fun `com rota manda a seta e so repete a cada 2 s`() {
        connectPaired()
        transport.written.clear()
        link.setNav(nav)
        drain()
        assertEquals(1, transport.written.size)
        assertContentEquals(PodProtocol.navigation(0x14, 300, 5000, -1, false), transport.written[0])
        link.setNav(nav)
        drain()
        assertEquals(1, transport.written.size)
        pass(2_000)
        link.tick()
        drain()
        assertEquals(2, transport.written.size)
    }

    @Test
    fun `fim da rota volta ao relogio`() {
        connectPaired()
        link.setNav(nav)
        drain()
        transport.written.clear()
        link.clearNav()
        drain()
        assertEquals(listOf(0x03), heads()) // mesmo minuto: só o sinal de vida
    }

    @Test
    fun `manobra sem icone conhecido mantem o anterior`() {
        connectPaired()
        link.setNav(nav)
        drain()
        link.setNav(nav.copy(maneuver = 99, metersToTurn = 250))
        drain()
        assertEquals(0x14, transport.written.last()[2].toInt() and 0xFF)
    }

    @Test
    fun `chegada numa parada do meio da rota usa o icone de parada`() {
        connectPaired()
        link.setStopAhead(true)
        link.setNav(nav.copy(maneuver = 0))
        drain()
        assertEquals(PodProtocol.ICON_STOP, transport.written.last()[2].toInt() and 0xFF)
    }

    @Test
    fun `radar a ate 300 m aparece na tela`() {
        connectPaired()
        link.setRadar(200)
        link.setNav(nav)
        drain()
        assertEquals(PodProtocol.ICON_RADAR, transport.written.last()[7].toInt() and 0xFF)
    }

    @Test
    fun `gps perdido por mais de 10 s mostra o alerta de sinal`() {
        connectPaired()
        link.setPosition(-23.0, -43.0, clock.ms)
        link.setNav(nav)
        drain()
        assertEquals(0x14, transport.written.last()[2].toInt() and 0xFF)
        pass(10_001)
        link.tick()
        drain()
        assertEquals(PodProtocol.ICON_GPS_LOST, transport.written.last()[2].toInt() and 0xFF)
        link.setPosition(-23.0, -43.0, clock.ms)
        link.setNav(nav)
        drain()
        assertEquals(0x14, transport.written.last()[2].toInt() and 0xFF)
    }

    @Test
    fun `bateria fraca pisca 3 s a cada 10 minutos`() {
        connectPaired()
        link.setBattery(10)
        link.setNav(nav)
        drain()
        assertEquals(PodProtocol.ICON_BATTERY, transport.written.last()[2].toInt() and 0xFF)
        pass(3_001)
        link.tick()
        drain()
        assertEquals(0x14, transport.written.last()[2].toInt() and 0xFF)
        pass(10 * 60_000L)
        link.tick()
        drain()
        assertEquals(PodProtocol.ICON_BATTERY, transport.written.last()[2].toInt() and 0xFF)
        link.setBattery(-1)
        link.setNav(nav.copy(metersToTurn = 10))
        drain()
        assertEquals(0x14, transport.written.last()[2].toInt() and 0xFF)
    }

    @Test
    fun `ligacao troca a tela pelo icone e ao encerrar volta a tela`() {
        connectPaired()
        link.setNav(nav)
        drain()
        transport.written.clear()
        link.setCall(true)
        drain()
        assertContentEquals(PodProtocol.callIcon(), transport.written[0])
        link.setNav(nav.copy(metersToTurn = 100))
        drain()
        assertEquals(1, transport.written.size) // com ligação a seta não atropela o ícone
        pass(2_000)
        link.tick()
        drain()
        assertContentEquals(PodProtocol.callIcon(), transport.written[1])
        link.setCall(false)
        drain()
        assertEquals(0x14, transport.written.last()[2].toInt() and 0xFF)
    }

    @Test
    fun `de noite o brilho vai no byte de intensidade`() {
        connectPaired()
        clock.epoch = 1_767_322_800_000 // 2026-01-02 03:00 UTC: meia-noite no Rio
        link.setPosition(-23.0, -43.0, clock.ms)
        link.setNav(nav)
        drain()
        assertContentEquals(PodProtocol.navigation(0x14, 300, 5000, -1, true), transport.written.last())
    }

    @Test
    fun `sem gps a hora local decide a noite`() {
        clock.time = TimeOfDay(22, 0, 0)
        connectPaired()
        link.setNav(nav)
        drain()
        assertContentEquals(PodProtocol.navigation(0x14, 300, 5000, -1, true), transport.written.last())
    }

    @Test
    fun `conectando por mais de 15 s pede para reconectar`() {
        conn = link.connected(paired = false)
        link.disconnected(0, podDropped = false)
        conn = link.connected(paired = true)
        transport.next.addAll(List(100) { PodWrite.BUSY })
        clock.ms += 15_001
        link.tick()
        assertEquals(1, events.reconnects.size)
    }

    @Test
    fun `escrita com erro permanente pede para reconectar`() {
        conn = link.connected(paired = true)
        transport.next.add(PodWrite.FATAL)
        link.setNav(nav)
        pass(700)
        assertTrue(events.reconnects.isNotEmpty())
    }

    @Test
    fun `retorno de conexao velha nao libera a fila nova`() {
        connectPaired()
        val old = conn
        link.disconnected(8, podDropped = false)
        conn = link.connected(paired = true)
        val before = transport.written.size
        link.writeDone(old, 0)
        assertEquals(before, transport.written.size)
        assertFalse(old == conn)
    }

    @Test
    fun `depois da queda as tarefas do handshake velho nao rodam`() {
        conn = link.connected(paired = true)
        link.disconnected(8, podDropped = false)
        pass(1_000)
        assertEquals(listOf(0x21), heads())
        assertEquals(PodState.SCANNING, link.state)
    }

    @Test
    fun `parar desliga o pod`() {
        connectPaired()
        link.stop()
        assertEquals(PodState.OFF, link.state)
        assertEquals(PodState.OFF.ordinal, events.states.last())
    }
}
