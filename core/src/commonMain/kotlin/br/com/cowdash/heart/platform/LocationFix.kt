package br.com.cowdash.heart.platform

/**
 * Uma leitura do GPS. [bearingDeg] é o rumo em graus (0–360) ou -1 quando o aparelho não sabe;
 * [altitudeM] é a altitude em metros ou NaN quando o aparelho não sabe;
 * [measuredAtMs] é a hora da medição na escala de [HeartClock.nowMs] (não a hora em que chegou).
 */
public data class LocationFix(
    val lat: Double,
    val lon: Double,
    val bearingDeg: Double,
    val speedMs: Double,
    val accuracyM: Double,
    val altitudeM: Double,
    val measuredAtMs: Long,
) {
    init {
        require(lat in -90.0..90.0) { "latitude fora de -90..90: $lat" }
        require(lon in -180.0..180.0) { "longitude fora de -180..180: $lon" }
    }
}
