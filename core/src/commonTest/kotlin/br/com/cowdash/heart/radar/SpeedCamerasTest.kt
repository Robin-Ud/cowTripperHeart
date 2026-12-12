package br.com.cowdash.heart.radar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Aviso de radar à frente, com posições sintéticas (1 grau de latitude = 110 540 m, então 0,0036 grau = ~400 m). */
class SpeedCamerasTest {
    private val lat0 = -20.0
    private val lon0 = -45.0
    private val metersPerDegLat = 110_540.0

    private fun north(meters: Double) = lat0 + meters / metersPerDegLat

    private fun base(vararg rows: String) = """{"r":[${rows.joinToString(",")}]}"""

    private fun row(
        lat: Double,
        lon: Double = lon0,
        limit: Int = 60,
        dir: Int = -1,
        axis: Int? = null,
    ) = "[$lat,$lon,$limit,$dir" + (axis?.let { ",$it" } ?: "") + "]"

    private fun cameras(vararg rows: String) = SpeedCameras().also { assertEquals(rows.size, it.load(base(*rows))) }

    @Test
    fun `radar a frente avisa`() {
        val c = cameras(row(north(200.0), dir = 0))
        c.update(lat0, lon0, 0.0, 20.0, 1000)
        assertEquals(60, c.aheadLimit())
        assertEquals(200, c.aheadDistance())
    }

    @Test
    fun `radar atras nao avisa`() {
        val c = cameras(row(north(-200.0), dir = 0))
        c.update(lat0, lon0, 0.0, 20.0, 1000)
        assertEquals(-1, c.aheadLimit())
    }

    @Test
    fun `rua perpendicular sem sentido nao avisa`() {
        // radar a frente, mas a rua dele corre leste-oeste (eixo 90) e a moto vai para o norte
        val c = cameras(row(north(200.0), axis = 90))
        c.update(lat0, lon0, 0.0, 20.0, 1000)
        assertEquals(-1, c.aheadLimit())
    }

    @Test
    fun `ao longo da rua sem sentido avisa nos dois lados do eixo`() {
        val c = cameras(row(north(200.0), axis = 0))
        c.update(lat0, lon0, 20.0, 20.0, 1000)
        assertEquals(60, c.aheadLimit())
        c.update(lat0, lon0, 0.0, 20.0, 2000)
        assertEquals(60, c.aheadLimit())
    }

    @Test
    fun `sentido contrario nao avisa`() {
        val c = cameras(row(north(200.0), dir = 180))
        c.update(lat0, lon0, 0.0, 20.0, 1000)
        assertEquals(-1, c.aheadLimit())
    }

    @Test
    fun `radar ignorado nao avisa`() {
        val c = cameras(row(north(200.0), dir = 0))
        c.setIgnored(listOf("${fx(north(200.0))},${fx(lon0)}"))
        c.update(lat0, lon0, 0.0, 20.0, 1000)
        assertEquals(-1, c.aheadLimit())
    }

    private fun fx(v: Double) =
        br.com.cowdash.heart.search
            .fixedDecimal(v, 5)

    @Test
    fun `rumo desconhecido nao avisa`() {
        val c = cameras(row(north(200.0), dir = 0))
        c.update(lat0, lon0, -1.0, 20.0, 1000)
        assertEquals(-1, c.aheadLimit())
    }

    @Test
    fun `muito perto vale em qualquer rumo`() {
        val c = cameras(row(north(20.0)))
        c.update(lat0, lon0, 180.0, 20.0, 1000)
        assertEquals(60, c.aheadLimit())
    }

    @Test
    fun `ignoreRecent dentro dos 120 segundos marca e zera o aviso`() {
        val c = cameras(row(north(200.0), dir = 0))
        c.update(lat0, lon0, 0.0, 20.0, 1000)
        val out = c.ignoreRecent(1000 + 120_000)
        assertEquals("${fx(north(200.0))},${fx(lon0)}", out.key)
        assertEquals("Radar removido. Não vai mais avisar nesse ponto.", out.message)
        assertEquals(-1, c.aheadLimit())
        c.update(lat0, lon0, 0.0, 20.0, 2000)
        assertEquals(-1, c.aheadLimit())
    }

    @Test
    fun `ignoreRecent fora dos 120 segundos nao marca`() {
        val c = cameras(row(north(200.0), dir = 0))
        c.update(lat0, lon0, 0.0, 20.0, 1000)
        val out = c.ignoreRecent(1000 + 120_001)
        assertNull(out.key)
        assertEquals("Nenhum aviso de radar nos últimos 2 minutos.", out.message)
        assertEquals(60, c.aheadLimit())
    }

    @Test
    fun `ignoreRecent sem nenhum aviso nao marca`() {
        assertNull(SpeedCameras().ignoreRecent(5).key)
    }

    @Test
    fun `json invalido devolve menos um e mantem a base antiga`() {
        val c = cameras(row(north(200.0), dir = 0))
        assertEquals(-1, c.load("isso nao e json"))
        assertEquals(-1, c.load("""{"x":[]}"""))
        assertEquals(-1, c.load("""{"r":[[1,2]]}"""))
        c.update(lat0, lon0, 0.0, 20.0, 1000)
        assertEquals(60, c.aheadLimit())
    }

    @Test
    fun `aviso por tempo a 30 metros por segundo alcanca 360 metros`() {
        val dentro = cameras(row(north(350.0), dir = 0))
        dentro.update(lat0, lon0, 0.0, 30.0, 1000)
        assertEquals(60, dentro.aheadLimit())
        val fora = cameras(row(north(370.0), dir = 0))
        fora.update(lat0, lon0, 0.0, 30.0, 1000)
        assertEquals(-1, fora.aheadLimit())
        val lento = cameras(row(north(350.0), dir = 0))
        lento.update(lat0, lon0, 0.0, 20.0, 1000)
        assertEquals(-1, lento.aheadLimit())
    }

    @Test
    fun `parado avisa a 150 metros e nao a 200`() {
        val perto = cameras(row(north(140.0), dir = 0))
        perto.update(lat0, lon0, 0.0, 0.0, 1000)
        assertEquals(60, perto.aheadLimit())
        val longe = cameras(row(north(200.0), dir = 0))
        longe.update(lat0, lon0, 0.0, 0.0, 1000)
        assertEquals(-1, longe.aheadLimit())
    }

    @Test
    fun `ja avisando mantem o alcance de 400 metros ao frear`() {
        val c = cameras(row(north(380.0), dir = 0))
        c.update(lat0, lon0, 0.0, 40.0, 1000)
        assertEquals(60, c.aheadLimit())
        c.update(lat0, lon0, 0.0, 2.0, 2000)
        assertEquals(60, c.aheadLimit())
    }

    @Test
    fun `acima do limite so passa da tolerancia de 3`() {
        assertFalse(SpeedCameras.over(60, 63.0))
        assertTrue(SpeedCameras.over(60, 63.1))
        assertFalse(SpeedCameras.over(0, 200.0))
    }
}
