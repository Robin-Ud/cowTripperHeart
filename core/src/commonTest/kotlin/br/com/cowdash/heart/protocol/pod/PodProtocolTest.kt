package br.com.cowdash.heart.protocol.pod

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PodProtocolTest {
    private fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { (it.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0') }

    private fun zeros(n: Int): String = " 00".repeat(n)

    private fun u(
        bytes: ByteArray,
        i: Int,
    ): Int = bytes[i].toInt() and 0xFF

    private fun confereCrc(p: ByteArray) {
        assertEquals(20, p.size)
        val crc = PodProtocol.crc16(p.copyOf(18))
        assertEquals(crc shr 8, u(p, 18))
        assertEquals(crc and 0xFF, u(p, 19))
    }

    // referência independente: CRC-16/CCITT-FALSE, valor de conferência padrão
    @Test
    fun `crc padrao`() {
        assertEquals(0x29B1, PodProtocol.crc16("123456789".encodeToByteArray()))
    }

    @Test
    fun `todo pacote tem 20 bytes e crc`() {
        confereCrc(PodProtocol.ping())
        confereCrc(PodProtocol.showPin())
        confereCrc(PodProtocol.clock(14, 35))
        confereCrc(PodProtocol.pin("1"))
        confereCrc(PodProtocol.navigation(0x15, 250, 1500, -1, false))
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `pacotes conhecidos`() {
        assertEquals("03" + zeros(17) + " 45 D9", hex(PodProtocol.ping()))
        assertEquals("21 01" + zeros(16) + " 50 A7", hex(PodProtocol.showPin()))
        assertEquals("50 0E 23" + zeros(15) + " 07 CE", hex(PodProtocol.clock(14, 35)))
        assertEquals(
            "10 11 15 00 FA 01 00 FF FF FF 41 00 0F 02 00 00 00 00 A5 C9",
            hex(PodProtocol.navigation(0x15, 250, 1500, -1, false)),
        )
    }

    @Test
    fun `relogio fora da faixa`() {
        assertEquals("50 00 00" + zeros(15) + " 4C CB", hex(PodProtocol.clock(24, 0)))
        assertEquals("50 17 00" + zeros(15) + " 20 64", hex(PodProtocol.clock(-1, 60)))
        assertEquals(hex(PodProtocol.clock(14, 35)), hex(PodProtocol.clock(38, 95)))
    }

    @Test
    fun `distancia nunca usa unidade 0`() {
        val metros = intArrayOf(-5, 0, 1, 999, 1000, 1550, 99_999, 10_000_000, Int.MAX_VALUE)
        for (m in metros) {
            val un = PodProtocol.distance(m)[2]
            assertTrue(un == 1 || un == 2, "unidade para $m = $un")
        }
        assertEquals("03 E7 01", hex(PodProtocol.distance(999).toBytes()))
        assertEquals("00 0A 02", hex(PodProtocol.distance(1000).toBytes()))
        assertEquals("00 10 02", hex(PodProtocol.distance(1550).toBytes()))
        assertEquals("00 0A 02", hex(PodProtocol.distance(1049).toBytes()))
        assertEquals("00 0B 02", hex(PodProtocol.distance(1050).toBytes()))
        assertEquals("00 13 02", hex(PodProtocol.distance(1949).toBytes()))
        assertEquals("00 14 02", hex(PodProtocol.distance(1950).toBytes()))
        assertEquals("00 14 02", hex(PodProtocol.distance(1999).toBytes()))
        assertEquals("FF FF 02", hex(PodProtocol.distance(Int.MAX_VALUE).toBytes()))
        assertEquals("FF FF 02", hex(PodProtocol.distance(10_000_000).toBytes()))
    }

    private fun IntArray.toBytes(): ByteArray = ByteArray(size) { this[it].toByte() }

    @Test
    fun `distancia negativa nao vira campo vazio`() {
        assertEquals(
            hex(PodProtocol.navigation(0x15, 0, 0, -1, false)),
            hex(PodProtocol.navigation(0x15, -1, -1, -1, false)),
        )
        val a = PodProtocol.alert(PodProtocol.ICON_BATTERY, -5, -5, false)
        for (i in intArrayOf(3, 4, 5, 11, 12, 13)) assertTrue(u(a, i) != 0xFF, "byte $i")
        assertEquals(1, u(a, 5))
        assertEquals(1, u(a, 13))
        assertEquals(0x50, u(a, 6))
        val n = PodProtocol.navigation(0x15, 100, -1, -1, false)
        assertEquals(0, u(n, 11))
        assertEquals(0, u(n, 12))
        assertEquals(1, u(n, 13))
    }

    @Test
    fun `pacotes sem tela`() {
        assertEquals(
            "21 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 40 45",
            hex(PodProtocol.resume()),
        )
        assertEquals(
            "40 05 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 ED 5E",
            hex(PodProtocol.callIcon()),
        )
    }

    @Test
    fun `bussola pacote`() {
        assertEquals(
            "10 11 41 00 00 00 00 FF 00 00 00 FF FF FF 10 00 00 00 94 76",
            hex(PodProtocol.compass(0f, false)),
        )
        assertEquals(
            "10 11 41 00 00 00 01 FF 00 00 00 FF FF FF 20 00 00 00 BB EA",
            hex(PodProtocol.compass(90f, true)),
        )
    }

    @Test
    fun `intensidade`() {
        assertEquals(0x50, PodProtocol.intensity(-1))
        assertEquals(0x50, PodProtocol.intensity(0))
        assertEquals(0x50, PodProtocol.intensity(10))
        assertEquals(0x40, PodProtocol.intensity(11))
        assertEquals(0x40, PodProtocol.intensity(20))
        assertEquals(0x30, PodProtocol.intensity(21))
        assertEquals(0x30, PodProtocol.intensity(45))
        assertEquals(0x20, PodProtocol.intensity(46))
        assertEquals(0x20, PodProtocol.intensity(70))
        assertEquals(0x10, PodProtocol.intensity(71))
        assertEquals(0x10, PodProtocol.intensity(95))
        assertEquals(0x00, PodProtocol.intensity(96))
    }

    @Test
    fun `setores da bussola`() {
        assertEquals(0x10, PodProtocol.compassSector(0f))
        assertEquals(0x50, PodProtocol.compassSector(22.5f))
        assertEquals(0x20, PodProtocol.compassSector(90f))
        assertEquals(0x40, PodProtocol.compassSector(180f))
        assertEquals(0x30, PodProtocol.compassSector(270f))
        assertEquals(0x60, PodProtocol.compassSector(-45f))
        assertEquals(0x10, PodProtocol.compassSector(720f))
    }

    @Test
    fun `icones de rotatoria`() {
        assertEquals(0x3B, PodProtocol.icon(9, 0))
        assertEquals(0x3B, PodProtocol.icon(60, 0))
        assertEquals(PodProtocol.ICON_STRAIGHT, PodProtocol.icon(9, 0))
        assertEquals(0x31, PodProtocol.icon(49, 0))
        assertEquals(0x32, PodProtocol.icon(49, 1))
        assertEquals(0x3A, PodProtocol.icon(49, 9))
        assertEquals(0x31, PodProtocol.icon(49, 10))
        assertEquals(0x31, PodProtocol.icon(10, 10))
        assertEquals(0x31, PodProtocol.icon(49, 21))
        assertEquals(0x33, PodProtocol.icon(10, 2))
        assertEquals(-1, PodProtocol.icon(11, 0))
    }

    @Test
    fun `tabela de icones`() {
        val esperado =
            mapOf(
                0 to 0x00,
                1 to 0x01,
                2 to 0x02,
                3 to 0x03,
                4 to 0x04,
                27 to 0x1B,
                5 to 0x05,
                6 to 0x06,
                7 to 0x2D,
                8 to 0x2E,
                9 to 0x3B,
                60 to 0x3B,
                20 to 0x14,
                21 to 0x15,
                22 to 0x16,
                23 to 0x17,
                24 to 0x18,
                25 to 0x19,
                26 to 0x3D,
                28 to 0x1C,
                29 to 0x1D,
                30 to 0x1E,
                43 to 0x28,
                44 to 0x27,
                62 to 0x3E,
            )
        for ((codigo, icone) in esperado) assertEquals(icone, PodProtocol.icon(codigo, 0), "codigo $codigo")
        for (code in intArrayOf(10, 49)) {
            assertEquals(0x31, PodProtocol.icon(code, 0))
            assertEquals(0x31, PodProtocol.icon(code, 255))
            for (saida in 1..9) assertEquals(0x32 + saida - 1, PodProtocol.icon(code, saida))
        }
        assertEquals(-1, PodProtocol.icon(11, 0))
        assertEquals(-1, PodProtocol.icon(-1, 0))
        assertEquals(-1, PodProtocol.icon(255, 0))
    }

    @Test
    fun `radar e noite`() {
        assertEquals(0x3C, u(PodProtocol.navigation(0x15, 100, 500, 300, false), 7))
        assertEquals(0xFF, u(PodProtocol.navigation(0x15, 100, 500, 301, false), 7))
        val dia = u(PodProtocol.navigation(0x15, 100, 500, 300, false), 6)
        val noite = u(PodProtocol.navigation(0x15, 100, 500, 300, true), 6)
        assertEquals(dia + 1, noite)
    }

    @Test
    fun `pin corta em 6`() {
        val p = PodProtocol.pin(" 123456789 ")
        assertEquals(0x20, u(p, 0))
        assertEquals("123456", p.decodeToString(1, 7))
        assertEquals(0, u(p, 7))
    }

    @Test
    fun `pin so com digitos`() {
        confereDigitos("", "")
        confereDigitos("abc", "")
        confereDigitos("12 34 56", "123456")
        confereDigitos("12é4", "124")
        confereDigitos("١٢٣456", "456")
        confereDigitos("1234567", "123456")
    }

    private fun confereDigitos(
        entrada: String,
        esperado: String,
    ) {
        val p = PodProtocol.pin(entrada)
        assertEquals(0x20, u(p, 0))
        for (i in 0 until 6) {
            val b = if (i < esperado.length) esperado[i].code else 0
            assertEquals(b, u(p, i + 1), "byte ${i + 1} de \"$entrada\"")
        }
        assertEquals(0, u(p, 7))
    }
}
