package br.com.cowdash.heart.protocol.dash

import kotlin.math.min

/** Quadro do painel: comprimento, contagem de TLVs, cabeçalho "K1G ", sequência e os TLVs. */
internal object DashFrame {
    const val YES = 0x55
    const val NO = 0xAA

    private val HEADER_TLV =
        byteArrayOf(0, 0, 0, 0, 2, 1, 0, 5, 'K'.code.toByte(), '1'.code.toByte(), 'G'.code.toByte(), ' '.code.toByte())
    private const val FIXED = 4 + 12 + 1

    fun frame(
        seq: Int,
        tlvs: List<Tlv>,
    ): ByteArray {
        // Quando o quadro já começa pelo brilho (06 08) a contagem não inclui o cabeçalho.
        val startsWithBrightness = tlvs.isNotEmpty() && tlvs[0].group == 6 && tlvs[0].id == 8
        val count = tlvs.size + if (startsWithBrightness) 0 else 1
        val total = FIXED + tlvs.sumOf { 4 + it.data.size }
        require(total <= 0xFFFF) { "quadro grande demais: $total" }
        val out = ByteArray(total)
        out[0] = (total shr 8).toByte()
        out[1] = total.toByte()
        out[2] = (count shr 8).toByte()
        out[3] = count.toByte()
        HEADER_TLV.copyInto(out, 4)
        out[16] = seq.toByte()
        var pos = FIXED
        for (t in tlvs) {
            out[pos] = t.group.toByte()
            out[pos + 1] = t.id.toByte()
            out[pos + 2] = (t.data.size shr 8).toByte()
            out[pos + 3] = t.data.size.toByte()
            t.data.copyInto(out, pos + 4)
            pos += 4 + t.data.size
        }
        return out
    }

    /** Lê os TLVs de um quadro. Entrada curta, truncada ou lixo devolve o que deu para ler, nunca exceção. */
    fun parse(frame: ByteArray): List<Tlv> {
        val result = ArrayList<Tlv>()
        if (frame.size < 8) return result
        var expected = (frame.u(2) shl 8) or frame.u(3)
        if (expected <= 0) expected = Int.MAX_VALUE
        var pos = 8
        while (result.size < expected && pos + 4 <= frame.size) {
            val len = (frame.u(pos + 2) shl 8) or frame.u(pos + 3)
            val end = min(pos + 4 + len, frame.size)
            result.add(Tlv(frame.u(pos), frame.u(pos + 1), frame.copyOfRange(pos + 4, end)))
            pos = end
        }
        return result
    }
}
