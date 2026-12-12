package br.com.cowdash.heart.nav

import kotlin.test.Test
import kotlin.test.assertEquals

class ManobraTest {
    // referência independente: CHANGELOG v1.04 "ímpar = direita", validado na moto (commit 0bca27d)
    @Test
    fun `ímpar é direita em convergir, bifurcação e saída (setas espelhadas)`() {
        assertEquals(3, dashManeuver("merge", "right"))
        assertEquals(3, dashManeuver("merge", "slight right"))
        assertEquals(4, dashManeuver("merge", "left"))
        assertEquals(27, dashManeuver("merge", "straight"))
        assertEquals(5, dashManeuver("fork", "right"))
        assertEquals(6, dashManeuver("fork", "slight left"))
        assertEquals(9, dashManeuver("fork", "straight"))
        assertEquals(7, dashManeuver("off ramp", "right"))
        assertEquals(8, dashManeuver("off ramp", "left"))
        assertEquals(9, dashManeuver("off ramp", ""))
    }

    // referência independente: validado na moto na 1.04 (SPEC §7.3)
    @Test
    fun `curvas, chegada e partida`() {
        assertEquals(0, dashManeuver("arrive", ""))
        assertEquals(1, dashManeuver("arrive", "left"))
        assertEquals(2, dashManeuver("arrive", "right"))
        assertEquals(60, dashManeuver("depart", ""))
        assertEquals(20, dashManeuver("turn", "left"))
        assertEquals(21, dashManeuver("turn", "right"))
        assertEquals(22, dashManeuver("turn", "sharp left"))
        assertEquals(23, dashManeuver("turn", "sharp right"))
        assertEquals(24, dashManeuver("turn", "slight left"))
        assertEquals(25, dashManeuver("turn", "slight right"))
        assertEquals(26, dashManeuver("turn", "uturn"))
        assertEquals(20, dashManeuver("end of road", "left"))
        assertEquals(9, dashManeuver("new name", "straight"))
    }

    // comportamento atual; não mudar sem testar na moto (não validado na moto)
    @Test
    fun `acesso, mantenha e rotatória`() {
        assertEquals(43, dashManeuver("on ramp", "left"))
        assertEquals(44, dashManeuver("on ramp", "right"))
        assertEquals(9, dashManeuver("on ramp", ""))
        assertEquals(43, dashManeuver("continue", "slight left"))
        assertEquals(44, dashManeuver("continue", "slight right"))
        val rotatorias = listOf("roundabout", "rotary", "roundabout turn", "exit roundabout", "exit rotary")
        for (t in rotatorias) {
            assertEquals(49, dashManeuver(t, "right"), t)
        }
    }

    // comportamento atual; não mudar sem testar na moto
    @Test
    fun `todo tipo e modificador conhecido devolve um código de seta`() {
        val tipos =
            listOf(
                "arrive",
                "depart",
                "turn",
                "new name",
                "continue",
                "merge",
                "on ramp",
                "off ramp",
                "fork",
                "end of road",
                "roundabout",
                "rotary",
                "roundabout turn",
                "exit roundabout",
                "exit rotary",
                "notification",
                "",
            )
        val modificadores =
            listOf(
                "",
                "uturn",
                "sharp right",
                "right",
                "slight right",
                "straight",
                "slight left",
                "left",
                "sharp left",
            )
        for (tipo in tipos) {
            for (mod in modificadores) {
                val code = dashManeuver(tipo, mod)
                assertEquals(true, code in 0..62, "$tipo/$mod -> $code")
            }
        }
    }
}
