package br.com.cowdash.heart.protocol.dash

import br.com.cowdash.heart.platform.TimeOfDay
import br.com.cowdash.heart.protocol.dash.DashFrame.NO
import br.com.cowdash.heart.protocol.dash.DashFrame.YES

/** Distância no formato do painel: [value] e [unit] (48 = metros, 16 = décimos de km). */
internal data class DashDistance(
    val value: Int,
    val unit: Int,
)

/** Mensagens prontas do painel. */
internal object DashMessages {
    /** Estados de chamada do painel (como o app original): 10 = tocando, 50 = sem chamada. */
    const val CALL_RINGING = 10
    const val CALL_IDLE = 50

    private const val UNIT_METERS = 48
    private const val UNIT_KM_X10 = 16
    private const val CALLER_MAX = 19
    private const val STREET_MAX = 19
    private const val POI_MAX = 5
    private const val POI_LABEL_MAX = 19

    fun callState(state: Int): List<Tlv> = listOf(Tlv.ofByte(5, 0x21, state), Tlv.ofByte(5, 0x4D, 50))

    /** Nome de quem liga em latin1, até 19 caracteres, sem terminador (vai cifrado). */
    fun callerBytes(name: String): ByteArray {
        val cut = name.take(CALLER_MAX)
        return ByteArray(cut.length) { latin1Byte(cut[it]) }
    }

    fun navStart(): List<Tlv> = listOf(Tlv.ofByte(5, 86, YES))

    fun navActive(): List<Tlv> = listOf(Tlv.ofByte(6, 5, YES))

    fun navEnd(): List<Tlv> = listOf(Tlv.ofByte(5, 86, NO))

    fun navInactive(): List<Tlv> = listOf(Tlv.ofByte(6, 5, NO))

    /**
     * Distância no formato do painel. Até 100 m arredonda de 10 em 10, depois de 50 em 50 (meio para cima);
     * até 999 m vai em metros, acima disso em décimos de km (máximo 65535). Negativo vira 0.
     */
    fun distance(meters: Int): DashDistance {
        val m = maxOf(meters, 0).toLong()
        val rounded = if (m <= 100) ((m + 9) / 10) * 10 else ((m + 49) / 50) * 50
        if (rounded <= 999) return DashDistance(rounded.toInt(), UNIT_METERS)
        return DashDistance(minOf(65535L, (rounded + 50) / 100).toInt(), UNIT_KM_X10)
    }

    /**
     * Seta + distâncias: 14 TLVs com rua, 13 sem. [eta] = "HHMM", [remaining] = "HHMMDD" (ASCII).
     * [projectionOn] é a marca de projeção (06 05): só "ligada" quando há vídeo; senão o painel espera vídeo
     * e dá tempo esgotado. No Android era estado global; aqui vem como parâmetro.
     */
    @Suppress("LongParameterList")
    fun navStep(
        maneuver: Int,
        exit: Int,
        metersToTurn: Int,
        metersLeft: Int,
        eta: String,
        remaining: String,
        remainingUnit: Int,
        street: String?,
        projectionOn: Boolean,
    ): List<Tlv> {
        val turn = distance(metersToTurn)
        val left = distance(metersLeft)
        val tlvs = ArrayList<Tlv>(14)
        tlvs.add(Tlv.ofByte(5, 2, maneuver))
        tlvs.add(Tlv.ofByte(5, 3, exit))
        tlvs.add(Tlv.ofShort(5, 4, turn.value))
        tlvs.add(Tlv.ofByte(5, 6, turn.unit))
        tlvs.add(Tlv(5, 8, ascii(eta)))
        tlvs.add(Tlv.ofByte(5, 84, UNIT_METERS))
        tlvs.add(Tlv.ofShort(5, 9, left.value))
        tlvs.add(Tlv.ofByte(5, 70, left.unit))
        tlvs.add(Tlv.ofByte(5, 10, YES))
        tlvs.add(Tlv(5, 11, ascii(remaining)))
        tlvs.add(Tlv.ofByte(5, 85, remainingUnit))
        if (street != null) tlvs.add(Tlv.ofText(5, 1, street, STREET_MAX))
        tlvs.add(Tlv.ofByte(6, 5, if (projectionOn) YES else NO))
        tlvs.add(Tlv.ofByte(6, 13, NO))
        return tlvs
    }

    /** ASCII puro: o que passa de 127 vira '?'. */
    private fun ascii(text: String): ByteArray =
        ByteArray(text.length) { if (text[it].code <= 127) text[it].code.toByte() else '?'.code.toByte() }

    fun clock(time: TimeOfDay): Tlv =
        Tlv(6, 6, byteArrayOf(time.hour.toByte(), time.minute.toByte(), time.second.toByte()))

    /**
     * Lista de pontos próximos do [type] (10 posto, 11 restaurante, 12 Royal Enfield, 13 estacionamento): duas
     * mensagens, a primeira com o tipo (05 2E) e a segunda com os 5 itens (05 2F–33), cada rótulo em até 19
     * caracteres e o item sem rótulo com um byte 0. Rótulos além do quinto são ignorados.
     */
    fun poiList(
        type: Int,
        labels: List<String>,
    ): List<List<Tlv>> =
        listOf(
            listOf(Tlv.ofByte(5, 0x2E, type)),
            List(POI_MAX) { i ->
                if (i < labels.size) Tlv.ofText(5, 0x2F + i, labels[i], POI_LABEL_MAX) else Tlv.ofByte(5, 0x2F + i, 0)
            },
        )

    /** Pede ao painel a chave RSA (início ou repetição da autenticação). */
    fun askAuth(): List<Tlv> = listOf(Tlv.ofByte(8, 4, 1))

    /** Quadros de abertura, na ordem em que o painel espera. */
    fun openingBurst(
        deviceName: String,
        time: TimeOfDay,
    ): List<List<Tlv>> =
        listOf(
            listOf(Tlv.ofByte(8, 4, 1)),
            listOf(Tlv.ofText(6, 11, deviceName, 19)),
            listOf(clock(time)),
            listOf(Tlv.ofByte(5, 87, YES)),
            listOf(Tlv.ofByte(5, 86, NO)),
            listOf(Tlv.ofByte(6, 5, NO)),
            listOf(Tlv.ofByte(5, 23, NO)),
            listOf(Tlv(10, 2, byteArrayOf(0xAA.toByte(), 0x55, 0, 0, 0, 0, 0, 0))),
            listOf(
                Tlv.ofByte(6, 8, 255),
                Tlv.ofByte(6, 3, YES),
                Tlv.ofByte(6, 4, 162),
                Tlv.ofByte(6, 15, NO),
                Tlv.ofByte(6, 1, 1),
                Tlv.ofByte(5, 76, 19),
                Tlv.ofShort(5, 45, 0),
                Tlv.ofByte(5, 27, 25),
                Tlv.ofByte(5, 33, 50),
                Tlv.ofByte(5, 77, 50),
            ),
        )
}
