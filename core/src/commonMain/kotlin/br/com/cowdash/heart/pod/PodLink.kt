package br.com.cowdash.heart.pod

import br.com.cowdash.heart.nav.NavState
import br.com.cowdash.heart.nav.RetryBackoff
import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.HeartScheduler
import br.com.cowdash.heart.platform.HeartTask
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.platform.PodTransport
import br.com.cowdash.heart.protocol.pod.PodFatal
import br.com.cowdash.heart.protocol.pod.PodKind
import br.com.cowdash.heart.protocol.pod.PodProtocol
import br.com.cowdash.heart.protocol.pod.PodWriteQueue

/** Avisos do [PodLink] para a fachada. */
internal interface PodEvents {
    fun onState(state: Int)

    fun onNeedPin()

    fun onPaired()

    fun onPairingLost()

    fun onReconnect(reason: String)
}

/**
 * Lógica da conexão com o Pod: entrada com ou sem PIN, tela de navegação, relógio e sinal de vida em repouso.
 * Quem abre o Bluetooth é o app; o núcleo só diz o que escrever e quando. Tudo roda na fila principal.
 *
 * Em repouso (sem rota) o Pod mostra o relógio dele: vai `50 HH MM` na conexão e a cada troca de minuto, mais um
 * ping a cada 2 s como sinal de vida. Com [setCompassWhenIdle] a bússola ocupa o lugar do relógio.
 */
