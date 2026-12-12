package br.com.cowdash.heart.protocol.dash

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DashFrameTest {
    // comportamento atual; não mudar sem testar na moto (paridade com ios/CowDash/DashProtocol.swift)
    @Test
    fun `quadro com um tlv`() {
        val f = DashFrame.frame(7, listOf(Tlv.ofByte(5, 86, 0x55)))
        assertEquals(Vectors.QUADRO_UM_TLV, f.toHex())
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `parse devolve o cabecalho e o tlv`() {
        val t = DashFrame.parse(DashFrame.frame(7, listOf(Tlv.ofByte(5, 86, 0x55))))
        assertEquals(2, t.size)
        assertEquals(2, t[0].group)
        assertEquals(1, t[0].id)
        assertEquals("4B 31 47 20 07", t[0].data.toHex())
        assertEquals(5, t[1].group)
        assertEquals(86, t[1].id)
        assertEquals(0x55, t[1].firstByte())
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `entrada curta devolve lista vazia`() {
        assertEquals(0, DashFrame.parse(ByteArray(7)).size)
        assertEquals(0, DashFrame.parse(ByteArray(0)).size)
    }

    // comportamento atual; não mudar sem testar na moto (parece peculiaridade do protocolo)
    @Test
    fun `quadro que comeca pelo brilho nao conta o cabecalho e o parse descarta o ultimo tlv`() {
        val f = DashFrame.frame(1, listOf(Tlv.ofByte(6, 8, 255), Tlv.ofByte(6, 3, 0x55)))
        assertEquals(Vectors.QUADRO_BRILHO, f.toHex())
        val t = DashFrame.parse(f)
        assertEquals(2, t.size)
        assertEquals(2, t[0].group)
        assertEquals(6, t[1].group)
        assertEquals(8, t[1].id)
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `texto em latin1 corta em 19 e troca o que nao cabe por interrogacao`() {
        assertEquals(
            Vectors.TEXTO_CORTADO_EM_19,
            DashFrame.frame(1, listOf(Tlv.ofText(6, 11, "ABCDEFGHIJKLMNOPQRSTUVWXYZ", 19))).toHex(),
        )
        assertEquals(Vectors.TEXTO_LATIN1, DashFrame.frame(1, listOf(Tlv.ofText(6, 11, "José A中B", 19))).toHex())
    }

    // bug do PIX com o idioma do aparelho: o hex nunca depende de locale
    @Test
    fun `hex e sempre maiusculo com dois digitos`() {
        assertEquals("0A", hex2(10))
        assertEquals("FF", hex2(255))
        assertEquals("00 0F AB", byteArrayOf(0, 15, 0xAB.toByte()).toHex())
    }

    // quadros truncados ou lixo nunca derrubam o app
    @Test
    fun `parse nunca lanca excecao`() {
        val valid = DashFrame.frame(9, listOf(Tlv.ofByte(5, 86, 0x55), Tlv.ofText(6, 11, "Moto", 19)))
        for (n in valid.indices) DashFrame.parse(valid.copyOf(n))
        val random = Random(42)
        repeat(2000) { DashFrame.parse(random.nextBytes(random.nextInt(0, 80))) }
        // comprimento declarado maior que o quadro: lê só o que existe
        val lying = valid.copyOf()
        lying[pos(0) + 3] = 0x7F
        assertTrue(DashFrame.parse(lying).isNotEmpty())
    }

    private fun pos(tlv: Int): Int = 17 + tlv

    @Test
    fun `tlv fora da faixa e recusado`() {
        assertFailsWith<IllegalArgumentException> { Tlv(256, 0, ByteArray(0)) }
        assertFailsWith<IllegalArgumentException> { Tlv(0, -1, ByteArray(0)) }
    }
}
