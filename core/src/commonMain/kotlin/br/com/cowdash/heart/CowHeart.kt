package br.com.cowdash.heart

import br.com.cowdash.heart.nav.NavState
import br.com.cowdash.heart.nav.RouteTracker
import br.com.cowdash.heart.platform.DashCrypto
import br.com.cowdash.heart.platform.DashTransport
import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.LocationFix
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.protocol.dash.DashEcho
import br.com.cowdash.heart.protocol.dash.DashFrame
import br.com.cowdash.heart.protocol.dash.DashSender
import br.com.cowdash.heart.protocol.dash.DashSession
import br.com.cowdash.heart.protocol.dash.DashSessionEvents
import br.com.cowdash.heart.protocol.dash.toHex
import br.com.cowdash.heart.route.RouteResult
import br.com.cowdash.heart.route.RouteService
import br.com.cowdash.heart.search.FindResult
import br.com.cowdash.heart.search.PlaceFinder
import br.com.cowdash.heart.search.PlaceSearch
import br.com.cowdash.heart.search.ReserveLimiter
import br.com.cowdash.heart.search.SearchResult

/**
 * Porta de entrada do núcleo. Uma instância por conexão com o painel; nada é global.
 *
 * **Duas filas.** O núcleo não cria threads, e o app precisa respeitar quem pode chamar o quê:
 * - **Fila principal** (uma só, serial, a mesma que recebe o GPS e os pacotes do painel): [connect], [onPacket],
 *   [disconnect], [setDestination], [onLocation], [beginRouteRequest], [deliverRoute], [tick], [stopNavigation].
 *   Todas são rápidas e nunca bloqueiam.
 * - **Fila de trabalho** (serial, separada): [suggest], [findDestination], [computeRoute]. Bloqueiam na rede
 *   (até alguns segundos) e só mexem na própria conta; o resultado volta para a fila principal.
 *
 * Fluxo de uma rota: `setDestination` → `onLocation` devolve `needsRoute` → `beginRouteRequest` (principal) →
 * `computeRoute` (trabalho) → `deliverRoute` (principal). Se outro pedido abrir enquanto este calcula, a resposta
 * velha é ignorada.
 */
