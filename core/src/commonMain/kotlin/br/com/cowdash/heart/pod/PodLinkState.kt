package br.com.cowdash.heart.pod

import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.LogSink

/** Estado da conexão com o Pod. A posição na lista é o número que o app recebe em `onPodState`. */
internal enum class PodState { OFF, SCANNING, CONNECTING, WAITING_PIN, CONNECTED }

/**
 * Estado da conexão com o Pod e as contagens de tempo em volta dele. Relógio e log vêm das portas.
 * Divergência do Android: os marcadores "nunca" são `null` (com relógio começando em 0, o `0` do Java confundia).
 */
internal class PodLinkState(
    private val clock: HeartClock,
    private val log: LogSink,
) {
    private var state = PodState.OFF
    private var since = 0L
    private var resumeAt: Long? = null
    private var resumeFails = 0
    private var pinSentAt: Long? = null

    fun get(): PodState = state

    /** Troca de estado; só loga (e reinicia o "desde quando") se o estado mudou. */
    fun set(next: PodState) {
        if (next == state) return
        log.line("Pod: ${name(state)} → ${name(next)}")
        state = next
        since = clock.nowMs()
    }

    /** True se está em CONNECTING há mais de [CONNECT_TIMEOUT_MS]. */
    fun connectingTimedOut(): Boolean = state == PodState.CONNECTING && clock.nowMs() - since > CONNECT_TIMEOUT_MS

    /** True se está CONNECTED há pelo menos [ms]. */
    fun connectedFor(ms: Long): Boolean = state == PodState.CONNECTED && clock.nowMs() - since >= ms

    /** O PIN foi enviado agora; o pareamento só vale se o Tripper não derrubar logo em seguida. */
    fun pinSent() {
        pinSentAt = clock.nowMs()
    }

    /** True uma única vez: PIN enviado, conectado e o Tripper não derrubou em [PIN_CONFIRM_MS]. */
    fun pinConfirmed(): Boolean {
        val sent = pinSentAt ?: return false
        if (state != PodState.CONNECTED || clock.nowMs() - sent < PIN_CONFIRM_MS) return false
        pinSentAt = null
        return true
    }

    /** Chamado na queda: true se havia um PIN esperando confirmação (e agora não vale mais). */
    fun pinDropped(): Boolean {
        if (pinSentAt == null) return false
        pinSentAt = null
        return true
    }

    /** O pedido de entrar sem PIN foi enviado agora. */
    fun resumeSent() {
        resumeAt = clock.nowMs()
    }

    fun resetResumeFails() {
        resumeFails = 0
    }

    /**
     * Chamado a cada queda. True se já foram [RESUME_FAIL_MAX] quedas rápidas depois do resume.
     * Queda que não veio de um resume (timeout, busca…) não conta e não zera a contagem.
     */
    fun dropRefusesResume(): Boolean {
        val sent = resumeAt ?: return false
        val quick = clock.nowMs() - sent < RESUME_FAIL_MS
        resumeAt = null
        resumeFails = if (quick) resumeFails + 1 else 0
        if (resumeFails < RESUME_FAIL_MAX) return false
        resumeFails = 0
        return true
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 15_000L

        /** Tripper que perdeu o pareamento fecha logo depois do "entrar sem PIN" (status 19), em loop. */
        const val RESUME_FAIL_MS = 3_000L
        const val RESUME_FAIL_MAX = 3
        const val PIN_CONFIRM_MS = 3_000L

        /** Conectado por tanto tempo a conexão conta como estável (zera a espera crescente da busca). */
        const val STABLE_MS = 10_000L

        fun name(state: PodState): String =
            when (state) {
                PodState.SCANNING -> "procurando"
                PodState.CONNECTING -> "conectando"
                PodState.WAITING_PIN -> "esperando PIN"
                PodState.CONNECTED -> "conectado"
                PodState.OFF -> "desligado"
            }

        /** Motivo legível de um status de queda do GATT. */
        fun dropReason(status: Int): String =
            when (status) {
                0 -> "desconexão normal"
                8 -> "sinal perdido: fora de alcance ou moto desligada"
                19 -> "o Tripper fechou"
                22 -> "o celular fechou"
                34 -> "o Tripper não respondeu"
                62 -> "a conexão não chegou a abrir"
                133 -> "erro genérico do Bluetooth"
                else -> "motivo desconhecido"
            }
    }
}
