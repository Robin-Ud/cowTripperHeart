package br.com.cowdash.heart.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MotionSmootherTest {
    private val s = MotionSmoother()

    @Test
    fun `sem leitura não há posição`() {
        assertFalse(s.hasFix)
        assertNull(s.sample(0))
    }

    @Test
    fun `primeira leitura vai direto`() {
        s.onFix(latOf(0.0), lonOf(0.0), 0.0, 90.0, 5.0, 0)
        val p = assertNotNull(s.sample(0))
        assertEquals(latOf(0.0), p.lat, 1e-9)
        assertEquals(90.0, p.bearing, 1e-6)
        assertTrue(s.hasFix)
    }

    @Test
    fun `parado segura a posição`() {
        s.onFix(latOf(0.0), lonOf(0.0), 0.0, 0.0, 5.0, 0)
        s.sample(0)
        // GPS passeando 6 m com o veículo parado
        s.onFix(latOf(6.0), lonOf(0.0), 0.0, 0.0, 5.0, 1000)
        val p = assertNotNull(s.sample(1000))
        assertTrue(distance(p.lat, p.lon, latOf(0.0), lonOf(0.0)) < 1.0)
        val depois = assertNotNull(s.sample(5000))
        assertTrue(distance(depois.lat, depois.lon, latOf(0.0), lonOf(0.0)) < 1.0)
    }

    @Test
    fun `andando devagar projeta até 1 segundo e meio`() {
        s.onFix(latOf(0.0), lonOf(0.0), 4.0, 0.0, 5.0, 0)
        val aos1 = assertNotNull(s.sample(1000))
        assertEquals(4.0, distance(latOf(0.0), lonOf(0.0), aos1.lat, aos1.lon), 0.2)
        val aos5 = assertNotNull(s.sample(5000))
        assertEquals(6.0, distance(latOf(0.0), lonOf(0.0), aos5.lat, aos5.lon), 0.2)
    }

    @Test
    fun `acima de 20 km por hora projeta até 8 segundos`() {
        s.onFix(latOf(0.0), lonOf(0.0), 10.0, 0.0, 5.0, 0)
        val aos5 = assertNotNull(s.sample(5000))
        assertEquals(50.0, distance(latOf(0.0), lonOf(0.0), aos5.lat, aos5.lon), 0.5)
        val aos20 = assertNotNull(s.sample(20_000))
        assertEquals(80.0, distance(latOf(0.0), lonOf(0.0), aos20.lat, aos20.lon), 0.5)
    }

    @Test
    fun `salto acima de 80 m com precisão boa vai direto`() {
        s.onFix(latOf(0.0), lonOf(0.0), 0.0, 0.0, 5.0, 0)
        s.sample(0)
        s.onFix(latOf(500.0), lonOf(0.0), 0.0, 0.0, 5.0, 1000)
        val p = assertNotNull(s.sample(1000))
        assertEquals(latOf(500.0), p.lat, 1e-9)
    }

    @Test
    fun `salto com precisão ruim é filtrado`() {
        s.onFix(latOf(0.0), lonOf(0.0), 0.0, 0.0, 5.0, 0)
        s.sample(0)
        s.onFix(latOf(500.0), lonOf(0.0), 0.0, 0.0, 60.0, 1000)
        val p = assertNotNull(s.sample(1000))
        assertTrue(distance(p.lat, p.lon, latOf(0.0), lonOf(0.0)) < 400.0)
    }

    @Test
    fun `curva confia na leitura nova`() {
        s.onFix(latOf(0.0), lonOf(0.0), 8.0, 0.0, 10.0, 0)
        s.sample(0)
        // em 1 s projetaria 8 m ao norte; a leitura diz 8 m ao leste, rumo 90
        s.onFix(latOf(0.0), lonOf(8.0), 8.0, 90.0, 10.0, 1000)
        val fim = assertNotNull(s.sample(6000))
        // depois do desvio sumir a posição é a da leitura projetada ao leste (rumo novo), não ao norte
        assertTrue(fim.lon > lonOf(30.0))
        assertEquals(90.0, fim.bearing, 5.0)
    }

    @Test
    fun `rumo desconhecido mantém o último`() {
        s.onFix(latOf(0.0), lonOf(0.0), 8.0, 90.0, 5.0, 0)
        s.onFix(latOf(0.0), lonOf(8.0), 8.0, -1.0, 5.0, 1000)
        val p = assertNotNull(s.sample(2000))
        assertEquals(90.0, p.bearing, 1.0)
        assertTrue(p.lon > lonOf(8.0))
    }

    @Test
    fun `reset esquece a leitura`() {
        s.onFix(latOf(0.0), lonOf(0.0), 0.0, 0.0, 5.0, 0)
        s.reset()
        assertFalse(s.hasFix)
        assertNull(s.sample(10))
    }
}