public class CowHeart(
    transport: DashTransport,
    crypto: DashCrypto,
    private val clock: HeartClock,
    private val http: HttpFetcher,
    private val log: LogSink,
    private val listener: HeartListener,
) {
    private val sender = DashSender(transport, log)
    private val session: DashSession =
        DashSession(
            crypto,
            sender,
            log,
            object : DashSessionEvents {
                override fun onAuthenticated() {
                    listener.onAuthenticated()
                    panel.onPanelReady()
                }

                override fun onAuthRejected(
                    code: Int,
                    attempt: Int,
                    retrying: Boolean,
                ) = listener.onAuthRejected(code, attempt, retrying)
            },
        )
    private val panel: PanelNavigation = PanelNavigation(sender) { session.authenticated }
    private val tracker = RouteTracker(clock)
    private val finder = PlaceFinder(http, ReserveLimiter(clock))
    private var hasDestination = false
    private var destLat = 0.0
    private var destLon = 0.0
    private var lastNotified: NavState? = null

    /** O painel já aceitou a autenticação desta conexão. */
    public val isAuthenticated: Boolean get() = session.authenticated

    // ---- fila principal ----

    /** Começa uma conexão: zera a autenticação e manda a abertura para o painel [ssid]. */
    public fun connect(
        ssid: String,
        deviceName: String,
    ) {
        panel.onDisconnected()
        session.start(ssid, deviceName, clock.timeOfDay())
    }

    /** Entrega um pacote recebido do painel (porta 2000 ou 2002), com quem mandou. */
    public fun onPacket(
        data: ByteArray,
        fromIp: String,
        fromPort: Int,
    ) {
        if (DashEcho.isOwn(fromIp, fromPort, data)) return
        log.line("← [$fromIp:$fromPort] ${data.toHex()}")
        val now = clock.timeOfDay()
        for (tlv in DashFrame.parse(data)) session.handle(tlv, now)
    }

    /** Encerra a conexão: esquece a autenticação e o que o painel já tinha. A rota em curso continua. */
    public fun disconnect() {
        session.reset()
        panel.onDisconnected()
    }

    /** Define o destino (descarta a rota anterior). Devolve `false` se a coordenada for inválida. */
    public fun setDestination(
        lat: Double,
        lon: Double,
    ): Boolean {
        if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return false
        stopNavigation()
        tracker.setDestination(lat, lon)
        destLat = lat
        destLon = lon
        hasDestination = true
        return true
    }

    /** Uma posição do GPS: guia a rota, manda a seta ao painel e avisa o que o app precisa fazer. */
    public fun onLocation(fix: LocationFix): LocationOutcome {
        val result = tracker.onPosition(fix.lat, fix.lon)
        if (result.arrived) {
            endNavigation()
            listener.onArrived()
            return LocationOutcome(arrived = true, needsRoute = false)
        }
        val state = result.navState
        if (state != null) {
            if (state != lastNotified) {
                lastNotified = state
                listener.onNavStep(state.toStep())
            }
            panel.update(state)
        }
        return LocationOutcome(arrived = false, needsRoute = result.needsRoute)
    }

    /** Abre um pedido de rota a partir de [from]; `null` se não há destino. Invalida o pedido anterior. */
    public fun beginRouteRequest(from: LocationFix): RouteRequest? {
        if (!hasDestination) return null
        return RouteRequest(tracker.newRequestId(), from, destLat, destLon)
    }

    /** Entrega a resposta de [computeRoute]. `false` se era velha, falhou ou o destino mudou: nada muda. */
    public fun deliverRoute(response: RouteResponse): Boolean {
        val route = response.route ?: return false
        return tracker.deliver(response.requestId, route)
    }

    /** Chame a cada 1 s: o painel apaga a seta se ficar sem notícia. */
    public fun tick() {
        panel.tick()
    }

    /** Cancela o destino e a rota e manda o fim da navegação ao painel. */
    public fun stopNavigation() {
        tracker.clear()
        hasDestination = false
        endNavigation()
    }

    // ---- fila de trabalho ----

    /** Sugestões para o texto digitado. Menos de 3 letras não chama a rede. Bloqueante. */
    public fun suggest(
        query: String,
        near: LocationFix?,
    ): SuggestionList =
        when (val r = PlaceSearch.search(http, query, near)) {
            is SearchResult.Ok ->
                SuggestionList(
                    r.items.map { PlaceSuggestion(it.title, it.detail, it.lat, it.lon, it.distance(), it.isStreet) },
                    null,
                )
            is SearchResult.Failure -> SuggestionList(emptyList(), r.message)
        }

    /** Resolve o texto do destino (nome, endereço ou coordenadas) em um lugar. [fresh]: [near] é o GPS de agora. Bloqueante. */
    public fun findDestination(
        text: String,
        near: LocationFix?,
        fresh: Boolean,
    ): DestinationResult =
        when (val r = finder.find(text, near, fresh)) {
            is FindResult.Found -> DestinationResult(true, r.lat, r.lon, r.name, "")
            is FindResult.Problem -> DestinationResult(false, 0.0, 0.0, "", r.text)
        }

    /** Calcula a rota do pedido, com o rumo da moto. Só usa a rede, nunca o estado do núcleo. Bloqueante. */
    public fun computeRoute(request: RouteRequest): RouteResponse =
        when (val r = RouteService.compute(http, request.from, request.toLat, request.toLon)) {
            is RouteResult.Success -> RouteResponse(request.id, null, r.route)
            is RouteResult.Failure -> RouteResponse(request.id, r.message, null)
        }

    private fun endNavigation() {
        lastNotified = null
        panel.end()
    }

    private fun NavState.toStep(): NavStep =
        NavStep(maneuver, roundaboutExit, metersToTurn, metersLeft, eta, remaining, street.orEmpty())
}
