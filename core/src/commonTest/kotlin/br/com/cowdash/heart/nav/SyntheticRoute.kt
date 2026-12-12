package br.com.cowdash.heart.nav

import br.com.cowdash.heart.route.Route
import br.com.cowdash.heart.route.RouteStep
import kotlin.math.PI
import kotlin.math.cos

/** Origem da rota sintética (só para teste; em São Paulo). */
const val LAT0 = -23.0
const val LON0 = -46.0

/** Metros locais (x leste, y norte) → latitude. */
fun latOf(y: Double): Double = LAT0 + y / 110_540.0

/** Metros locais (x leste, y norte) → longitude. */
fun lonOf(x: Double): Double = LON0 + x / (cos(LAT0 * PI / 180.0) * 111_320.0)

private fun step(
    type: String,
    modifier: String,
    x: Double,
    y: Double,
    exit: Int = 255,
    name: String = "",
) = RouteStep(type, modifier, exit, name, latOf(y), lonOf(x))

/**
 * Rota sintética de 3000 m (300 s): norte 1000 m, leste 1000 m, norte 1000 m, pontos a cada 100 m.
 * Passos: partida (0,0); curva à direita (0,1000); rotatória saída 2 (500,1000); curva à esquerda (1000,1000);
 * chegada (1000,2000).
 */
internal fun syntheticRoute(withSteps: Boolean = true): Route {
    val xs = ArrayList<Double>()
    val ys = ArrayList<Double>()
    for (i in 0..10) {
        xs.add(0.0)
        ys.add(i * 100.0)
    }
    for (i in 1..10) {
        xs.add(i * 100.0)
        ys.add(1000.0)
    }
    for (i in 1..10) {
        xs.add(1000.0)
        ys.add(1000.0 + i * 100.0)
    }
    val steps =
        if (withSteps) {
            listOf(
                step("depart", "", 0.0, 0.0, name = "Rua A"),
                step("turn", "right", 0.0, 1000.0, exit = 3, name = "Rua B"),
                step("roundabout", "", 500.0, 1000.0, exit = 2, name = "Praça"),
                step("turn", "left", 1000.0, 1000.0, name = "Rua C"),
                step("arrive", "", 1000.0, 2000.0, name = "Rua C"),
            )
        } else {
            emptyList()
        }
    return Route(
        lats = DoubleArray(xs.size) { latOf(ys[it]) },
        lons = DoubleArray(xs.size) { lonOf(xs[it]) },
        steps = steps,
        durationS = 300.0,
        distanceM = 3000.0,
    )
}
