package br.com.cowdash.heart.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteFollowerTest {
    private val route = syntheticRoute()
    private val f = RouteFollower()

    @Test
    fun `anda pela linha entre leituras`() {
        f.onFix(route, true, latOf(500.0), lonOf(0.0), 10.0, 5.0, 0)
        val p = assertNotNull(f.sample(route, 2000))
        assertEquals(latOf(520.0), p.lat, 1e-5)
        assertEquals(0.0, p.bearing, 1.0)
    }

    @Test
    fun `acompanha a curva`() {
        // 5 m antes da curva a leste; em 2 s a 10 m/s passa dos 1000 m e vira
        f.onFix(route, true, latOf(995.0), lonOf(0.0), 10.0, 5.0, 0)
        f.sample(route, 0)
        val p = assertNotNull(f.sample(route, 2000))
        assertEquals(latOf(1000.0), p.lat, 1e-4)
        assertEquals(lonOf(15.0), p.lon, 1e-5)
        // o rumo virou na direção do leste
        assertTrue(p.bearing in 0.0..90.0)
        val depois = assertNotNull(f.sample(route, 3000))
        assertEquals(90.0, depois.bearing, 10.0)
    }

    @Test
    fun `a mais de 25 m da linha devolve null`() {
        f.onFix(route, true, latOf(500.0), lonOf(40.0), 10.0, 5.0, 0)
        assertNull(f.sample(route, 100))
    }

    @Test
    fun `precisão pior que 40 m devolve null`() {
        f.onFix(route, true, latOf(500.0), lonOf(0.0), 10.0, 45.0, 0)
        assertNull(f.sample(route, 100))
    }

    @Test
    fun `passados 4 s sem leitura devolve null`() {
        f.onFix(route, true, latOf(500.0), lonOf(0.0), 10.0, 5.0, 0)
        assertNotNull(f.sample(route, 3900))
        assertNull(f.sample(route, 4100))
    }

    @Test
    fun `sem rota ou sem destino devolve null`() {
        f.onFix(null, true, latOf(500.0), lonOf(0.0), 10.0, 5.0, 0)
        assertNull(f.sample(route, 100))
        f.onFix(route, false, latOf(500.0), lonOf(0.0), 10.0, 5.0, 0)
        assertNull(f.sample(route, 100))
    }

    @Test
    fun `rota nova com outro objeto recomeça`() {
        f.onFix(route, true, latOf(500.0), lonOf(0.0), 10.0, 5.0, 0)
        f.sample(route, 0)
        assertNull(f.sample(syntheticRoute(), 100))
    }

    @Test
    fun `leitura nova discordando da previsão desliza sem pular`() {
        f.onFix(route, true, latOf(500.0), lonOf(0.0), 10.0, 5.0, 0)
        val a = assertNotNull(f.sample(route, 1000))
        f.onFix(route, true, latOf(530.0), lonOf(0.0), 10.0, 5.0, 1000)
        val b = assertNotNull(f.sample(route, 1000))
        assertEquals(a.lat, b.lat, 1e-6)
        val c = assertNotNull(f.sample(route, 4000))
        assertEquals(latOf(530.0 + 30.0), c.lat, 2e-4)
    }
}
