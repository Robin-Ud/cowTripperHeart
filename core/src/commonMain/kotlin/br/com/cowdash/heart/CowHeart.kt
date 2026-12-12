package br.com.cowdash.heart

import br.com.cowdash.heart.nav.MotionSmoother
import br.com.cowdash.heart.nav.NavState
import br.com.cowdash.heart.nav.RouteFollower
import br.com.cowdash.heart.nav.RouteTracker
import br.com.cowdash.heart.nav.Stop
import br.com.cowdash.heart.platform.DashCrypto
import br.com.cowdash.heart.platform.DashTransport
import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.HeartScheduler
import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.LocationFix
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.platform.PodTransport
import br.com.cowdash.heart.pod.PodEvents
import br.com.cowdash.heart.pod.PodLink
import br.com.cowdash.heart.poi.PoiFindResult
import br.com.cowdash.heart.poi.PoiLists
import br.com.cowdash.heart.poi.PoiPlaceData
import br.com.cowdash.heart.poi.PoiSearch
import br.com.cowdash.heart.protocol.dash.DashEcho
import br.com.cowdash.heart.protocol.dash.DashFrame
import br.com.cowdash.heart.protocol.dash.DashMessages
import br.com.cowdash.heart.protocol.dash.DashSender
import br.com.cowdash.heart.protocol.dash.DashSession
import br.com.cowdash.heart.protocol.dash.DashSessionEvents
import br.com.cowdash.heart.protocol.dash.toHex
import br.com.cowdash.heart.radar.CameraDownload
import br.com.cowdash.heart.radar.DownloadCheck
import br.com.cowdash.heart.radar.SpeedCameras
import br.com.cowdash.heart.route.RouteResult
import br.com.cowdash.heart.route.RouteService
import br.com.cowdash.heart.search.FindResult
import br.com.cowdash.heart.search.PlaceFinder
import br.com.cowdash.heart.search.PlaceSearch
import br.com.cowdash.heart.search.ReserveLimiter
import br.com.cowdash.heart.search.SearchResult
import br.com.cowdash.heart.trip.TripRecorder

