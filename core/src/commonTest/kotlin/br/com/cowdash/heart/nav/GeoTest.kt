package br.com.cowdash.heart.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeoTest {
    // comportamento atual (constantes 111320/110540 do RouteManager.distance)
    @Test
    fun `distância de um grau`() {
        assertEquals(111320.0, distance(0.0, 0.0, 0.0, 1.0), 1.0)
        assertEquals(110540.0, distance(0.0, 0.0, 1.0, 0.0), 1.0)
    }

    @Test
    fun `distância nunca é negativa e é simétrica`() {
        val a = distance(-23.0, -46.0, -23.01, -46.02)
        val b = distance(-23.01, -46.02, -23.0, -46.0)
        assertTrue(a > 0)
        assertEquals(a, b, 1e-6)
        assertEquals(0.0, distance(-23.0, -46.0, -23.0, -46.0), 0.0)
    }

    @Test
    fun `distância à linha usa o ponto mais próximo do segmento`() {
        val lats = doubleArrayOf(0.0, 0.0)
        val lons = doubleArrayOf(0.0, 0.01)
        // 0,001° de latitude ao lado do meio do segmento ≈ 110,54 m
        assertEquals(110.54, distanceToLine(0.001, 0.005, lats, lons), 0.5)
        // antes do começo: distância ao primeiro ponto, não à reta infinita
        assertEquals(111.32, distanceToLine(0.0, -0.001, lats, lons), 0.5)
    }

    @Test
    fun `linha sem segmentos não lança`() {
        assertEquals(Double.MAX_VALUE, distanceToLine(0.0, 0.0, doubleArrayOf(), doubleArrayOf()))
        assertEquals(Double.MAX_VALUE, distanceToLine(0.0, 0.0, doubleArrayOf(1.0), doubleArrayOf(1.0)))
    }
}
