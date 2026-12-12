package br.com.cowdash.heart.protocol.dash

import br.com.cowdash.heart.CowHeart
import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeCrypto
import br.com.cowdash.heart.fakes.FakeHttp
import br.com.cowdash.heart.fakes.FakeLog
import br.com.cowdash.heart.fakes.FakePodTransport
import br.com.cowdash.heart.fakes.FakeScheduler
import br.com.cowdash.heart.fakes.FakeTransport
import br.com.cowdash.heart.fakes.RecordingListener
import br.com.cowdash.heart.platform.TimeOfDay
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DashSessionTest {
    private val transport = FakeTransport()
    private val crypto = FakeCrypto()
    private val clock = FakeClock()
    private val log = FakeLog()
    private val listener = RecordingListener()
    private val heart =
        CowHeart(transport, crypto, clock, FakeHttp(), log, listener, FakePodTransport(), FakeScheduler())

    private val modulus = ByteArray(16) { (it + 1).toByte() }
    private val exponent = byteArrayOf(1, 0, 1)

    private fun panel(
        vararg tlvs: Tlv,
        ip: String = "192.168.1.1",
    ) = heart.onPacket(DashFrame.frame(1, tlvs.toList()), ip, 2000)

    private fun sendKey() = panel(Tlv(7, 2, modulus), Tlv(7, 3, exponent))

    private fun accept() = panel(Tlv.ofByte(7, 1, 1))

    private fun reject(code: Int = 2) = panel(Tlv.ofByte(7, 1, code))

    /** Quadros enviados que carregam o grupo/id pedido. */
    private fun framesWith(
        group: Int,
        id: Int,
    ) = transport.sent.filter { f -> DashFrame.parse(f).any { it.group == group && it.id == id } }

    // comportamento atual; não mudar sem testar na moto (quadros gerados pelo DashProtocol.java)
    @Test
    fun `a abertura manda os nove quadros do android na mesma ordem`() {
        heart.connect("RE_Painel", "Tripper do Teste")
        assertEquals(Vectors.ABERTURA, transport.sent.map { it.toHex() })
    }

    @Test
    fun `nome do aparelho com espacos nas pontas e aparado`() {
        heart.connect("RE_Painel", "  Tripper do Teste  ")
        assertEquals(Vectors.ABERTURA[1], transport.sent[1].toHex())
    }

    @Test
    fun `chave rsa completa gera uma unica chave de sessao`() {
        heart.connect("RE_Painel", "Moto")
        transport.sent.clear()
        sendKey()
        assertEquals(1, framesWith(8, 0).size)
        val plain = crypto.encrypted.single()
        assertContentEquals("RE_Painel".encodeToByteArray(), plain.copyOf(9))
        assertEquals(9 + 32, plain.size)
        // o painel repete a chave: não gera outra sessão
        sendKey()
        assertEquals(1, framesWith(8, 0).size)
    }

    @Test
    fun `so o modulo nao basta`() {
        heart.connect("RE_Painel", "Moto")
        transport.sent.clear()
        panel(Tlv(7, 2, modulus))
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `aceite antes da chave de sessao e ignorado`() {
        heart.connect("RE_Painel", "Moto")
        accept()
        assertFalse(heart.isAuthenticated)
        assertEquals(0, listener.authenticated)
    }

    // comportamento atual; não mudar sem testar na moto (relógio sai logo depois do aceite)
    @Test
    fun `aceite autentica e manda o relogio`() {
        clock.time = TimeOfDay(23, 59, 58)
        heart.connect("RE_Painel", "Moto")
        sendKey()
        transport.sent.clear()
        accept()
        assertTrue(heart.isAuthenticated)
        assertEquals(1, listener.authenticated)
        assertEquals(listOf("06 06 [17 3B 3A]"), DashFrame.parse(transport.sent.single()).drop(1).map { it.toString() })
        // aceite repetido não autentica nem manda relógio de novo
        accept()
        assertEquals(1, listener.authenticated)
        assertEquals(1, transport.sent.size)
    }

    // 1.04 e o iF0: recusa até 5 vezes; da 5ª em diante não pede mais
    @Test
    fun `recusa pede de novo ate a quinta`() {
        heart.connect("RE_Painel", "Moto")
        transport.sent.clear()
        repeat(5) { reject() }
        assertEquals(4, framesWith(8, 4).size)
        assertEquals(
            listOf(
                Triple(2, 1, true),
                Triple(2, 2, true),
                Triple(2, 3, true),
                Triple(2, 4, true),
                Triple(2, 5, false),
            ),
            listener.rejections,
        )
    }

    // DIVERGE do Android de propósito (lá o contador nunca zera): aqui zera ao autenticar e a cada conexão
    @Test
    fun `contador de recusas zera ao autenticar e ao reconectar`() {
        heart.connect("RE_Painel", "Moto")
        repeat(4) { reject() }
        sendKey()
        accept()
        assertTrue(heart.isAuthenticated)
        reject()
        assertEquals(1, listener.rejections.last().second)
        repeat(3) { reject() }
        heart.connect("RE_Painel", "Moto")
        reject()
        assertEquals(Triple(2, 1, true), listener.rejections.last())
    }

    @Test
    fun `recusa joga fora a chave e a autenticacao`() {
        heart.connect("RE_Painel", "Moto")
        sendKey()
        accept()
        reject()
        assertFalse(heart.isAuthenticated)
        transport.sent.clear()
        sendKey()
        assertEquals(1, framesWith(8, 0).size)
    }

    @Test
    fun `falha ao cifrar tenta de novo quando o painel repete a chave`() {
        heart.connect("RE_Painel", "Moto")
        transport.sent.clear()
        crypto.failEncrypt = true
        sendKey()
        assertTrue(framesWith(8, 0).isEmpty())
        crypto.failEncrypt = false
        panel(Tlv(7, 3, exponent))
        assertEquals(1, framesWith(8, 0).size)
    }

    @Test
    fun `aleatorio com tamanho errado nao manda chave`() {
        heart.connect("RE_Painel", "Moto")
        transport.sent.clear()
        crypto.randomSize = 16
        sendKey()
        assertTrue(framesWith(8, 0).isEmpty())
    }

    // retorno velho: depois de desconectar o aceite atrasado não autentica
    @Test
    fun `disconnect esquece a autenticacao`() {
        heart.connect("RE_Painel", "Moto")
        sendKey()
        heart.disconnect()
        accept()
        assertFalse(heart.isAuthenticated)
        assertEquals(0, listener.authenticated)
    }

    @Test
    fun `eco dos nossos pacotes no broadcast e ignorado`() {
        heart.connect("RE_Painel", "Moto")
        sendKey()
        val echo = DashFrame.frame(1, listOf(Tlv.ofByte(7, 1, 1)))
        heart.onPacket(echo, "192.168.1.77", 2000)
        assertFalse(heart.isAuthenticated)
        // o mesmo pacote vindo do painel (192.168.1.1) vale
        heart.onPacket(echo, "192.168.1.1", 2000)
        assertTrue(heart.isAuthenticated)
    }

    @Test
    fun `lixo e quadro truncado do painel nao derrubam a fachada`() {
        heart.connect("RE_Painel", "Moto")
        heart.onPacket(ByteArray(0), "192.168.1.1", 2000)
        heart.onPacket(byteArrayOf(0, 5, 0, 1, 7), "192.168.1.1", 2000)
        val valid = DashFrame.frame(1, listOf(Tlv.ofByte(7, 1, 1)))
        for (n in valid.indices) heart.onPacket(valid.copyOf(n), "192.168.1.1", 2000)
    }

    // a sequência é por conexão e dá a volta em 255 (0 depois de 255)
    @Test
    fun `sequencia dos quadros dá a volta em 255`() {
        val sender = DashSender(transport, log)
        repeat(300) { sender.send("x", listOf(Tlv.ofByte(5, 86, 0x55))) }
        assertEquals(1, transport.sent[0][16].toInt() and 0xFF)
        assertEquals(255, transport.sent[254][16].toInt() and 0xFF)
        assertEquals(0, transport.sent[255][16].toInt() and 0xFF)
        assertEquals(1, transport.sent[256][16].toInt() and 0xFF)
    }

    @Test
    fun `duas instancias nao dividem estado`() {
        val other = FakeTransport()
        val second =
            CowHeart(
                other,
                FakeCrypto(),
                FakeClock(),
                FakeHttp(),
                FakeLog(),
                RecordingListener(),
                FakePodTransport(),
                FakeScheduler(),
            )
        heart.connect("RE_Painel", "Moto")
        second.connect("RE_Outro", "Outra")
        assertEquals(9, transport.sent.size)
        assertEquals(9, other.sent.size)
        assertEquals(1, transport.sent[0][16].toInt() and 0xFF)
        assertEquals(1, other.sent[0][16].toInt() and 0xFF)
    }

    @Test
    fun `hora fora da faixa e recusada`() {
        for (bad in listOf(Triple(24, 0, 0), Triple(0, 60, 0), Triple(0, 0, 60), Triple(-1, 0, 0))) {
            val ex = runCatching { TimeOfDay(bad.first, bad.second, bad.third) }.exceptionOrNull()
            assertTrue(ex is IllegalArgumentException, "esperava recusar $bad")
        }
    }
}
