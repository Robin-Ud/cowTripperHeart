package br.com.cowdash.heart.log

import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.LogSink

/**
 * Porta de log do núcleo: mascara dados pessoais ([LogMask]), carimba a hora do aparelho, grava no [ring]
 * e repassa a linha já mascarada e carimbada a [next] (logcat, tela…), se houver.
 *
 * O texto bruto nunca sai daqui: nem o anel nem [next] o veem. O carimbo é `HH:mm:ss` (a porta de relógio
 * só dá a hora do dia) e é posto depois da máscara.
 */
internal class MaskedLogSink(
    private val ring: LogRing,
    private val clock: HeartClock,
    private val next: LogSink? = null,
) : LogSink {
    override fun line(text: String) {
        val line = stamp() + " " + LogMask.mask(text)
        ring.append(line)
        next?.line(line)
    }

    private fun stamp(): String {
        val t = clock.timeOfDay()
        return two(t.hour) + ":" + two(t.minute) + ":" + two(t.second)
    }

    private fun two(n: Int): String = n.toString().padStart(2, '0')
}
