package br.com.cowdash.heart.nav

/** Menor giro, em graus (−180 a 180), para ir do rumo [from] ao rumo [to]. */
internal fun shortestAngle(
    from: Double,
    to: Double,
): Double = ((to - from) % 360 + 540) % 360 - 180

/** Rumo qualquer levado para 0 a 360. */
internal fun normalizeAngle(a: Double): Double = (a % 360 + 360) % 360
