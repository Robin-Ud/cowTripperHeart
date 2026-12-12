package br.com.cowdash.heart.log

import kotlin.test.Test
import kotlin.test.assertEquals

class LogRingTest {
    private fun linha(i: Int) = "linha " + i.toString().padStart(3, '0')

    @Test
    fun `anel vazio devolve vazio`() {
        val r = LogRing(capacity = 4)
        assertEquals("", r.history())
        assertEquals(emptyList(), r.lines())
        assertEquals(0, r.size)
    }

    @Test
    fun `historico vem em ordem cronologica`() {
        val r = LogRing(capacity = 10)
        val esperado = StringBuilder()
        for (i in 0 until 10) {
            r.append(linha(i))
            esperado.append(linha(i)).append('\n')
        }
        assertEquals(esperado.toString(), r.history())
    }

    @Test
    fun `anel cheio descarta o mais velho`() {
        val r = LogRing(capacity = 3)
        for (i in 0 until 5) r.append(linha(i))
        assertEquals(listOf(linha(2), linha(3), linha(4)), r.lines())
        assertEquals(3, r.size)
        r.append(linha(5))
        assertEquals(listOf(linha(3), linha(4), linha(5)), r.lines())
    }

    @Test
    fun `cabecalho vem antes das linhas e some quando vazio`() {
        val r = LogRing(capacity = 2, header = "Cow Dash 1.0 · Moto G")
        r.append("a")
        r.append("b")
        r.append("c")
        assertEquals("Cow Dash 1.0 · Moto G\nb\nc\n", r.history())
        assertEquals("a\n", LogRing(capacity = 2).also { it.append("a") }.history())
    }

    @Test
    fun `capacidade invalida vira um`() {
        val r = LogRing(capacity = 0)
        r.append("a")
        r.append("b")
        assertEquals(listOf("b"), r.lines())
        val n = LogRing(capacity = -5)
        n.append("x")
        n.append("y")
        assertEquals(listOf("y"), n.lines())
    }

    @Test
    fun `capacidade padrao e 400 linhas`() {
        val r = LogRing()
        for (i in 0 until 450) r.append(linha(i))
        assertEquals(400, r.size)
        assertEquals(linha(50), r.lines().first())
        assertEquals(linha(449), r.lines().last())
    }

    @Test
    fun `lines devolve copia que nao muda depois`() {
        val r = LogRing(capacity = 3)
        r.append("a")
        val copia = r.lines()
        r.append("b")
        assertEquals(listOf("a"), copia)
    }

    @Test
    fun `aceita linha vazia emoji e muito longa`() {
        val r = LogRing(capacity = 3)
        r.append("")
        r.append("📍🏍️")
        r.append("x".repeat(100_000))
        assertEquals(3, r.size)
        assertEquals("\n📍🏍️\n" + "x".repeat(100_000) + "\n", r.history())
    }
}
