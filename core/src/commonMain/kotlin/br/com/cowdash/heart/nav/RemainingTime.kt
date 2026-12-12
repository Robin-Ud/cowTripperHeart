package br.com.cowdash.heart.nav

import br.com.cowdash.heart.platform.TimeOfDay

private const val DAY_S = 86_400
private const val HOUR_S = 3_600
private const val MINUTE_S = 60
private const val MAX_DAYS = 99

private fun two(value: Int): String = value.toString().padStart(2, '0')

/** Tempo restante no formato do painel "HHMMDD" (dias limitados a 99; segundos negativos viram 0). */
internal fun field(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return two((s % DAY_S) / HOUR_S) + two((s % HOUR_S) / MINUTE_S) + two(minOf(s / DAY_S, MAX_DAYS))
}

/** Unidade do tempo restante no painel: 48 dias, 16 horas, 32 minutos. */
internal fun unit(seconds: Int): Int =
    if (seconds >= DAY_S) {
        48
    } else if (seconds >= HOUR_S) {
        16
    } else {
        32
    }

/** Hora de chegada "HHMM": [now] mais [plusSeconds], passando da meia-noite com módulo de 24 h. */
internal fun eta(
    now: TimeOfDay,
    plusSeconds: Int,
): String {
    val daySeconds = 24L * HOUR_S
    val total = (now.hour * HOUR_S + now.minute * MINUTE_S + now.second).toLong() + plusSeconds.coerceAtLeast(0)
    val inDay = total % daySeconds
    return two((inDay / HOUR_S).toInt()) + two(((inDay % HOUR_S) / MINUTE_S).toInt())
}
