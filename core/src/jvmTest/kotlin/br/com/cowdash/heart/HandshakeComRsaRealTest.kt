package br.com.cowdash.heart

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeHttp
import br.com.cowdash.heart.fakes.FakeLog
import br.com.cowdash.heart.fakes.FakePodTransport
import br.com.cowdash.heart.fakes.FakeScheduler
import br.com.cowdash.heart.fakes.FakeTransport
import br.com.cowdash.heart.fakes.RecordingListener
import br.com.cowdash.heart.protocol.dash.DashFrame
import br.com.cowdash.heart.protocol.dash.Tlv
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import javax.crypto.Cipher
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Um painel falso com chave RSA de verdade: confere que a chave de sessão chega cifrada e decifra certo. */
class HandshakeComRsaRealTest {
    @Test
    fun `painel falso decifra o ssid e a chave aes`() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
        val pub = pair.public as RSAPublicKey
        val transport = FakeTransport()
        val listener = RecordingListener()
        val heart =
            CowHeart(
                transport,
                JvmDashCrypto(),
                FakeClock(),
                FakeHttp(),
                FakeLog(),
                listener,
                FakePodTransport(),
                FakeScheduler(),
            )

        heart.connect("RE_Himalayan", "Moto")
        transport.sent.clear()

        // BigInteger.toByteArray pode vir com um zero à esquerda: o núcleo tem de aceitar.
        val modulus = pub.modulus.toByteArray()
        val exponent = pub.publicExponent.toByteArray()
        heart.onPacket(DashFrame.frame(1, listOf(Tlv(7, 2, modulus), Tlv(7, 3, exponent))), "192.168.1.1", 2000)

        val keyFrame = transport.sent.single()
        val encrypted = DashFrame.parse(keyFrame).single { it.group == 8 && it.id == 0 }.data
        assertEquals(128, encrypted.size)
        val plain =
            Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                init(Cipher.DECRYPT_MODE, pair.private as RSAPrivateKey)
                doFinal(encrypted)
            }
        val ssid = "RE_Himalayan".encodeToByteArray()
        assertEquals(ssid.size + 32, plain.size)
        assertContentEquals(ssid, plain.copyOf(ssid.size))

        heart.onPacket(DashFrame.frame(2, listOf(Tlv.ofByte(7, 1, 1))), "192.168.1.1", 2000)
        assertTrue(heart.isAuthenticated)
        assertEquals(1, listener.authenticated)
    }
}
