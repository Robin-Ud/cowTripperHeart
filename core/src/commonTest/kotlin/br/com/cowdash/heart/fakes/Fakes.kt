package br.com.cowdash.heart.fakes

import br.com.cowdash.heart.HeartListener
import br.com.cowdash.heart.platform.DashCrypto
import br.com.cowdash.heart.platform.DashTransport
import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.platform.TimeOfDay

class FakeTransport : DashTransport {
    val sent = mutableListOf<ByteArray>()

    override fun send(bytes: ByteArray) {
        sent.add(bytes)
    }
}

class FakeClock(
    var time: TimeOfDay = TimeOfDay(9, 5, 7),
    var ms: Long = 0,
) : HeartClock {
    override fun nowMs(): Long = ms

    override fun timeOfDay(): TimeOfDay = time
}

class FakeLog : LogSink {
    val lines = mutableListOf<String>()

    override fun line(text: String) {
        lines.add(text)
    }
}

/** Cripto determinística: "cifrar" é inverter o texto; os bytes aleatórios são 0, 1, 2… */
class FakeCrypto : DashCrypto {
    var randomSize: Int? = null
    var failEncrypt = false
    val encrypted = mutableListOf<ByteArray>()

    override fun randomBytes(count: Int): ByteArray = ByteArray(randomSize ?: count) { it.toByte() }

    override fun rsaPkcs1Encrypt(
        modulus: ByteArray,
        exponent: ByteArray,
        plain: ByteArray,
    ): ByteArray? {
        if (failEncrypt) return null
        encrypted.add(plain)
        return plain.reversedArray()
    }
}

class RecordingListener : HeartListener {
    var authenticated = 0
    val rejections = mutableListOf<Triple<Int, Int, Boolean>>()

    override fun onAuthenticated() {
        authenticated++
    }

    override fun onAuthRejected(
        code: Int,
        attempt: Int,
        retrying: Boolean,
    ) {
        rejections.add(Triple(code, attempt, retrying))
    }
}
