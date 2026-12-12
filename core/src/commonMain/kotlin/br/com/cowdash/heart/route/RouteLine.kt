package br.com.cowdash.heart.route

import br.com.cowdash.heart.nav.distance
import br.com.cowdash.heart.nav.normalizeAngle
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Onde um ponto cai na linha: [alongM] metros desde o início e [distM] metros até a linha. */
internal class LineHit(
    val alongM: Double,
    val distM: Double,
)

/** Ponto da linha: posição e [bearing] (rumo do trecho, 0–360). */
internal class LinePoint(
    val lat: Double,
    val lon: Double,
    val bearing: Double,
)

/**
 * A linha de uma [Route] com a distância acumulada de cada ponto ([cum], em metros desde o início).
 * Sem estado de progresso: quem chama diz de onde procurar.
 */
internal class RouteLine(
    private val route: Route,
) {
    /** Metros acumulados até cada ponto da linha (o primeiro é 0). */
    val cum: DoubleArray =
        DoubleArray(route.lats.size).also { cu ->
            for (i in 1 until cu.size) {
                cu[i] = cu[i - 1] + distance(route.lats[i - 1], route.lons[i - 1], route.lats[i], route.lons[i])
            }
        }

    /** Comprimento total da linha, em metros. */
    val totalM: Double get() = cum[cum.size - 1]

    /**
     * Ponto da linha mais perto de ([lat], [lon]). A busca vai de 30 segmentos antes de [fromIndex] até 600 à frente
     * (como no app Java, onde `fromIndex` era o último segmento conhecido).
     */
    fun locate(
        lat: Double,
        lon: Double,
        fromIndex: Int = 0,
    ): LineHit {
        val la = route.lats
        val lo = route.lons
        val k = cos(lat * PI_OVER_180) * METERS_PER_DEG_LON
        val from = max(0, min(fromIndex, la.size - 2) - BACK_SEGMENTS)
        val to = min(la.size - 1, from + WINDOW_SEGMENTS)
        var bestD = Double.MAX_VALUE
        var bestS = 0.0
        for (i in from until to) {
            val ax = (lo[i] - lon) * k
            val ay = (la[i] - lat) * METERS_PER_DEG_LAT
            val dx = (lo[i + 1] - lon) * k - ax
            val dy = (la[i + 1] - lat) * METERS_PER_DEG_LAT - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else max(0.0, min(1.0, -(ax * dx + ay * dy) / len2))
            val d = hypot(ax + t * dx, ay + t * dy)
            if (d < bestD) {
                bestD = d
                bestS = cum[i] + (cum[i + 1] - cum[i]) * t
            }
        }
        return LineHit(bestS, bestD)
    }

    /** Índice do segmento (ponto `i` a `i+1`) onde cai a distância [s]; serve de `fromIndex` da próxima busca. */
    fun segmentAt(s: Double): Int {
        var lo = 0
        var hi = cum.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (cum[mid] <= s) lo = mid else hi = mid
        }
        return lo
    }

    /** Ponto a [s] metros do início (preso entre 0 e o comprimento), com o rumo do trecho; pula pontos repetidos. */
    fun pointAt(s: Double): LinePoint {
        val la = route.lats
        val lo = route.lons
        val n = la.size
        val at = max(0.0, min(cum[n - 1], s))
        var lo0 = 0
        var hi = n - 1
        while (hi - lo0 > 1) {
            val mid = (lo0 + hi) ushr 1
            if (cum[mid] <= at) lo0 = mid else hi = mid
        }
        var i = lo0
        while (i + 2 < n && cum[i + 1] - cum[i] < REPEATED_M) i++
        val len = cum[i + 1] - cum[i]
        val t = if (len <= 0) 0.0 else (at - cum[i]) / len
        val lat = la[i] + (la[i + 1] - la[i]) * t
        val lon = lo[i] + (lo[i + 1] - lo[i]) * t
        val brg = atan2((lo[i + 1] - lo[i]) * cos(lat * PI_OVER_180), la[i + 1] - la[i]) / PI_OVER_180
        return LinePoint(lat, lon, normalizeAngle(brg))
    }

    private companion object {
        const val PI_OVER_180 = 0.017453292519943295
        const val METERS_PER_DEG_LON = 111_320.0
        const val METERS_PER_DEG_LAT = 110_540.0
        const val BACK_SEGMENTS = 30
        const val WINDOW_SEGMENTS = 600
        const val REPEATED_M = 0.01
    }
}
