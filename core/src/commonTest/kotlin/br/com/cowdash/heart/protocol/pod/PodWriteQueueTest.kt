package br.com.cowdash.heart.protocol.pod

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeLog
import br.com.cowdash.heart.fakes.FakePodTransport
import br.com.cowdash.heart.fakes.FakeScheduler
import br.com.cowdash.heart.platform.PodWrite
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PodWriteQueueTest {
    private val transport = FakePodTransport()
    private val scheduler = FakeScheduler()
    private val clock = FakeClock(ms = 1_000)
    private val log = FakeLog()
    private var fatals = 0
    private lateinit var q: PodWriteQueue

    private fun b(n: Int) = byteArrayOf(n.toByte())

    private fun busyAlways() {
        repeat(200) { transport.next.add(PodWrite.BUSY) }
    }

    @BeforeTest
    fun setUp() {
        q =
            PodWriteQueue(
                transport,
                scheduler,
                clock,
                log,
                object : PodFatal {
                    override fun onFatal(why: String) {
                        fatals++
                    }
                },
            )
        q.attach(A)
    }

    @Test
    fun `sai em ordem um de cada vez`() {
        q.enqueue(b(1), PodKind.OTHER)
        q.enqueue(b(2), PodKind.OTHER)
        q.enqueue(b(3), PodKind.OTHER)
        assertEquals(1, transport.written.size)
        assertContentEquals(b(1), transport.written[0])
        q.onWriteDone(A, 0)
        q.onWriteDone(A, 0)
        assertEquals(3, transport.written.size)
        assertContentEquals(b(2), transport.written[1])
        assertContentEquals(b(3), transport.written[2])
    }

    @Test
    fun `fila cheia descarta o mais antigo`() {
        q.enqueue(b(0), PodKind.OTHER)
        for (i in 1..PodWriteQueue.QUEUE_MAX + 2) q.enqueue(b(i), PodKind.OTHER)
        assertEquals(PodWriteQueue.QUEUE_MAX, q.size())
        q.onWriteDone(A, 0)
        assertContentEquals(b(3), transport.written[1])
    }

    @Test
    fun `sem conexao ignora`() {
        q.detach()
        q.enqueue(b(1), PodKind.OTHER)
        assertEquals(0, q.size())
        assertEquals(0, transport.written.size)
    }

    @Test
    fun `escrita presa destrava em 1500 ms`() {
        q.enqueue(b(1), PodKind.OTHER)
        q.enqueue(b(2), PodKind.OTHER)
        clock.ms += PodWriteQueue.WRITE_STUCK_MS
        q.checkStuck()
        assertEquals(1, transport.written.size)
        assertTrue(q.isWriting())
        clock.ms += 1
        q.checkStuck()
        assertEquals(2, transport.written.size)
        assertContentEquals(b(2), transport.written[1])
    }

    @Test
    fun `ocupado devolve o pacote e agenda repeticao`() {
        busyAlways()
        q.enqueue(b(1), PodKind.OTHER)
        q.enqueue(b(2), PodKind.OTHER)
        assertFalse(q.isWriting())
        assertEquals(2, q.size())
        assertEquals(1, scheduler.pending)
        transport.next.clear()
        scheduler.advance(PodWriteQueue.RETRY_MS)
        assertContentEquals(b(1), transport.written[0])
    }

    @Test
    fun `attach limpa a fila`() {
        q.enqueue(b(1), PodKind.OTHER)
        q.enqueue(b(2), PodKind.OTHER)
        q.attach(B)
        assertEquals(0, q.size())
        assertFalse(q.isWriting())
    }

    @Test
    fun `retorno de conexao velha e ignorado`() {
        q.enqueue(b(1), PodKind.OTHER)
        q.attach(B)
        q.enqueue(b(2), PodKind.OTHER)
        q.enqueue(b(3), PodKind.OTHER)
        assertEquals(2, transport.written.size)
        q.onWriteDone(A, 0)
        assertEquals(2, transport.written.size)
        assertTrue(q.isWriting())
        q.onWriteDone(B, 0)
        assertEquals(3, transport.written.size)
        assertContentEquals(b(3), transport.written[2])
    }

    @Test
    fun `ocupado sempre nunca tem mais de uma repeticao pendente`() {
        busyAlways()
        q.enqueue(b(1), PodKind.OTHER)
        q.enqueue(b(2), PodKind.OTHER)
        q.enqueue(b(3), PodKind.OTHER)
        assertEquals(1, scheduler.pending)
        var passos = 0
        while (scheduler.pending > 0 && passos < 1000) {
            scheduler.advance(PodWriteQueue.RETRY_MS)
            assertTrue(scheduler.pending <= 1)
            passos++
        }
        assertTrue(passos < 1000)
        assertEquals(0, q.size())
        assertEquals(0, transport.written.size)
        assertEquals(1, log.lines.count { it.contains("ocupado") })
        q.enqueue(b(4), PodKind.OTHER)
        while (scheduler.pending > 0) scheduler.advance(PodWriteQueue.RETRY_MS)
        assertEquals(1, log.lines.count { it.contains("ocupado") })
    }

    @Test
    fun `descarte depois de vinte tentativas deixa o proximo pacote tentar`() {
        repeat(PodWriteQueue.RETRY_MAX) { transport.next.add(PodWrite.BUSY) }
        q.enqueue(b(1), PodKind.OTHER)
        repeat(PodWriteQueue.RETRY_MAX - 1) { scheduler.advance(PodWriteQueue.RETRY_MS) }
        scheduler.advance(PodWriteQueue.RETRY_MS)
        assertEquals(1, transport.written.size)
        assertContentEquals(b(1), transport.written[0])
        assertTrue(log.lines.isEmpty())
    }

    @Test
    fun `essencial nunca e descartado e derruba a conexao`() {
        busyAlways()
        q.enqueue(b(1), PodKind.ESSENTIAL)
        var passos = 0
        while (scheduler.pending > 0 && passos < 1000) {
            scheduler.advance(PodWriteQueue.RETRY_MS)
            passos++
        }
        assertTrue(passos < 1000)
        assertEquals(1, fatals)
        assertEquals(0, transport.written.size)
        assertTrue(log.lines.none { it.contains("descartado") })
        assertEquals(1, log.lines.count { it.contains("essencial") })
    }

    @Test
    fun `essencial ainda sai se o bluetooth destrava antes do limite`() {
        repeat(PodWriteQueue.RETRY_MAX) { transport.next.add(PodWrite.BUSY) }
        q.enqueue(b(1), PodKind.ESSENTIAL)
        repeat(PodWriteQueue.RETRY_MAX) { scheduler.advance(PodWriteQueue.RETRY_MS) }
        assertEquals(1, transport.written.size)
        assertEquals(0, fatals)
    }

    @Test
    fun `comum e descartado por ocupado prolongado`() {
        busyAlways()
        q.enqueue(b(1), PodKind.OTHER)
        while (scheduler.pending > 0) scheduler.advance(PodWriteQueue.RETRY_MS)
        assertEquals(0, q.size())
        assertEquals(0, fatals)
        assertEquals(1, log.lines.count { it.contains("descartado") })
    }

    @Test
    fun `fatal nao reagenda avisa uma vez e esvazia a fila`() {
        transport.next.add(PodWrite.FATAL)
        q.enqueue(b(1), PodKind.OTHER)
        q.enqueue(b(2), PodKind.OTHER)
        assertEquals(1, fatals)
        assertEquals(0, scheduler.pending)
        transport.next.add(PodWrite.FATAL)
        q.attach(B)
        q.enqueue(b(3), PodKind.OTHER)
        assertEquals(2, fatals)
    }

    @Test
    fun `status de falha repetido loga uma vez`() {
        q.enqueue(b(1), PodKind.OTHER)
        q.onWriteDone(A, 133)
        q.enqueue(b(2), PodKind.OTHER)
        q.onWriteDone(A, 133)
        assertEquals(1, log.lines.size)
        assertEquals("Pod: escrita falhou (status 133)", log.lines[0])
        q.enqueue(b(3), PodKind.OTHER)
        q.onWriteDone(A, 257)
        assertEquals(2, log.lines.size)
    }

    @Test
    fun `pin nao some numa rajada de telas`() {
        q.enqueue(b(0xAA), PodKind.OTHER)
        q.enqueue(b(0x11), PodKind.ESSENTIAL)
        for (i in 0 until 10) q.enqueue(b(0x20 + i), PodKind.SCREEN)
        for (i in 0 until 10) q.enqueue(b(0x30 + i), PodKind.OTHER)
        q.onWriteDone(A, 0)
        assertContentEquals(b(0x11), transport.written[1])
    }

    @Test
    fun `tela substitui a tela pendente`() {
        q.enqueue(b(0xAA), PodKind.OTHER)
        q.enqueue(b(1), PodKind.SCREEN)
        q.enqueue(b(2), PodKind.SCREEN)
        q.enqueue(b(3), PodKind.SCREEN)
        assertEquals(1, q.size())
        q.onWriteDone(A, 0)
        assertContentEquals(b(3), transport.written[1])
    }

    @Test
    fun `tela substitui no lugar sem furar a fila`() {
        q.enqueue(b(0xAA), PodKind.OTHER)
        q.enqueue(b(1), PodKind.SCREEN)
        q.enqueue(b(2), PodKind.OTHER)
        q.enqueue(b(3), PodKind.SCREEN)
        assertEquals(2, q.size())
        q.onWriteDone(A, 0)
        q.onWriteDone(A, 0)
        assertContentEquals(b(3), transport.written[1])
        assertContentEquals(b(2), transport.written[2])
    }

    @Test
    fun `fila cheia descarta o mais antigo nao essencial`() {
        q.enqueue(b(0xAA), PodKind.OTHER)
        q.enqueue(b(0x11), PodKind.ESSENTIAL)
        for (i in 1..8) q.enqueue(b(i), PodKind.OTHER)
        assertEquals(PodWriteQueue.QUEUE_MAX, q.size())
        q.onWriteDone(A, 0)
        assertContentEquals(b(0x11), transport.written[1])
        q.onWriteDone(A, 0)
        assertContentEquals(b(4), transport.written[2])
    }

    @Test
    fun `essenciais acima do limite nao se perdem`() {
        q.enqueue(b(0xAA), PodKind.OTHER)
        for (i in 0 until 10) q.enqueue(b(i), PodKind.ESSENTIAL)
        assertEquals(10, q.size())
        q.enqueue(b(99), PodKind.OTHER)
        assertEquals(10, q.size())
        for (i in 0 until 10) q.onWriteDone(A, 0)
        assertEquals(11, transport.written.size)
        for (i in 0 until 10) assertContentEquals(b(i), transport.written[i + 1])
    }

    private companion object {
        const val A = 1
        const val B = 2
    }
}
