package br.com.cowdash.heart.nav

import br.com.cowdash.heart.route.LineHit
import br.com.cowdash.heart.route.Route
import br.com.cowdash.heart.route.RouteLine
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * Com rota ativa e a moto em cima dela, a vaca anda PELA LINHA DA ROTA: entre uma leitura do GPS e outra, a previsão
 * segue as curvas da rua em vez de seguir reto, e ao virar uma esquina o mapa vira junto. Longe da rota (saiu dela,
 * sem rota, GPS ruim) devolve `null` e o [MotionSmoother] assume.
 *
 * A identidade da rota é a referência do objeto [Route] (`===`): rota nova = recomeça. Sem `synchronized`: o núcleo
 * roda numa fila só.
 */
internal class RouteFollower {
    private var routeRef: Route? = null
    private var line: RouteLine? = null
    private var onRoute = false
    private var sFix = 0.0
    private var speedMs = 0.0
    private var fixAt = 0L
    private var sShown = Double.NaN
    private var offS = 0.0
    private var shownBearing = Double.NaN
    private var shownAt = 0L
    private var segment = 0

    /** Leitura nova (posição já medida em [measuredAt]). Sem [route], sem destino ou com precisão pior que 40 m: sai da rota. */
    fun onFix(
        route: Route?,
        hasDestination: Boolean,
        lat: Double,
        lon: Double,
        speed: Double,
        accuracyM: Double,
        measuredAt: Long,
    ) {
        if (route == null || !hasDestination || accuracyM > MAX_ACCURACY_M) {
            onRoute = false
            return
        }
        val same = route === routeRef
        if (!same) {
            routeRef = route
            line = RouteLine(route)
            segment = 0
        }
        val l = line ?: return
        val hit: LineHit = l.locate(lat, lon, segment)
        if (hit.distM > MAX_DIST_M) {
            onRoute = false
            return
        }
        segment = l.segmentAt(hit.alongM)
        val continuing = onRoute && same && !sShown.isNaN()
        val before = sShown
        onRoute = true
        sFix = hit.alongM
        speedMs = max(0.0, speed)
        fixAt = measuredAt
        if (continuing) {
            offS = before - target(shownAt)
            if (abs(offS) > SNAP_M) offS = 0.0
        } else {
            offS = 0.0
            sShown = Double.NaN
        }
    }

    private fun target(now: Long): Double = sFix + speedMs * min(MAX_PREDICT_MS, max(0L, now - fixAt)) / 1000.0

    /** Posição e rumo na linha da rota, ou `null` quando não está seguindo a rota. */
    fun sample(
        route: Route?,
        now: Long,
    ): Pose? {
        val l = line
        if (!onRoute || route == null || route !== routeRef || l == null || now - fixAt > MAX_PREDICT_MS) {
            onRoute = false
            sShown = Double.NaN
            shownBearing = Double.NaN
            return null
        }
        val dt = if (sShown.isNaN()) 0L else max(0L, now - shownAt)
        shownAt = now
        offS *= exp(-dt / OFFSET_TAU_MS)
        sShown = target(now) + offS
        val p = l.pointAt(sShown)
        if (shownBearing.isNaN()) shownBearing = p.bearing
        val kb = 1 - exp(-dt / BRG_TAU_MS)
        shownBearing = normalizeAngle(shownBearing + shortestAngle(shownBearing, p.bearing) * kb)
        return Pose(p.lat, p.lon, shownBearing)
    }

    internal companion object {
        /** A leitura precisa estar a até isso da linha para "grudar". */
        const val MAX_DIST_M = 25.0

        /** Precisão pior que isso: não confia na leitura para grudar. */
        private const val MAX_ACCURACY_M = 40.0

        /** Sem leitura nova por mais que isso, para de prever pela rota. */
        private const val MAX_PREDICT_MS = 4000L

        /** Desvio ao longo da linha (leitura nova discordando da previsão) some nesse tempo. */
        private const val OFFSET_TAU_MS = 500.0
        private const val BRG_TAU_MS = 250.0

        /** Diferença maior que isso ao longo da linha: vai direto. */
        private const val SNAP_M = 60.0
    }
}
