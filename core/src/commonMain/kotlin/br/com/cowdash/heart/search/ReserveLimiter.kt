package br.com.cowdash.heart.search

import br.com.cowdash.heart.platform.HeartClock

/**
 * Intervalo mínimo entre consultas à reserva (Nominatim: política de 1 pedido por segundo). Vale entre todas as
 * buscas do serviço que o criou, não só entre as duas de uma mesma busca. Uma instância por serviço, sem estado
 * global; as consultas de rede rodam todas na mesma fila de trabalho, por isso não há trava.
 */
internal class ReserveLimiter(
    private val clock: HeartClock,
    private val gapMs: Long = DEFAULT_GAP_MS,
) {
    private var lastAtMs: Long? = null

    /** Espera o que falta do intervalo desde a consulta anterior e marca esta como feita agora. */
    fun waitTurn() {
        val last = lastAtMs
        if (last != null) {
            val wait = (last + gapMs - clock.nowMs()).coerceAtMost(gapMs)
            if (wait > 0) clock.sleepMs(wait)
        }
        lastAtMs = clock.nowMs()
    }

    internal companion object {
        const val DEFAULT_GAP_MS: Long = 1000
    }
}
