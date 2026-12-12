package br.com.cowdash.heart.search

import kotlin.math.abs
import kotlin.math.floor

/** Tempo máximo de cada chamada de rede (busca, reserva e rota), em milissegundos. */
internal const val HTTP_TIMEOUT_MS: Int = 8000

private const val UNRESERVED = "-_.*"
private const val HEX = "0123456789ABCDEF"

/**
 * Codifica como `application/x-www-form-urlencoded` em UTF-8 (espaço vira `+`), igual ao URLEncoder do Java,
 * para a URL não depender de nenhuma biblioteca de plataforma.
 */
internal fun formUrlEncode(text: String): String {
    val out = StringBuilder()
    for (byte in text.encodeToByteArray()) {
        val value = byte.toInt() and 0xFF
        val ch = value.toChar()
        when {
            value < 0x80 && (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch in UNRESERVED) -> out.append(ch)
            ch == ' ' -> out.append('+')
            else -> out.append('%').append(HEX[value shr 4]).append(HEX[value and 0x0F])
        }
    }
    return out.toString()
}

/**
 * Número com [decimals] casas e ponto decimal, sempre (nunca a vírgula do idioma do aparelho). Arredonda
 * metade para longe do zero e não escreve "-0,000". Valor não finito vira "0" com as casas pedidas.
 */
internal fun fixedDecimal(
    value: Double,
    decimals: Int,
): String {
    require(decimals in 0..9) { "casas decimais fora de 0–9: $decimals" }
    var scale = 1L
    repeat(decimals) { scale *= 10 }
    val finite = if (value.isNaN() || value.isInfinite()) 0.0 else value
    val scaled = floor(abs(finite) * scale + 0.5).toLong()
    val negative = finite < 0 && scaled != 0L
    val whole = scaled / scale
    val fraction = (scaled % scale).toString().padStart(decimals, '0')
    val sign = if (negative) "-" else ""
    return if (decimals == 0) "$sign$whole" else "$sign$whole.$fraction"
}
