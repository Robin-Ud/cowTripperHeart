package br.com.cowdash.heart.nav

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Posição e rumo (0–360) para desenhar o mapa. */
internal class Pose(
    val lat: Double,
    val lon: Double,
    val bearing: Double,
)

/**
 * Movimento suave entre leituras do GPS (que chegam 1 vez por segundo).
 * 1. Filtra cada leitura pela precisão informada: leitura ruim puxa pouco, leitura boa puxa muito.
 * 2. Parado, segura a posição (GPS "passeando" não move a vaca).
 * 3. Entre leituras, projeta pela velocidade e rumo; em túnel continua projetando por alguns segundos.
 * 4. O ponto mostrado = projeção + um "desvio" que some aos poucos (andando reto não sobra atraso).
 * 5. Em curva (rumo mudou muito) confia na leitura nova inteira, para não continuar na rua anterior.
 *
 * Porte do app Java sem a chave global `enabled` (sem teste A/B) e sem `synchronized` (o núcleo roda numa fila
 * só). Rumo desconhecido (negativo ou não finito) mantém o último em vez de projetar errado.
 */
internal class MotionSmoother {
    private var fixLat = Double.NaN
    private var fixLon = 0.0
    private var fixSpeedMs = 0.0
    private var fixBearing = 0.0
    private var fixAt = 0L
    private var showLat = Double.NaN
    private var showLon = 0.0
    private var showBearing = 0.0
    private var shownAt = 0L

    /** Desvio do ponto mostrado em relação à projeção (graus de lat/lon). */
    private var offLat = 0.0
    private var offLon = 0.0

    /** Já houve alguma leitura? */
    val hasFix: Boolean get() = !fixLat.isNaN()

    /**
     * Leitura nova do GPS. [accuracyM] é o raio de erro informado; [bearing] < 0 (ou não finito) = rumo
     * desconhecido (mantém o último).
     */
    fun onFix(
        lat: Double,
        lon: Double,
        speedMs: Double,
        bearing: Double,
        accuracyM: Double,
        nowMs: Long,
    ) {
        val speed = max(0.0, speedMs)
        val brg = if (bearing.isFinite() && bearing >= 0) normalizeAngle(bearing) else fixBearing
        if (!hasFix) {
            set(lat, lon, speed, brg, nowMs)
            if (showLat.isNaN()) snapShown(nowMs)
            return
        }
        val (predLat, predLon) = project(nowMs)
        val gap = distanceMeters(predLat, predLon, lat, lon)
        if (gap > SNAP_M && accuracyM < SNAP_MAX_ACCURACY_M) {
            set(lat, lon, speed, brg, nowMs)
            snapShown(nowMs)
            return
        }
        var g = gain(accuracyM, speed)
        val turning = speed >= 2 && abs(shortestAngle(fixBearing, brg)) > TURN_DEG
        if (turning && accuracyM <= SNAP_MAX_ACCURACY_M) g = 1.0
        if (speed < 1.0 && gap < max(15.0, accuracyM)) g = 0.05 // parado: segura
        // o mostrado não pula: o salto vira desvio que some aos poucos
        val hadShown = !showLat.isNaN()
        val beforeLat = showLat
        val beforeLon = showLon
        set(predLat + (lat - predLat) * g, predLon + (lon - predLon) * g, speed, brg, nowMs)
        if (hadShown) {
            val (nowLat, nowLon) = project(shownAt)
            offLat = beforeLat - nowLat
            offLon = beforeLon - nowLon
        }
    }

    /** Esquece tudo: a próxima leitura volta a ser a primeira. */
    fun reset() {
        fixLat = Double.NaN
        showLat = Double.NaN
    }

