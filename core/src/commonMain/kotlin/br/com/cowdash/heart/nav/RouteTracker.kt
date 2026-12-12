package br.com.cowdash.heart.nav

import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.route.Route

/**
 * O que uma posição resultou: [arrived] (chegou; o rastreador já foi limpo), [needsRoute] (é hora de calcular uma
 * rota nova para o destino), [navState] (o passo para o painel, se há rota com passos) e [stopReached] (nome da
 * parada em que a moto acabou de chegar; a parada já saiu da lista e a rota foi descartada: `needsRoute` vem `true`).
 */
internal data class TrackResult(
    val arrived: Boolean,
    val needsRoute: Boolean,
    val navState: NavState?,
    val stopReached: String? = null,
)

/**
 * Acompanha a moto até um destino: chegada, paradas intermediárias, guia pelos passos e pedido de recálculo. Sem desenho.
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
    private val stops = Stops()

    /** Paradas atuais (lat, lon), na ordem, para o pedido de rota. */
    fun routeStops(): List<Pair<Double, Double>> = stops.points()

    /** A rota em uso (a referência muda a cada rota nova), ou `null` sem rota. */
    fun currentRoute(): Route? = route

    /** Nomes das paradas atuais, na ordem. */
    fun stopNames(): List<String> = stops.names()

    /** Acrescenta uma parada antes do destino e descarta a rota. `false` se não há destino ou já tem 11. */
    fun addStop(
        lat: Double,
        lon: Double,
        name: String,
    ): Boolean {
        if (!hasDestination || !lat.isFinite() || !lon.isFinite() || !stops.add(Stop(lat, lon, name))) return false
        dropRoute()
        return true
    }

    /** Tira a próxima parada e descarta a rota. `false` se não havia parada. */
    fun removeNextStop(): Boolean {
        if (!stops.removeNext()) return false
        dropRoute()
        return true
    }

    /** Troca paradas e destino de uma vez (só as 11 primeiras paradas) e descarta a rota. Coordenada inválida é ignorada. */
    fun setPlan(
        stopList: List<Stop>,
        destLat: Double,
        destLon: Double,
    ) {
        if (!destLat.isFinite() || !destLon.isFinite()) return
        reset()
        stops.replaceAll(stopList)
        this.destLat = destLat
        this.destLon = destLon
        hasDestination = true
    }

    /** Define o destino e descarta a rota e as requisições em andamento. Coordenada inválida é ignorada. */
    fun setDestination(
        lat: Double,
        lon: Double,
    ) {
        if (!lat.isFinite() || !lon.isFinite()) return
        reset()
        stops.clear()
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
        val reached = stops.reachedFirst(lat, lon)
        if (reached != null) {
            dropRoute()
            return TrackResult(false, rerouting.shouldReroute(null), null, reached)
        }
        val update = guide?.update(lat, lon, clock.timeOfDay())
        if (update != null &&
            update.remainingM < ARRIVED_ROUTE_M &&
            update.lineDistM < Rerouting.OFF_ROUTE_M &&
            stops.isEmpty
        ) {
            return arrive()
        }
        val current = route
        val lineDist = current?.let { distanceToLine(lat, lon, it.lats, it.lons) }
        return TrackResult(false, rerouting.shouldReroute(lineDist), update?.navState)
    }

    /** Esquece destino, rota e requisições (um retorno que chegar depois é ignorado). */
    fun clear() {
        reset()
        stops.clear()
        hasDestination = false
    }

    private fun arrive(): TrackResult {
        clear()
        return TrackResult(true, false, null)
    }

    /** Descarta a rota e as requisições: o próximo [onPosition] pede cálculo (as paradas mudaram). */
    private fun dropRoute() = reset()

    private fun reset() {
        route = null
        guide = null
        rerouting = Rerouting(clock)
        latestRequest++
    }

    private companion object {
        const val ARRIVED_M = 40.0

        /** Chegou também quando falta menos que isso pelo traçado (o endereço pode cair longe da rua); só sem paradas. */
        const val ARRIVED_ROUTE_M = 25.0
    }
}