internal class PodLink(
    transport: PodTransport,
    private val scheduler: HeartScheduler,
    private val clock: HeartClock,
    private val log: LogSink,
    private val events: PodEvents,
) {
    private val link = PodLinkState(clock, log)
    private val screen = PodScreen(log)
    private val backoff = RetryBackoff()
    private val writes =
        PodWriteQueue(
            transport,
            scheduler,
            clock,
            log,
            object : PodFatal {
                override fun onFatal(why: String) {
                    log.line("Pod: $why, reconectando")
                    events.onReconnect(why)
                }
            },
        )
    private val pending = mutableListOf<HeartTask>()
    private var connection = 0
    private var lastScreen: ByteArray? = null
    private var lastSentAt = 0L
    private var lastClockMinute = -1

    private var nav: NavState? = null
    private var bearing = 0f
    private var callActive = false
    private var compassWhenIdle = false
    private var batteryPct = -1
    private var stopAhead = false
    private var radarMeters = -1
    private var lat = 0.0
    private var lon = 0.0
    private var hasPosition = false
    private var fixAtMs = 0L

    val state: PodState get() = link.get()

    val isConnected: Boolean get() = link.get() == PodState.CONNECTED

    // ---- conexão ----

    /** O Bluetooth abriu o canal de escrita. Devolve o número da conexão (use em [writeDone]). */
    fun connected(paired: Boolean): Int {
        cancelPending()
        connection++
        writes.attach(connection)
        lastScreen = null
        lastSentAt = clock.nowMs()
        lastClockMinute = -1
        setState(PodState.CONNECTING)
        if (paired) {
            log.line("Pod: Tripper já pareado, entrando sem PIN")
            link.resumeSent()
            enqueue(PodProtocol.resume(), PodKind.ESSENTIAL)
            later(RESUME_TO_CLOCK_MS) {
                enqueue(clockPacket(), PodKind.ESSENTIAL)
                later(CLOCK_TO_PING_MS) {
                    enqueue(PodProtocol.ping(), PodKind.OTHER)
                    enqueue(PodProtocol.ping(), PodKind.OTHER)
                    later(PING_TO_READY_MS) { if (link.get() == PodState.CONNECTING) becomeConnected() }
                }
            }
        } else {
            log.line("Pod: Tripper novo, pedindo o PIN na tela dele")
            enqueue(PodProtocol.showPin(), PodKind.ESSENTIAL)
            setState(PodState.WAITING_PIN)
            events.onNeedPin()
        }
        return connection
    }

    /** O app terminou uma escrita. Retorno de conexão velha é ignorado. */
    fun writeDone(
        connection: Int,
        status: Int,
    ) = writes.onWriteDone(connection, status)

    /**
     * A conexão caiu (ou nunca abriu). Devolve quantos ms esperar antes de procurar o Pod de novo. Quando o próprio Pod
     * fecha ([podDropped]) ele volta a anunciar na hora; tentativa que falha em seguida espera o dobro, até 30 s.
     */
    fun disconnected(
        status: Int,
        podDropped: Boolean,
    ): Long {
        log.line("Pod: caiu (${PodLinkState.dropReason(status)})")
        if (link.pinDropped()) log.line("Pod: o Tripper caiu antes de confirmar o PIN; pareamento não salvo")
        val refused = link.dropRefusesResume()
        cancelPending()
        writes.detach()
        lastScreen = null
        setState(PodState.SCANNING)
        if (refused) {
            log.line(
                "Pod: o Tripper recusou a entrada sem PIN ${PodLinkState.RESUME_FAIL_MAX} vezes " +
                    "(perdeu o pareamento); na próxima conexão ele mostra um PIN novo",
            )
            events.onPairingLost()
        }
        val base = if (podDropped) FAST_RETRY_MS else SLOW_RETRY_MS
        val wait = backoff.next(base)
        if (wait > base) log.line("Pod: nova busca em ${wait / 1000} s (${backoff.failures} falhas seguidas)")
        return wait
    }

    /** Desliga o Pod (o app parou de procurar). */
    fun stop() {
        cancelPending()
        writes.detach()
        lastScreen = null
        setState(PodState.OFF)
    }

    /** O usuário digitou o PIN que aparece no Tripper. */
    fun sendPin(pin: String) {
        if (link.get() != PodState.WAITING_PIN || pin.isBlank()) return
        enqueue(PodProtocol.pin(pin), PodKind.ESSENTIAL)
        link.pinSent()
        link.resetResumeFails()
        log.line(
            "Pod: PIN enviado; salvo o pareamento se o Tripper ficar conectado por " +
                "${PodLinkState.PIN_CONFIRM_MS / 1000} s",
        )
        later(PIN_TO_READY_MS) {
            if (link.get() != PodState.WAITING_PIN) return@later
            enqueue(clockPacket(), PodKind.ESSENTIAL)
            becomeConnected()
        }
    }

    // ---- o que o Pod mostra ----

    fun setNav(state: NavState) {
        nav = state
        if (isConnected && !callActive) sendScreen(false)
    }

    fun clearNav() {
        nav = null
        screen.reset()
        if (isConnected && !callActive) sendScreen(true)
    }

    fun setBearing(degrees: Float) {
        bearing = degrees
        if (isConnected && nav == null && !callActive && compassWhenIdle) sendScreen(false)
    }

    fun setCompassWhenIdle(on: Boolean) {
        compassWhenIdle = on
        lastScreen = null
        if (isConnected && nav == null && !callActive) sendScreen(true)
    }

    fun setBattery(percent: Int) {
        batteryPct = percent
    }

    fun setStopAhead(ahead: Boolean) {
        stopAhead = ahead
    }

    fun setRadar(meters: Int) {
        radarMeters = meters
    }

    /** Posição do GPS: dá o instante da leitura (aviso de GPS perdido) e o lugar do sol (noite). */
    fun setPosition(
        latitude: Double,
        longitude: Double,
        measuredAtMs: Long,
    ) {
        lat = latitude
        lon = longitude
        hasPosition = true
        fixAtMs = measuredAtMs
    }

    fun setCall(active: Boolean) {
        if (callActive == active) return
        callActive = active
        log.line("Pod: ligação ${if (active) "tocando/em curso (ícone no Tripper)" else "encerrada"}")
        if (!isConnected) return
        if (active) enqueue(PodProtocol.callIcon(), PodKind.ESSENTIAL) else sendScreen(true)
    }

    // ---- a cada 1 s ----

    fun tick() {
        val now = clock.nowMs()
        if (link.connectingTimedOut()) {
            log.line("Pod: sem resposta em ${PodLinkState.CONNECT_TIMEOUT_MS / 1000} s conectando, procurando de novo")
            events.onReconnect("sem resposta ao conectar")
            return
        }
        writes.checkStuck()
        if (link.pinConfirmed()) {
            log.line("Pod: Tripper aceitou o PIN, salvo como pareado")
            events.onPaired()
        }
        val due = now - lastSentAt >= SCREEN_RESEND_MS
        if (link.get() == PodState.CONNECTED && due) {
            lastSentAt = now
            if (callActive) enqueue(PodProtocol.callIcon(), PodKind.OTHER) else sendScreen(true)
        } else if (link.get() == PodState.WAITING_PIN && due) {
            lastSentAt = now
            enqueue(PodProtocol.ping(), PodKind.OTHER)
        }
        if (backoff.failures > 0 && link.connectedFor(PodLinkState.STABLE_MS)) backoff.reset()
    }

    // ---- por dentro ----

    private fun becomeConnected() {
        setState(PodState.CONNECTED)
        lastScreen = null
        sendScreen(true)
    }

    private fun scene(): PodScene {
        val now = clock.nowMs()
        return PodScene(
            nav = nav,
            night = night(),
            bearing = bearing,
            compassWhenIdle = compassWhenIdle,
            gpsAgeMs = if (hasPosition) maxOf(0L, now - fixAtMs) else 0L,
            batteryPct = batteryPct,
            stopAhead = stopAhead,
            radarMeters = radarMeters,
            nowMs = now,
        )
    }

    /** Com posição, o sol decide; sem ela, a hora local (nunca inventa um lugar). */
    private fun night(): Boolean =
        if (hasPosition) {
            SunNight.isNight(clock.epochMs(), lat, lon)
        } else {
            SunNight.isNightByClock(clock.timeOfDay().hour)
        }

    /** Manda a tela se mudou (ou se [force]). Em repouso manda o relógio na troca de minuto e o sinal de vida. */
    private fun sendScreen(force: Boolean) {
        val s = screen.current(scene())
        if (s == null) {
            sendIdle(force)
            return
        }
        val last = lastScreen
        if (!force && last != null && last.contentEquals(s)) return
        if (last == null || !last.contentEquals(s)) log.line("Pod ← ${describe(s)}")
        lastScreen = s
        lastSentAt = clock.nowMs()
        enqueue(s, PodKind.SCREEN)
    }

    private fun sendIdle(force: Boolean) {
        if (!force) return
        lastScreen = null
        lastSentAt = clock.nowMs()
        val t = clock.timeOfDay()
        val minute = t.hour * MINUTES_PER_HOUR + t.minute
        if (minute != lastClockMinute) {
            lastClockMinute = minute
            enqueue(PodProtocol.clock(t.hour, t.minute), PodKind.OTHER)
        }
        enqueue(PodProtocol.ping(), PodKind.OTHER)
    }

    private fun describe(s: ByteArray): String {
        if ((s[2].toInt() and 0xFF) == COMPASS_MARK) return "bússola ${hex2(s[14].toInt() and 0xFF)}"
        val n = nav
        val radar = if ((s[7].toInt() and 0xFF) == PodProtocol.ICON_RADAR) " (radar)" else ""
        val info = if (n == null) "" else " ${n.metersToTurn} m, resta ${n.metersLeft} m"
        return "ícone ${hex2(s[2].toInt() and 0xFF)}$info$radar"
    }

    private fun hex2(v: Int): String = v.toString(HEX).uppercase().padStart(2, '0')

    private fun clockPacket(): ByteArray {
        val t = clock.timeOfDay()
        lastClockMinute = t.hour * MINUTES_PER_HOUR + t.minute
        return PodProtocol.clock(t.hour, t.minute)
    }

    private fun enqueue(
        packet: ByteArray,
        kind: PodKind,
    ) = writes.enqueue(packet, kind)

    private fun setState(next: PodState) {
        if (link.get() == next) return
        link.set(next)
        events.onState(next.ordinal)
    }

    private fun later(
        delayMs: Long,
        action: () -> Unit,
    ) {
        val mine = connection
        val task =
            object : HeartTask {
                override fun run() {
                    pending.remove(this)
                    if (mine == connection) action()
                }
            }
        pending.add(task)
        scheduler.schedule(delayMs, task)
    }

    private fun cancelPending() {
        pending.forEach { scheduler.cancel(it) }
        pending.clear()
    }

    companion object {
        const val SCREEN_RESEND_MS = 2_000L
        const val RESUME_TO_CLOCK_MS = 200L
        const val CLOCK_TO_PING_MS = 150L
        const val PING_TO_READY_MS = 300L
        const val PIN_TO_READY_MS = 300L
        const val FAST_RETRY_MS = 1_000L
        const val SLOW_RETRY_MS = 3_000L
        private const val MINUTES_PER_HOUR = 60
        private const val COMPASS_MARK = 0x41
        private const val HEX = 16
    }
}
