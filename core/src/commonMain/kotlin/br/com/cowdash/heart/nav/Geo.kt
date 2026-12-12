package br.com.cowdash.heart.nav

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Metros por grau de longitude no equador e por grau de latitude (constantes do app Java, mantidas). */
private const val METERS_PER_DEG_LON = 111_320.0
private const val METERS_PER_DEG_LAT = 110_540.0

private fun toRadians(deg: Double): Double = deg * PI / 180.0

/** Distância aproximada, em metros, entre dois pontos (plano local; serve para trechos curtos). Nunca negativa. */
internal fun distance(
    lat1: Double,
    lon1: Double,
    lat2: Double,
    lon2: Double,
): Double {
    val k = cos(toRadians((lat1 + lat2) / 2)) * METERS_PER_DEG_LON
    return hypot((lon2 - lon1) * k, (lat2 - lat1) * METERS_PER_DEG_LAT)
}

/** Resultado do ponto mais próximo de um segmento: [dist] em metros e [t] (0–1) a fração percorrida no segmento. */
internal class SegmentHit(
    val dist: Double,
    val t: Double,
)

/** Distância do ponto ([lat], [lon]) ao segmento `i`→`i+1` da linha. */
internal fun distanceToSegment(
    lat: Double,
    lon: Double,
    lats: DoubleArray,
    lons: DoubleArray,
    i: Int,
): SegmentHit {
    val k = cos(toRadians(lat)) * METERS_PER_DEG_LON
    val ax = (lons[i] - lon) * k
    val ay = (lats[i] - lat) * METERS_PER_DEG_LAT
    val bx = (lons[i + 1] - lon) * k
    val by = (lats[i + 1] - lat) * METERS_PER_DEG_LAT
    val dx = bx - ax
    val dy = by - ay
    val len2 = dx * dx + dy * dy
    val t = if (len2 == 0.0) 0.0 else max(0.0, min(1.0, -(ax * dx + ay * dy) / len2))
    return SegmentHit(hypot(ax + t * dx, ay + t * dy), t)
}

/** Menor distância, em metros, do ponto à linha. [Double.MAX_VALUE] se a linha tem menos de 2 pontos. */
internal fun distanceToLine(
    lat: Double,
    lon: Double,
    lats: DoubleArray,
    lons: DoubleArray,
): Double {
    var best = Double.MAX_VALUE
    val n = min(lats.size, lons.size)
    for (i in 0 until n - 1) {
        best = min(best, distanceToSegment(lat, lon, lats, lons, i).dist)
    }
    return best
}
