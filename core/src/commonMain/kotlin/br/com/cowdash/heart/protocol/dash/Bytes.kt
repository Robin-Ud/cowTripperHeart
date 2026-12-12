package br.com.cowdash.heart.protocol.dash

/** Hex maiúsculo de dois dígitos, independente do idioma do aparelho. */
internal fun hex2(value: Int): String = (value and 0xFF).toString(16).uppercase().padStart(2, '0')

internal fun ByteArray.toHex(): String = joinToString(" ") { hex2(it.toInt()) }

/** Um caractere em latin1; acima de 255 vira '?'. */
internal fun latin1Byte(c: Char): Byte = if (c.code <= 255) c.code.toByte() else '?'.code.toByte()

internal fun ByteArray.u(index: Int): Int = this[index].toInt() and 0xFF
