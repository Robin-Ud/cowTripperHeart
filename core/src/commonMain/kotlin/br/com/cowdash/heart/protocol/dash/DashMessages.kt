package br.com.cowdash.heart.protocol.dash

import br.com.cowdash.heart.platform.TimeOfDay
import br.com.cowdash.heart.protocol.dash.DashFrame.NO
import br.com.cowdash.heart.protocol.dash.DashFrame.YES

/** Mensagens prontas do painel. */
internal object DashMessages {
    fun clock(time: TimeOfDay): Tlv =
        Tlv(6, 6, byteArrayOf(time.hour.toByte(), time.minute.toByte(), time.second.toByte()))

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
