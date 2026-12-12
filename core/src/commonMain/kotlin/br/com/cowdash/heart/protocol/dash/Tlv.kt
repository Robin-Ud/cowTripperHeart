package br.com.cowdash.heart.protocol.dash

/** Um item do quadro do painel: grupo, id e dados (comprimento de 16 bits). */
internal class Tlv(
    val group: Int,
    val id: Int,
    val data: ByteArray,
) {
    init {
        require(group in 0..255) { "grupo fora de 0–255: $group" }
        require(id in 0..255) { "id fora de 0–255: $id" }
        require(data.size <= MAX_DATA) { "dados grandes demais: ${data.size}" }
    }

    /** Primeiro byte dos dados (0–255), ou -1 se não houver dados. */
    fun firstByte(): Int = if (data.isEmpty()) -1 else data[0].toInt() and 0xFF

    override fun toString(): String = "${hex2(group)} ${hex2(id)} [${data.toHex()}]"

    companion object {
        const val MAX_DATA = 0xFFFF

        fun ofByte(
            group: Int,
            id: Int,
            value: Int,
        ): Tlv = Tlv(group, id, byteArrayOf(value.toByte()))

        fun ofShort(
            group: Int,
            id: Int,
            value: Int,
        ): Tlv = Tlv(group, id, byteArrayOf((value shr 8).toByte(), value.toByte()))

        /** Texto em latin1 terminado em zero, cortado em [maxChars]; o que não cabe em um byte vira '?'. */
        fun ofText(
            group: Int,
            id: Int,
            text: String,
            maxChars: Int,
        ): Tlv {
            val cut = text.take(maxChars)
            val out = ByteArray(cut.length + 1)
            for (i in cut.indices) out[i] = latin1Byte(cut[i])
            return Tlv(group, id, out)
        }
    }
}
