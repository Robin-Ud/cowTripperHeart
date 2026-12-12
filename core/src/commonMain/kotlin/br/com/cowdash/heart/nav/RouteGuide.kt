package br.com.cowdash.heart.nav

import br.com.cowdash.heart.platform.TimeOfDay
import br.com.cowdash.heart.route.Route

/**
 * Resultado de uma posição sobre a rota: o passo para o painel, quanto falta pelo traçado ([remainingM], metros)
 * e a distância da posição à linha ([lineDistM], metros). Nenhum é negativo.
 */
internal class GuideUpdate(
    val navState: NavState,
    val remainingM: Double,
    val lineDistM: Double,
)

/**
 * Guia sobre uma [route] pronta. Os índices dos passos, os códigos das setas, as saídas de rotatória, os nomes e as
 * distâncias acumuladas são montados uma vez, na construção. Cada instância guarda só o último trecho achado
 * (para procurar a partir dele), então não serve para duas rotas ao mesmo tempo.
 */
internal class RouteGuide(
    private val route: Route,
) {
    private val lats = route.lats
    private val lons = route.lons
    private val cum = DoubleArray(lats.size)
    private val stepIndex: IntArray
    private val stepCode: IntArray
    private val stepExit: IntArray
    private val stepName: Array<String>
    private var lastIdx = 0

    init {
        for (i in 1 until lats.size) {
            cum[i] = cum[i - 1] + distance(lats[i - 1], lons[i - 1], lats[i], lons[i])
        }
        val n = route.steps.size
        stepIndex = IntArray(n)
        stepCode = IntArray(n)
        stepExit = IntArray(n)
        stepName = Array(n) { route.steps[it].name }
        var from = 0
        for ((k, step) in route.steps.withIndex()) {
            // encaixa o passo no ponto mais próximo da linha, avançando só para frente
            var best = from
            var bestDist = Double.MAX_VALUE
            for (i in from until lats.size) {
                val d = distance(step.lat, step.lon, lats[i], lons[i])
                if (d < bestDist) {
                    bestDist = d
                    best = i
                }
                if (d < 1) break
            }
            stepIndex[k] = best
            from = best
            stepCode[k] = dashManeuver(step.type, step.modifier)
            stepExit[k] =
                if (stepCode[k] == CODE_ROUNDABOUT || stepCode[k] == CODE_ROUNDABOUT_ALT) step.exit else NO_EXIT
        }
    }

    /**
     * Posição ([lat], [lon]) → próximo passo e distâncias. `null` se a rota não tem passos ou a posição não é válida
     * (nunca lança). [now] é a hora local, para a previsão de chegada.
     */
    fun update(
        lat: Double,
        lon: Double,
        now: TimeOfDay,
    ): GuideUpdate? {
        if (stepIndex.isEmpty() || lats.size < 2 || !lat.isFinite() || !lon.isFinite()) return null
        // ponto da linha mais próximo (procura a partir do último, com folga para trás)
        val start = maxOf(0, lastIdx - BACK_MARGIN)
        var bestSeg = start
        var bestD = Double.MAX_VALUE
        var bestT = 0.0
        for (i in start until lats.size - 1) {
            val hit = distanceToSegment(lat, lon, lats, lons, i)
            if (hit.dist < bestD) {
                bestD = hit.dist
                bestSeg = i
                bestT = hit.t
            }
        }
        lastIdx = bestSeg
        val done = cum[bestSeg] + (cum[bestSeg + 1] - cum[bestSeg]) * bestT
        val total = cum[cum.size - 1]
        var next = -1
        for (s in 1 until stepIndex.size) {
            if (cum[stepIndex[s]] > done + NEXT_STEP_MARGIN_M) {
                next = s
                break
            }
        }
        if (next < 0) next = stepIndex.size - 1
        val toTurn = (cum[stepIndex[next]] - done).coerceAtLeast(0.0).toInt()
        val left = (total - done).coerceAtLeast(0.0).toInt()
        val secs = if (total > 0) (route.durationS * left / total).coerceIn(0.0, MAX_SECONDS).toInt() else 0
        val state =
            NavState(
                maneuver = stepCode[next],
                roundaboutExit = stepExit[next],
                metersToTurn = toTurn,
                metersLeft = left,
                eta = eta(now, secs),
                remaining = field(secs),
                remainingUnit = unit(secs),
                street = stepName[next],
            )
        return GuideUpdate(state, (total - done).coerceAtLeast(0.0), bestD)
    }

    private companion object {
        const val BACK_MARGIN = 30
        const val NEXT_STEP_MARGIN_M = 3
        const val CODE_ROUNDABOUT = 49
        const val CODE_ROUNDABOUT_ALT = 10
        const val NO_EXIT = 255
        const val MAX_SECONDS = 2_000_000_000.0
    }
}