    /** Posição e rumo para desenhar agora, ou `null` se ainda não houve leitura. */
    fun sample(nowMs: Long): Pose? {
        if (!hasFix) return null
        val (targetLat, targetLon) = project(nowMs)
        val dt = max(0L, nowMs - shownAt)
        shownAt = nowMs
        val offM = hypot(offLat * METERS_PER_DEG_LAT, offLon * METERS_PER_DEG_LON * cos(radians(fixLat)))
        val keep = exp(-dt / (if (offM > CATCHUP_DIST_M) CATCHUP_TAU_MS else OFFSET_TAU_MS))
        offLat *= keep
        offLon *= keep
        showLat = targetLat + offLat
        showLon = targetLon + offLon
        val kb = 1 - exp(-dt / BRG_TAU_MS)
        showBearing = normalizeAngle(showBearing + shortestAngle(showBearing, fixBearing) * kb)
        return Pose(showLat, showLon, showBearing)
    }

    private fun set(
        lat: Double,
        lon: Double,
        speedMs: Double,
        bearing: Double,
        nowMs: Long,
    ) {
        fixLat = lat
        fixLon = lon
        fixSpeedMs = speedMs
        fixBearing = bearing
        fixAt = nowMs
    }

    private fun snapShown(nowMs: Long) {
        offLat = 0.0
        offLon = 0.0
        showLat = fixLat
        showLon = fixLon
        showBearing = fixBearing
        shownAt = nowMs
    }

    /** Onde a moto deve estar em [nowMs], pela última leitura filtrada. */
    private fun project(nowMs: Long): Pair<Double, Double> {
        val cap = if (fixSpeedMs >= MOVING_MS) MAX_PREDICT_MOVING_MS else MAX_PREDICT_SLOW_MS
        val ahead = min(cap, max(0L, nowMs - fixAt))
        val meters = fixSpeedMs * ahead / 1000.0
        val rad = radians(fixBearing)
        return Pair(
            fixLat + meters * cos(rad) / METERS_PER_DEG_LAT,
            fixLon + meters * sin(rad) / (METERS_PER_DEG_LON * cos(radians(fixLat))),
        )
    }

    internal companion object {
        /** Projeção para a frente: parado/devagar vale pouco; andando, aguenta um túnel curto. */
        const val MAX_PREDICT_SLOW_MS = 1500L
        const val MAX_PREDICT_MOVING_MS = 8000L
        const val MOVING_MS = 5.5 // 20 km/h

        /** Salto maior que isso (GPS voltando de túnel longo) vai direto, sem animação. */
        const val SNAP_M = 80.0

        /** Rumo mudou mais que isso entre leituras: é curva, vale a leitura nova inteira. */
        const val TURN_DEG = 20.0
        private const val SNAP_MAX_ACCURACY_M = 30.0

        /** Tempo para o desvio entre o mostrado e o calculado sumir (o "deslizar" quando chega leitura nova). */
        private const val OFFSET_TAU_MS = 600.0

        /** Desvio grande (volta de túnel): some em ~1 s em vez de pular. */
        private const val CATCHUP_TAU_MS = 400.0
        private const val CATCHUP_DIST_M = 12.0
        private const val BRG_TAU_MS = 200.0
        private const val METERS_PER_DEG_LON = 111_320.0
        private const val METERS_PER_DEG_LAT = 110_540.0

        private fun radians(deg: Double) = deg * 0.017453292519943295

        /** Andando o GPS do celular é bem melhor do que parado: confia mais para não ficar para trás. */
        fun gain(
            accuracyM: Double,
            speedMs: Double,
        ): Double {
            if (speedMs >= 3) {
                if (accuracyM <= 20) return 0.5
                if (accuracyM <= 40) return 0.6
                return 0.3
            }
            return gain(accuracyM)
        }

        fun gain(accuracyM: Double): Double {
            if (accuracyM <= 8) return 0.8
            if (accuracyM <= 15) return 0.5
            if (accuracyM <= 30) return 0.3
            return 0.15
        }

        private fun distanceMeters(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double,
        ): Double = distance(lat1, lon1, lat2, lon2)
    }
}
