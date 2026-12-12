package br.com.cowdash.heart.nav

import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.route.Route

/**
 * O que uma posição resultou: [arrived] (chegou; o rastreador já foi limpo), [needsRoute] (é hora de calcular uma
 * rota nova para o destino) e [navState] (o passo para o painel, se há rota com passos).
 */
internal data class TrackResult(
    val arrived: Boolean,
    val needsRoute: Boolean,
    val navState: NavState?,
)

/**
 * Acompanha a moto até um destino: chegada, guia pelos passos e pedido de recálculo. Sem desenho, sem paradas.
 * Quem calcula a rota (rede, em outra fila) pega um número com [newRequestId] e devolve com [deliver]; só a última
 * requisição vale. Cada instância tem estado próprio; o tempo vem só do [clock].
 */
internal class RouteTracker(
    private val clock: HeartClock,
) {
    private var destLat = 0.0
    private var destLon = 0.0
    private var hasDestination = false
    private var route: Route? = null
    private var guide: RouteGuide? = null
    private var rerouting = Rerouting(clock)
    private var latestRequest = 0

    /** Define o destino e descarta a rota e as requisições em andamento. Coordenada inválida é ignorada. */
    fun setDestination(
        lat: Double,
        lon: Double,
    ) {
        if (!lat.isFinite() || !lon.isFinite()) return
        reset()
        destLat = lat
        destLon = lon
        hasDestination = true
    }

    /** Abre uma requisição de rota; a anterior (se ainda não voltou) passa a ser velha. */
    fun newRequestId(): Int {
        latestRequest++
        return latestRequest
    }

    /** Entrega a rota da requisição [requestId]. Retorno velho (ou sem destino) é ignorado: `false` e nada muda. */
    fun deliver(
        requestId: Int,
        route: Route,
    ): Boolean {
        if (!hasDestination || requestId != latestRequest) return false
        this.route = route
        guide = RouteGuide(route)
        rerouting.routeArrived()
        return true
    }

    /** Uma posição do GPS. Sem destino (ou posição inválida) não faz nada. */
    fun onPosition(
        lat: Double,
        lon: Double,
    ): TrackResult {
        if (!hasDestination || !lat.isFinite() || !lon.isFinite()) return TrackResult(false, false, null)
        if (distance(lat, lon, destLat, destLon) < ARRIVED_M) return arrive()
        val update = guide?.update(lat, lon, clock.timeOfDay())
        if (update != null && update.remainingM < ARRIVED_ROUTE_M && update.lineDistM < Rerouting.OFF_ROUTE_M) {
            return arrive()
        }
        val current = route
        val lineDist = current?.let { distanceToLine(lat, lon, it.lats, it.lons) }
        return TrackResult(false, rerouting.shouldReroute(lineDist), update?.navState)
    }

    /** Esquece destino, rota e requisições (um retorno que chegar depois é ignorado). */
    fun clear() {
        reset()
        hasDestination = false
    }

    private fun arrive(): TrackResult {
        clear()
        return TrackResult(true, false, null)
    }

    private fun reset() {
        route = null
        guide = null
        rerouting = Rerouting(clock)
        latestRequest++
    }

    private companion object {
        const val ARRIVED_M = 40.0

        /** Chegou também quando falta menos que isso pelo traçado (o endereço pode cair longe da rua). */
        const val ARRIVED_ROUTE_M = 25.0
    }
}
