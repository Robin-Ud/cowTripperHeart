package br.com.cowdash.heart.nav

import br.com.cowdash.heart.platform.HeartClock

/**
 * Política de desvio da rota (a da 1.04). Sair da linha (> 50 m) só vale depois de 3 leituras seguidas E 4 s
 * (um pulo de GPS não recalcula). A espera para recalcular é `min(60 s, 8 s << min(max(sequência-1,0),3))`:
 * 8, 16, 32, 60 s; a sequência só zera depois de 30 s seguidos na linha. Sem linha (nenhuma rota ainda) também
 * pede cálculo, respeitando a espera. O tempo vem só do [clock]; sem threads.
 */
internal class Rerouting(
    private val clock: HeartClock,
) {
    private var offStreak = 0
    private var offFixes = 0
    private var offSince = 0L
    private var onLineSince: Long? = null
    private var lastRouteAt: Long? = null

    /** Avisa que uma rota nova chegou: a espera conta a partir daqui. */
    fun routeArrived() {
        lastRouteAt = clock.nowMs()
    }

    /**
     * Uma leitura do GPS a [lineDistM] metros da linha (ou `null` se ainda não há linha). Devolve `true` quando é
     * hora de pedir uma rota nova; nesse caso já conta o pedido (a próxima resposta só vem depois da espera).
     */
    fun shouldReroute(lineDistM: Double?): Boolean {
        val now = clock.nowMs()
        val noLine = lineDistM == null
        val rawOff = lineDistM != null && lineDistM > OFF_ROUTE_M
        if (rawOff) {
            if (offFixes == 0) offSince = now
            offFixes++
        } else {
            offFixes = 0
        }
        val off = rawOff && offFixes >= OFF_CONFIRM_FIXES && now - offSince >= OFF_CONFIRM_MS
        if (!noLine && !rawOff) {
            // só zera a espera depois de 30 s seguidos na linha (um ponto de GPS na linha não conta)
            val since = onLineSince
            if (since == null) {
                onLineSince = now
            } else if (now - since > ON_LINE_RESET_MS) {
                offStreak = 0
            }
        } else {
            onLineSince = null
        }
        val wait = minOf(REROUTE_MAX_MS, REROUTE_MIN_MS shl minOf(maxOf(offStreak - 1, 0), MAX_SHIFT))
        val last = lastRouteAt
        if (!(noLine || off) || (last != null && now - last <= wait)) return false
        lastRouteAt = now
        if (off) {
            offStreak++
            offFixes = 0
        }
        return true
    }

    internal companion object {
        const val OFF_ROUTE_M = 50.0
        private const val OFF_CONFIRM_FIXES = 3
        private const val OFF_CONFIRM_MS = 4_000L
        private const val REROUTE_MIN_MS = 8_000L
        private const val REROUTE_MAX_MS = 60_000L
        private const val ON_LINE_RESET_MS = 30_000L
        private const val MAX_SHIFT = 3
    }
}
