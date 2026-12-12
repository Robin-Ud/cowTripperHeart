package br.com.cowdash.heart.poi

import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

class PoiListsTest {
    private val a = PoiPlaceData(1.0, 2.0, "A 10m")
    private val b = PoiPlaceData(3.0, 4.0, "B 20m")

    @Test
    fun `escolhe o item pelo indice`() {
        val l = PoiLists()
        l.put(10, listOf(a, b))
        assertSame(a, l.choose(10, 0))
        assertSame(b, l.choose(10, 1))
    }

    @Test
    fun `indice fora da lista devolve nulo`() {
        val l = PoiLists()
        l.put(10, listOf(a))
        assertNull(l.choose(10, 1))
        assertNull(l.choose(10, -1))
    }

    @Test
    fun `tipo sem lista devolve nulo`() {
        assertNull(PoiLists().choose(11, 0))
    }

    @Test
    fun `cada tipo guarda a sua e a nova troca a antiga`() {
        val l = PoiLists()
        l.put(10, listOf(a))
        l.put(11, listOf(b))
        assertSame(a, l.choose(10, 0))
        l.put(10, listOf(b))
        assertSame(b, l.choose(10, 0))
        assertNull(l.choose(10, 1))
    }
}