/**
 * Porta de entrada do núcleo. **Uma instância por app aberto**: ela atende o painel Tripper Dash (Wi-Fi) e o Tripper
 * Pod (Bluetooth) ao mesmo tempo. As conexões entram e saem ([connect]/[disconnect], [podConnected]/[podDisconnected])
 * e cada uma zera só o próprio estado; destino, rota, paradas, radares e rolê continuam. Nada é global.
 *
 * **Duas filas.** O núcleo não cria threads, e o app precisa respeitar quem pode chamar o quê:
 * - **Fila principal** (uma só, serial, a mesma que recebe o GPS, os pacotes do painel e os retornos do Bluetooth):
 *   tudo que não está na lista abaixo. Todas são rápidas e nunca bloqueiam. O [HeartScheduler] roda aqui.
 * - **Fila de trabalho** (serial, separada): [suggest], [findDestination], [computeRoute], [findNearby] e
 *   [downloadSpeedCameras]. Bloqueiam na rede (até alguns segundos) e só mexem na própria conta; o resultado volta
 *   para a fila principal.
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
    podTransport: PodTransport,
    scheduler: HeartScheduler,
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
                    listener.onPoiListRequested(POI_RECENTS)
                }

                override fun onAuthRejected(
                    code: Int,
                    attempt: Int,
                    retrying: Boolean,
                ) = listener.onAuthRejected(code, attempt, retrying)

                override fun onButton(code: Int) {
                    if (code == BUTTON_REMOVE_STOP) removeNextStop()
                }

                override fun onPoi(
                    first: Int,
                    type: Int,
                ) {
                    if (first == POI_LIST_REQUEST) {
                        listener.onPoiListRequested(type)
                        return
                    }
                    val chosen = poiLists.choose(type, first)
                    if (chosen == null) {
                        log.line("POI: escolha $first fora da lista do tipo $type")
                    } else {
                        log.line("POI: painel escolheu ${chosen.label}")
                        listener.onPoiChosen(PoiPlace(chosen.lat, chosen.lon, chosen.label))
                    }
                }
            },
        )
    private val panel: PanelNavigation = PanelNavigation(sender) { session.authenticated }
    private val pod =
        PodLink(
            podTransport,
            scheduler,
            clock,
            log,
            object : PodEvents {
                override fun onState(state: Int) = listener.onPodState(state)

                override fun onNeedPin() = listener.onPodNeedPin()

                override fun onPaired() = listener.onPodPaired()

                override fun onPairingLost() = listener.onPodPairingLost()

                override fun onReconnect(reason: String) = listener.onPodReconnect(reason)
            },
        )
    private val tracker = RouteTracker(clock)
    private val smoother = MotionSmoother()
    private val follower = RouteFollower()
    private val cameras = SpeedCameras()
    private val trip = TripRecorder(clock)
    private val poiLists = PoiLists()
    private val limiter = ReserveLimiter(clock)
    private val finder = PlaceFinder(http, limiter)
    private var hasDestination = false
    private var destLat = 0.0
    private var destLon = 0.0
    private var lastNotified: NavState? = null

    /** O painel já aceitou a autenticação desta conexão. */
    public val isAuthenticated: Boolean get() = session.authenticated

    /** O Pod está conectado e pronto para receber telas. */
    public val isPodConnected: Boolean get() = pod.isConnected

    /** Há um rolê sendo gravado. */
    public val isRecordingTrip: Boolean get() = trip.isRecording

    // ---- fila principal: painel Dash ----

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

    /** Encerra a conexão com o painel: esquece a autenticação e o que ele já tinha. A rota em curso continua. */
    public fun disconnect() {
        session.reset()
        panel.onDisconnected()
    }

    /** Chame a cada 1 s: o painel apaga a seta se ficar sem notícia, e o Pod cuida do relógio, do ping e dos prazos. */
    public fun tick() {
        panel.tick()
        pod.tick()
    }

    // ---- fila principal: destino, paradas e posição ----

    /** Define o destino (descarta a rota anterior e as paradas). Devolve `false` se a coordenada for inválida. */
    public fun setDestination(
        lat: Double,
        lon: Double,
    ): Boolean {
        if (!validPoint(lat, lon)) return false
        stopNavigation()
        tracker.setDestination(lat, lon)
        destLat = lat
        destLon = lon
        hasDestination = true
        return true
    }

    /** Define de uma vez as [stops] (até 11, na ordem) e o destino. `false` se alguma coordenada for inválida. */
    public fun setPlan(
        stops: List<Waypoint>,
        destLat: Double,
        destLon: Double,
    ): Boolean {
        if (!validPoint(destLat, destLon) || stops.any { !validPoint(it.lat, it.lon) }) return false
        stopNavigation()
        tracker.setPlan(stops.map { Stop(it.lat, it.lon, it.name) }, destLat, destLon)
        this.destLat = destLat
        this.destLon = destLon
        hasDestination = true
        return true
    }

    /** Acrescenta uma parada antes do destino. `false` sem destino, com coordenada inválida ou com 11 paradas. */
    public fun addStop(
        lat: Double,
        lon: Double,
        name: String,
    ): Boolean {
        if (!validPoint(lat, lon)) return false
        val added = tracker.addStop(lat, lon, name)
        if (added) log.line("Rota: parada adicionada (${tracker.stopNames().size})")
        return added
    }

    /** Tira a próxima parada (também é o que o botão "remover parada" do painel faz). `false` se não havia. */
    public fun removeNextStop(): Boolean {
        val removed = tracker.removeNextStop()
        if (removed) log.line("Rota: parada removida")
        return removed
    }

    /** As paradas que faltam, na ordem. */
    public fun stops(): List<Waypoint> =
        tracker.routeStops().zip(tracker.stopNames()) { at, name -> Waypoint(at.first, at.second, name) }

    /** Uma posição do GPS: guia a rota, manda a seta ao painel e ao Pod e avisa o que o app precisa fazer. */
    public fun onLocation(fix: LocationFix): LocationOutcome {
        smoother.onFix(fix.lat, fix.lon, fix.speedMs, fix.bearingDeg, fix.accuracyM, fix.measuredAtMs)
        val result = tracker.onPosition(fix.lat, fix.lon)
        follower.onFix(
            tracker.currentRoute(),
            hasDestination,
            fix.lat,
            fix.lon,
            fix.speedMs,
            fix.accuracyM,
            fix.measuredAtMs,
        )
        cameras.update(fix.lat, fix.lon, fix.bearingDeg, fix.speedMs, clock.nowMs())
        if (trip.onLocation(fix)) listener.onTripSnapshot(trip.snapshotJson())
        val limit = cameras.aheadLimit()
        val distance = if (limit >= 0) cameras.aheadDistance() else NO_RADAR
        val over = limit > 0 && SpeedCameras.over(limit, fix.speedMs * MS_TO_KMH)
        feedPod(fix, distance)
        result.stopReached?.let { name ->
            log.line("Rota: chegou na parada, seguindo")
            listener.onStopReached(name)
        }
        if (result.arrived) {
            endNavigation()
            listener.onArrived()
            return LocationOutcome(true, false, limit, distance, over)
        }
        val state = result.navState
        if (state != null) {
            if (state != lastNotified) {
                lastNotified = state
                listener.onNavStep(state.toStep())
            }
            panel.update(state)
            pod.setNav(state)
        }
        return LocationOutcome(false, result.needsRoute, limit, distance, over)
    }

    /** Abre um pedido de rota a partir de [from]; `null` se não há destino. Invalida o pedido anterior. */
    public fun beginRouteRequest(from: LocationFix): RouteRequest? {
        if (!hasDestination) return null
        return RouteRequest(tracker.newRequestId(), from, destLat, destLon, tracker.routeStops())
    }

    /** Entrega a resposta de [computeRoute]. `false` se era velha, falhou ou o destino mudou: nada muda. */
    public fun deliverRoute(response: RouteResponse): Boolean {
        val route = response.route ?: return false
        return tracker.deliver(response.requestId, route)
    }

    /** Cancela o destino, as paradas e a rota e manda o fim da navegação ao painel e ao Pod. */
    public fun stopNavigation() {
        tracker.clear()
        hasDestination = false
        endNavigation()
    }

    /**
     * Onde desenhar a moto em [nowMs] (a escala de [HeartClock.nowMs]): sobre a linha da rota quando ela está
     * colada nela, senão a posição suavizada entre as leituras. `null` antes da primeira leitura do GPS.
     */
    public fun mapPose(nowMs: Long): MapPose? {
        follower.sample(tracker.currentRoute(), nowMs)?.let { return MapPose(it.lat, it.lon, it.bearing, true) }
        return smoother.sample(nowMs)?.let { MapPose(it.lat, it.lon, it.bearing, false) }
    }

    // ---- fila principal: pontos próximos ----

    /**
     * Manda ao painel a lista do [type] (até 5; o painel mostra [PoiPlace.label]). Guarda a lista para resolver a
     * escolha dele. Antes de autenticar só guarda.
     */
    public fun sendPoiList(
        type: Int,
        places: List<PoiPlace>,
    ) {
        val shown = places.take(PoiSearch.MAX)
        poiLists.put(type, shown.map { PoiPlaceData(it.lat, it.lon, it.label) })
        if (!session.authenticated) return
        val messages = DashMessages.poiList(type, shown.map { it.label })
        sender.send("POI: lista tipo $type", messages[0])
        sender.send("POI: ${shown.size} itens", messages[1])
    }

    // ---- fila principal: radares ----

    /** Carrega a base de radares (`{"r":[[lat,lon,limite,sentido,eixo]...]}`). Devolve quantos leu, ou -1 se não serve. */
    public fun loadSpeedCameras(json: String): Int {
        val count = cameras.load(json)
        log.line(if (count < 0) "Radares: base recusada" else "Radares: $count carregados")
        return count
    }

    /** Radares que o usuário marcou como inexistentes (as chaves de [IgnoreResult.key] guardadas pelo app). */
    public fun setIgnoredCameras(keys: List<String>) {
        cameras.setIgnored(keys)
    }

    /** "Não tem radar aqui": marca o radar do último aviso (até 2 minutos depois de passar). */
    public fun ignoreRecentCamera(): IgnoreResult {
        val out = cameras.ignoreRecent(clock.nowMs())
        return IgnoreResult(out.key.orEmpty(), out.message)
    }

    // ---- fila principal: rolê ----

    /** Começa a gravar um rolê (ignora se já grava). */
    public fun startTrip() {
        trip.start()
        log.line("Diário: registrando viagem")
    }

    /** Encerra o rolê. Se [TripSummary.saved] o app guarda o `json`; viagem curta demais (< 500 m) é descartada. */
    public fun finishTrip(): TripSummary {
        val result = trip.finish()
        val s = trip.summary()
        log.line(if (result.saved) "Diário: viagem salva" else "Diário: viagem descartada")
        return TripSummary(result.saved, result.json, s.meters, s.movingSec, s.maxKmh, s.avgKmh, s.startedAtEpochMs)
    }

    // ---- fila principal: Pod (Bluetooth) ----

    /**
     * O canal de escrita do Pod abriu. [paired] diz se este aparelho já foi pareado (o app guardou em `onPodPaired`).
     * Devolve o número da conexão: passe-o a [podWriteDone].
     */
    public fun podConnected(paired: Boolean): Int = pod.connected(paired)

    /** Uma escrita no Pod terminou (`didWriteValueFor` no iPhone). Retorno de conexão velha é ignorado. */
    public fun podWriteDone(
        connection: Int,
        status: Int,
    ) {
        pod.writeDone(connection, status)
    }

    /**
     * O Bluetooth do Pod caiu ou nunca abriu. [status] é o código da queda e [podDropped] diz se foi o próprio Pod
     * que fechou. Devolve quantos ms esperar antes de procurar de novo.
     */
    public fun podDisconnected(
        status: Int,
        podDropped: Boolean,
    ): Long = pod.disconnected(status, podDropped)

    /** O usuário digitou o PIN que o Pod mostra. Só vale depois de `onPodNeedPin`. */
    public fun podSendPin(pin: String) {
        pod.sendPin(pin)
    }

    /** Esquece o pareamento: avisa `onPodPairingLost` e pede a reconexão por `onPodReconnect`. */
    public fun podForgetPairing() {
        log.line("Pod: pareamento esquecido; na próxima conexão o Tripper mostra um PIN novo")
        listener.onPodPairingLost()
        listener.onPodReconnect("pareamento esquecido")
    }

    /** O app parou de procurar o Pod: o estado volta a desligado. */
    public fun podStop() {
        pod.stop()
    }

    /** Em repouso (sem rota) mostra a bússola em vez do relógio. Padrão: relógio. */
    public fun setPodCompassWhenIdle(on: Boolean) {
        pod.setCompassWhenIdle(on)
    }

    /** Bateria do celular em %, ou -1 se carregando ou desconhecida. Abaixo de 15% o Pod avisa. */
    public fun setPhoneBattery(percent: Int) {
        pod.setBattery(percent)
    }

    /** Há uma ligação tocando ou em curso: o Pod mostra o ícone dela no lugar da seta. */
    public fun setCallActive(active: Boolean) {
        pod.setCall(active)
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

    /** Calcula a rota do pedido, com o rumo da moto e as paradas. Só usa a rede, nunca o estado do núcleo. Bloqueante. */
    public fun computeRoute(request: RouteRequest): RouteResponse =
        when (val r = RouteService.compute(http, request.from, request.toLat, request.toLon, request.stops)) {
            is RouteResult.Success -> RouteResponse(request.id, null, r.route)
            is RouteResult.Failure -> RouteResponse(request.id, r.message, null)
        }

    /**
     * Os 5 pontos mais próximos de [near] para os tipos 10 a 13 (posto, restaurante, Royal Enfield, estacionamento).
     * Sem posição devolve o motivo em `error`. Favoritos e recentes (20 e 30) são do app. Bloqueante.
     */
    public fun findNearby(
        type: Int,
        near: LocationFix?,
    ): PoiList =
        when (val r = PoiSearch.find(http, limiter, type, near)) {
            is PoiFindResult.Found -> PoiList(r.places.map { PoiPlace(it.lat, it.lon, it.label) }, null)
            is PoiFindResult.Problem -> PoiList(emptyList(), r.text)
        }

    /**
     * Baixa a base de radares do site e confere (até 8 MB, pelo menos 5000 radares). Devolve o `json` para o app
     * guardar e entregar a [loadSpeedCameras]; base suspeita volta com `error`. Bloqueante.
     */
    public fun downloadSpeedCameras(): CameraDownloadResult {
        val res = http.get(CAMERAS_URL, CAMERAS_TIMEOUT_MS)
        val body =
            res.body
                ?: return CameraDownloadResult(
                    "",
                    0,
                    "Sem internet para baixar os radares (${res.error ?: "sem resposta"}).",
                )
        return when (val check = CameraDownload.validateDownload(body.encodeToByteArray())) {
            is DownloadCheck.Valid -> CameraDownloadResult(body, check.count, null)
            is DownloadCheck.Rejected -> CameraDownloadResult("", 0, "Base de radares recusada: ${check.reason}.")
        }
    }

    // ---- por dentro ----

    private fun feedPod(
        fix: LocationFix,
        radarMeters: Int,
    ) {
        pod.setPosition(fix.lat, fix.lon, fix.measuredAtMs)
        pod.setRadar(radarMeters)
        pod.setStopAhead(tracker.stopNames().isNotEmpty())
        if (fix.bearingDeg >= 0 && fix.bearingDeg.isFinite()) pod.setBearing(fix.bearingDeg.toFloat())
    }

    private fun endNavigation() {
        lastNotified = null
        panel.end()
        pod.clearNav()
    }

    private fun validPoint(
        lat: Double,
        lon: Double,
    ): Boolean = lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0

    private fun NavState.toStep(): NavStep =
        NavStep(maneuver, roundaboutExit, metersToTurn, metersLeft, eta, remaining, street.orEmpty())

    private companion object {
        const val BUTTON_REMOVE_STOP = 32
        const val POI_LIST_REQUEST = 0xAA
        const val POI_RECENTS = 30
        const val NO_RADAR = -1
        const val MS_TO_KMH = 3.6
        const val CAMERAS_URL = "https://cowdash.com.br/radares.json"
        const val CAMERAS_TIMEOUT_MS = 30_000
    }
}
