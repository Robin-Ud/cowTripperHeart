package br.com.cowdash.heart.fakes

import br.com.cowdash.heart.HeartListener
import br.com.cowdash.heart.NavStep
import br.com.cowdash.heart.platform.DashCrypto
import br.com.cowdash.heart.platform.DashTransport
import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.HttpResult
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

    /** Dormir só avança o relógio falso: o teste não espera de verdade. */
    val sleeps = mutableListOf<Long>()

    override fun sleepMs(ms: Long) {
        sleeps.add(ms)
        this.ms += ms
    }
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
    val steps = mutableListOf<NavStep>()
    var arrived = 0

    override fun onAuthenticated() {
        authenticated++
    }

    override fun onNavStep(step: NavStep) {
        steps.add(step)
    }

    override fun onArrived() {
        arrived++
    }

    override fun onAuthRejected(
        code: Int,
        attempt: Int,
        retrying: Boolean,
    ) {
        rejections.add(Triple(code, attempt, retrying))
    }
}

/** HTTP falso: responde por prefixo de URL e guarda todas as URLs pedidas, na ordem. */
class FakeHttp : HttpFetcher {
    val requested = mutableListOf<String>()
    private val routes = mutableListOf<Pair<String, HttpResult>>()

    fun on(
        urlPrefix: String,
        body: String,
    ) {
        routes.add(urlPrefix to HttpResult(body, null))
    }

    fun fail(
        urlPrefix: String,
        error: String,
    ) {
        routes.add(urlPrefix to HttpResult(null, error))
    }

    override fun get(
        url: String,
        timeoutMs: Int,
    ): HttpResult {
        requested.add(url)
        return routes.firstOrNull { url.startsWith(it.first) }?.second
            ?: HttpResult(null, "sem resposta falsa para $url")
    }
}
