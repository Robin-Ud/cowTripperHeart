package br.com.cowdash.heart.protocol.dash

/**
 * Vetores dourados do protocolo do painel. Os quadros de abertura vieram do `DashProtocol.java` do Android
 * (validado na moto), rodando com nome "Tripper do Teste" e hora 09:05:07. Mudou aqui de propósito? Teste na moto.
 */
object Vectors {
    const val QUADRO_UM_TLV = "00 16 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 07 05 56 00 01 55"
    const val QUADRO_BRILHO = "00 1B 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 01 06 08 00 01 FF 06 03 00 01 55"
    const val PEDE_AUTH_SEQ4 = "00 16 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 04 08 04 00 01 01"
    const val RELOGIO_23_59_58_SEQ3 = "00 18 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 03 06 06 00 03 17 3B 3A"
    const val TEXTO_CORTADO_EM_19 =
        "00 29 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 01 06 0B 00 14 " +
            "41 42 43 44 45 46 47 48 49 4A 4B 4C 4D 4E 4F 50 51 52 53 00"
    const val TEXTO_LATIN1 = "00 1E 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 01 06 0B 00 09 4A 6F 73 E9 20 41 3F 42 00"

    val ABERTURA =
        listOf(
            "00 16 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 01 08 04 00 01 01",
            "00 26 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 02 06 0B 00 11 54 72 69 70 70 65 72 20 64 6F 20 54 65 73 74 65 00",
            "00 18 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 03 06 06 00 03 09 05 07",
            "00 16 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 04 05 57 00 01 55",
            "00 16 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 05 05 56 00 01 AA",
            "00 16 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 06 06 05 00 01 AA",
            "00 16 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 07 05 17 00 01 AA",
            "00 1D 00 02 00 00 00 00 02 01 00 05 4B 31 47 20 08 0A 02 00 08 AA 55 00 00 00 00 00 00",
            "00 44 00 0A 00 00 00 00 02 01 00 05 4B 31 47 20 09 06 08 00 01 FF 06 03 00 01 55 06 04 00 01 A2 " +
                "06 0F 00 01 AA 06 01 00 01 01 05 4C 00 01 13 05 2D 00 02 00 00 05 1B 00 01 19 05 21 00 01 32 " +
                "05 4D 00 01 32",
        )
}
