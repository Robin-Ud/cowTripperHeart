package br.com.cowdash.heart.protocol.dash

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DashMessagesTest {
    private fun dist(
        meters: Int,
        value: Int,
        unit: Int,
    ) = assertEquals(DashDistance(value, unit), DashMessages.distance(meters), "metros=$meters")

    private fun step(
        street: String?,
        projection: Boolean = false,
        maneuver: Int = 21,
        exit: Int = 250,
        toTurn: Int = 1500,
        left: Int = 1234,
    ) = DashMessages.navStep(maneuver, exit, toTurn, left, "1435", "012000", 32, street, projection)

    private fun find(
        tlvs: List<Tlv>,
        group: Int,
        id: Int,
    ): Tlv = tlvs.firstOrNull { it.group == group && it.id == id } ?: throw AssertionError("TLV $group/$id ausente")

    // comportamento atual; não mudar sem testar na moto (arredondamento da distância do painel)
    @Test
    fun `distancia arredonda como o android`() {
        dist(0, 0, 48)
        dist(1, 10, 48)
        dist(101, 150, 48)
        dist(949, 950, 48)
        dist(951, 10, 16)
        dist(1234, 13, 16)
        // comportamento atual; não mudar sem testar na moto: painel mostra 1,6 km para 1550 m
        dist(1550, 16, 16)
        dist(-5, 0, 48)
        dist(10_000_000, 65535, 16)
    }

    @Test
    fun `distancia extrema nunca estoura nem fica negativa`() {
        dist(Int.MAX_VALUE, 65535, 16)
        dist(Int.MIN_VALUE, 0, 48)
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `navStep tem 14 tlvs ou 13 sem rua`() {
        assertEquals(14, step("Rua X").size)
        assertEquals(13, step(null).size)
    }

    // comportamento atual; não mudar sem testar na moto (marca de projeção 06 05 segue a flag)
    @Test
    fun `navStep marca a projecao conforme a flag`() {
        assertEquals(DashFrame.NO, find(step("Rua X", projection = false), 6, 5).firstByte())
        assertEquals(DashFrame.YES, find(step("Rua X", projection = true), 6, 5).firstByte())
    }

    @Test
    fun `navStep corta a rua em 19 caracteres`() {
        val street = find(step("A".repeat(40)), 5, 1)
        assertEquals(20, street.data.size)
        assertEquals(0, street.data[19].toInt())
    }

    // comportamento atual; não mudar sem testar na moto (quadros gerados pelo DashProtocol.java)
    @Test
    fun `navStep bate com os vetores dourados do android`() {
        assertEquals(Vectors.NAV_STEP_COM_RUA_SEQ5, DashFrame.frame(5, step("Rua X")).toHex())
        assertEquals(Vectors.NAV_STEP_SEM_RUA_SEQ6, DashFrame.frame(6, step(null)).toHex())
        val roundabout = DashMessages.navStep(4, 2, 80, 120000, "0905", "020000", 16, "Av. São João", false)
        assertEquals(Vectors.NAV_STEP_ROTATORIA_SEQ7, DashFrame.frame(7, roundabout).toHex())
        assertEquals(Vectors.NAV_STEP_PROJECAO_SEQ8, DashFrame.frame(8, step("Rua X", projection = true)).toHex())
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `estado de chamada bate com os vetores dourados do android`() {
        assertEquals(
            Vectors.CHAMADA_TOCANDO_SEQ9,
            DashFrame.frame(9, DashMessages.callState(DashMessages.CALL_RINGING)).toHex(),
        )
        assertEquals(
            Vectors.CHAMADA_LIVRE_SEQ10,
            DashFrame.frame(10, DashMessages.callState(DashMessages.CALL_IDLE)).toHex(),
        )
    }

    @Test
    fun `mensagens de navegacao ativa e inativa`() {
        assertEquals("05 56 [55]", DashMessages.navStart().single().toString())
        assertEquals("06 05 [55]", DashMessages.navActive().single().toString())
        assertEquals("05 56 [AA]", DashMessages.navEnd().single().toString())
        assertEquals("06 05 [AA]", DashMessages.navInactive().single().toString())
    }

    // comportamento atual; não mudar sem testar na moto (nome de quem liga em latin1)
    @Test
    fun `callerBytes em latin1`() {
        assertEquals("4A 6F 73 E9", DashMessages.callerBytes("José").toHex())
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `callerBytes troca caractere acima de 255 por interrogacao`() {
        assertEquals("41 3F 42", DashMessages.callerBytes("A中B").toHex())
    }

    // comportamento atual; não mudar sem testar na moto (corte em 19 caracteres, sem terminador)
    @Test
    fun `callerBytes corta em 19`() {
        val b = DashMessages.callerBytes("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
        assertEquals(19, b.size)
        assertEquals('S'.code.toByte(), b[18])
    }

    @Test
    fun `callerBytes vazio devolve vazio`() {
        assertEquals(0, DashMessages.callerBytes("").size)
    }

    @Test
    fun `tlv fora de faixa e recusado`() {
        assertFailsWith<IllegalArgumentException> { Tlv(256, 0, ByteArray(0)) }
    }

    @Test
    fun `nomes de botoes e conjunto de ecos`() {
        assertEquals("atender", buttonName(23))
        assertEquals("tocar música", buttonName(24))
        assertEquals("play/pausa", buttonName(5))
        assertEquals("desconhecido", buttonName(99))
        assertEquals("desconhecido", buttonName(-1))
        assertEquals(false, 23 in ECHO_BUTTONS)
        assertEquals(false, 24 in ECHO_BUTTONS)
        assertEquals(17, ECHO_BUTTONS.size)
    }

    private fun texts(tlvs: List<Tlv>) = tlvs.map { it.toString() }

    // vetores derivados a mão do ofText do Java: grupo 05, id 2E/2F.., dados em latin1 com zero no fim
    @Test
    fun `lista de pontos proximos tem duas mensagens`() {
        val msgs = DashMessages.poiList(10, listOf("Ab 10m", "C 1.2km"))
        assertEquals(2, msgs.size)
        assertEquals(listOf("05 2E [0A]"), texts(msgs[0]))
        assertEquals(
            listOf(
                "05 2F [41 62 20 31 30 6D 00]",
                "05 30 [43 20 31 2E 32 6B 6D 00]",
                "05 31 [00]",
                "05 32 [00]",
                "05 33 [00]",
            ),
            texts(msgs[1]),
        )
    }

    @Test
    fun `lista de pontos proximos vazia manda zeros`() {
        val msgs = DashMessages.poiList(13, emptyList())
        assertEquals(listOf("05 2E [0D]"), texts(msgs[0]))
        assertEquals(listOf("05 2F [00]", "05 30 [00]", "05 31 [00]", "05 32 [00]", "05 33 [00]"), texts(msgs[1]))
    }

    @Test
    fun `lista de pontos proximos ignora rotulos alem do quinto e corta em 19`() {
        val msgs = DashMessages.poiList(11, List(7) { "R$it" } + "")
        assertEquals(5, msgs[1].size)
        assertEquals("05 33 [52 34 00]", msgs[1][4].toString())
        val longo = DashMessages.poiList(11, listOf("ABCDEFGHIJKLMNOPQRSTU"))[1][0]
        assertEquals(20, longo.data.size)
        assertEquals(0, longo.data[19].toInt())
        assertEquals(0x53, longo.data[18].toInt())
    }
}
