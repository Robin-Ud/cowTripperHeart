package br.com.cowdash.heart.fakes

import br.com.cowdash.heart.HeartListener
import br.com.cowdash.heart.NavStep
import br.com.cowdash.heart.PoiPlace
import br.com.cowdash.heart.platform.DashCrypto
import br.com.cowdash.heart.platform.DashTransport
import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.HeartScheduler
import br.com.cowdash.heart.platform.HeartTask
import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.HttpResult
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.platform.PodTransport
import br.com.cowdash.heart.platform.PodWrite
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
    var epoch: Long = 1_767_268_800_000, // 2026-01-01 12:00 UTC, fixo para o teste não depender do dia
) : HeartClock {
    override fun nowMs(): Long = ms

    override fun epochMs(): Long = epoch

    override fun timeOfDay(): TimeOfDay = time

    /** Dormir só avança o relógio falso: o teste não espera de verdade. */
    val sleeps = mutableListOf<Long>()

    override fun sleepMs(ms: Long) {
        sleeps.add(ms)
        this.ms += ms
        epoch += ms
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
    val stopsReached = mutableListOf<String>()
    val poiRequests = mutableListOf<Int>()
    val poiChosen = mutableListOf<PoiPlace>()
    val podStates = mutableListOf<Int>()
    var podNeedPin = 0
    var podPaired = 0
    var podPairingLost = 0
    val podReconnects = mutableListOf<String>()
    val tripSnapshots = mutableListOf<String>()

    override fun onStopReached(name: String) {
        stopsReached.add(name)
    }

    override fun onPoiListRequested(type: Int) {
        poiRequests.add(type)
    }

    override fun onPoiChosen(place: PoiPlace) {
        poiChosen.add(place)
    }

    override fun onPodState(state: Int) {
        podStates.add(state)
    }

    override fun onPodNeedPin() {
        podNeedPin++
    }

    override fun onPodPaired() {
        podPaired++
    }

    override fun onPodPairingLost() {
        podPairingLost++
    }

    override fun onPodReconnect(reason: String) {
        podReconnects.add(reason)
    }

    override fun onTripSnapshot(json: String) {
        tripSnapshots.add(json)
    }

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

/** Pod falso: guarda o que foi escrito; [next] diz o que responder (a lista é consumida, depois vale [OK]). */
class FakePodTransport : PodTransport {
    val written = mutableListOf<ByteArray>()
    val next = ArrayDeque<Int>()

    override fun write(packet: ByteArray): Int {
        val code = next.removeFirstOrNull() ?: PodWrite.OK
        if (code == PodWrite.OK) written.add(packet)
        return code
    }
}

/** Agendador falso: nada roda sozinho; o teste avança o tempo com [advance]. */
class FakeScheduler : HeartScheduler {
    private class Entry(
        val at: Long,
        val task: HeartTask,
    )

    private val entries = mutableListOf<Entry>()
    var now = 0L
        private set

    val pending: Int get() = entries.size

    override fun schedule(
        delayMs: Long,
        task: HeartTask,
    ) {
        entries.add(Entry(now + delayMs, task))
    }

    override fun cancel(task: HeartTask) {
        entries.removeAll { it.task === task }
    }

    /** Avança [ms] ms e roda, em ordem, o que venceu (inclusive o que as tarefas agendarem dentro da janela). */
    fun advance(ms: Long) {
        val end = now + ms
        while (true) {
            val due = entries.filter { it.at <= end }.minByOrNull { it.at } ?: break
            entries.remove(due)
            now = maxOf(now, due.at)
            due.task.run()
        }
        now = end
    }
}
