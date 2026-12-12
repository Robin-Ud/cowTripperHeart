package br.com.cowdash.heart

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.fakes.FakeCrypto
import br.com.cowdash.heart.fakes.FakeHttp
import br.com.cowdash.heart.fakes.FakeLog
import br.com.cowdash.heart.fakes.FakePodTransport
import br.com.cowdash.heart.fakes.FakeScheduler
import br.com.cowdash.heart.fakes.FakeTransport
import br.com.cowdash.heart.fakes.RecordingListener
import br.com.cowdash.heart.platform.LocationFix
import br.com.cowdash.heart.protocol.dash.DashFrame
import br.com.cowdash.heart.protocol.dash.Tlv
import br.com.cowdash.heart.route.OSRM_CURTA
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A fachada unificada: o painel Dash e o Pod juntos, mais paradas, radares, pontos próximos e rolê. */
class FachadaEtapa2Test {
    private val transport = FakeTransport()
    private val pod = FakePodTransport()
    private val scheduler = FakeScheduler()
    private val clock = FakeClock(ms = 100_000)
    private val http =
        FakeHttp().apply {
            on("https://router.project-osrm.org/route/v1/driving/", OSRM_CURTA)
        }
    private val listener = RecordingListener()
    private val heart = CowHeart(transport, FakeCrypto(), clock, http, FakeLog(), listener, pod, scheduler)
    private var conn = 0

    private val start = -22.9 to -43.2
    private val destination = -22.8985 to -43.1975
    private val stopA = -22.8995 to -43.199
    private val stopB = -22.899 to -43.198

    private fun fix(
        at: Pair<Double, Double>,
        speedMs: Double = 10.0,
    ) = LocationFix(
        at.first,
        at.second,
        bearingDeg = 90.0,
        speedMs = speedMs,
        accuracyM = 5.0,
        altitudeM = Double.NaN,
        measuredAtMs = clock.nowMs(),
    )

    private fun panelSays(vararg tlvs: Tlv) = heart.onPacket(DashFrame.frame(1, tlvs.toList()), "192.168.1.1", 2000)

    private fun authenticate() {
        heart.connect("RE_Painel", "Moto")
        panelSays(Tlv(7, 2, ByteArray(16) { (it + 1).toByte() }), Tlv(7, 3, byteArrayOf(1, 0, 1)))
        panelSays(Tlv.ofByte(7, 1, 1))
        assertTrue(heart.isAuthenticated)
    }

    private fun sentTlvs(from: Int = 0) = transport.sent.drop(from).map { DashFrame.parse(it).drop(1) }

    /** Devolve o retorno de cada escrita do Pod até a fila esvaziar. */
    private fun drainPod() {
        var seen = -1
        while (pod.written.size != seen) {
            seen = pod.written.size
            heart.podWriteDone(conn, 0)
        }
    }

    private fun podPass(ms: Long) {
        clock.ms += ms
        scheduler.advance(ms)
        drainPod()
    }

    private fun connectPod(paired: Boolean = true) {
        conn = heart.podConnected(paired)
        podPass(700)
    }

    private fun podHeads() = pod.written.map { it[0].toInt() and 0xFF }

    private fun routeFrom(from: Pair<Double, Double> = start) {
        val first = fix(from)
        val request = assertNotNull(heart.beginRouteRequest(first))
        val response = heart.computeRoute(request)
        assertNull(response.error)
        assertTrue(heart.deliverRoute(response))
    }

    // ---- Pod ----

    @Test
    fun `pod pareado entra sem pin e fica em repouso com o relogio`() {
        connectPod()
        assertEquals(listOf(0x21, 0x50, 0x03, 0x03, 0x03), podHeads())
        assertTrue(heart.isPodConnected)
        assertEquals(listOf(2, 4), listener.podStates)
        pod.written.clear()
        podPass(2_000)
        heart.tick()
        drainPod()
        assertEquals(listOf(0x03), podHeads())
    }

    @Test
    fun `pod novo pede o pin e so pareia depois de 3 s`() {
        conn = heart.podConnected(false)
        drainPod()
        assertEquals(1, listener.podNeedPin)
        heart.podSendPin("1234")
        podPass(300)
        assertTrue(heart.isPodConnected)
        assertEquals(0, listener.podPaired)
        podPass(3_000)
        heart.tick()
        assertEquals(1, listener.podPaired)
    }

    @Test
    fun `queda do pod devolve a espera e o estado volta a procurar`() {
        connectPod()
        assertEquals(1_000L, heart.podDisconnected(19, podDropped = true))
        assertFalse(heart.isPodConnected)
        assertEquals(1, listener.podStates.last())
    }

    @Test
    fun `esquecer o pareamento avisa o app`() {
        connectPod()
        heart.podForgetPairing()
        assertEquals(1, listener.podPairingLost)
        assertEquals(listOf("pareamento esquecido"), listener.podReconnects)
    }

    @Test
    fun `a seta vai ao painel e ao pod ao mesmo tempo`() {
        authenticate()
        connectPod()
        assertTrue(heart.setDestination(destination.first, destination.second))
        heart.onLocation(fix(start))
        routeFrom()
        val before = transport.sent.size
        pod.written.clear()
        heart.onLocation(fix(start))
        drainPod()
        assertTrue(sentTlvs(before).any { t -> t.any { it.group == 5 && it.id == 2 } }, "o painel recebeu a seta")
        val screen = pod.written.last()
        assertEquals(0x10, screen[0].toInt() and 0xFF, "o pod recebeu a tela de navegação")
        assertEquals(0x11, screen[1].toInt() and 0xFF)
    }

    @Test
    fun `fim da navegacao devolve o pod ao repouso`() {
        connectPod()
        assertTrue(heart.setDestination(destination.first, destination.second))
        heart.onLocation(fix(start))
        routeFrom()
        heart.onLocation(fix(start))
        drainPod()
        pod.written.clear()
        heart.stopNavigation()
        drainPod()
        assertEquals(listOf(0x03), podHeads())
    }

    // ---- paradas ----

    @Test
    fun `duas paradas entram no pedido da rota com um rumo por ponto`() {
        assertTrue(heart.setDestination(destination.first, destination.second))
        assertTrue(heart.addStop(stopA.first, stopA.second, "Parada A"))
        assertTrue(heart.addStop(stopB.first, stopB.second, "Parada B"))
        assertEquals(listOf("Parada A", "Parada B"), heart.stops().map { it.name })
        routeFrom()
        val url = http.requested.first()
        assertTrue(url.contains("/driving/-43.200000,-22.900000;-43.199000,-22.899500;-43.198000,-22.899000;"), url)
        assertTrue(url.endsWith("&bearings=90,60;;;"), url)
    }

    @Test
    fun `parada sem destino e coordenada ruim sao recusadas`() {
        assertFalse(heart.addStop(stopA.first, stopA.second, "Sem destino"))
        assertTrue(heart.setDestination(destination.first, destination.second))
        assertFalse(heart.addStop(200.0, 0.0, "Ruim"))
        assertFalse(heart.setPlan(listOf(Waypoint(0.0, 500.0, "x")), 0.0, 0.0))
    }

    @Test
    fun `chegar numa parada avisa o app e pede a rota do trecho seguinte`() {
        assertTrue(heart.setDestination(destination.first, destination.second))
        assertTrue(heart.addStop(stopA.first, stopA.second, "Parada A"))
        heart.onLocation(fix(start))
        routeFrom()
        val outcome = heart.onLocation(fix(stopA))
        assertEquals(listOf("Parada A"), listener.stopsReached)
        assertTrue(outcome.needsRoute)
        assertTrue(heart.stops().isEmpty())
    }

    @Test
    fun `botao de remover parada do painel tira a proxima parada`() {
        authenticate()
        assertTrue(heart.setDestination(destination.first, destination.second))
        assertTrue(heart.addStop(stopA.first, stopA.second, "Parada A"))
        panelSays(Tlv.ofByte(9, 0, 32))
        assertTrue(heart.stops().isEmpty())
    }

    @Test
    fun `plano troca paradas e destino de uma vez`() {
        assertTrue(
            heart.setPlan(listOf(Waypoint(stopA.first, stopA.second, "A")), destination.first, destination.second),
        )
        assertEquals(1, heart.stops().size)
        assertNotNull(heart.beginRouteRequest(fix(start)))
    }

    // ---- radares ----

    private val radarJson = """{"r":[[-22.9,-43.199024,60,90,-1]]}"""

    @Test
    fun `radar a frente aparece no outcome e no pod`() {
        connectPod()
        assertEquals(1, heart.loadSpeedCameras(radarJson))
        assertTrue(heart.setDestination(destination.first, destination.second))
        heart.onLocation(fix(start))
        routeFrom()
        pod.written.clear()
        val outcome = heart.onLocation(fix(start))
        drainPod()
        assertEquals(60, outcome.radarLimitKmh)
        assertTrue(outcome.radarDistanceM in 90..110, "dist ${outcome.radarDistanceM}")
        assertFalse(outcome.overSpeed)
        assertEquals(0x3C, pod.written.last()[7].toInt() and 0xFF)
        assertTrue(heart.onLocation(fix(start, speedMs = 20.0)).overSpeed, "72 km/h passa de 60 mais 3")
    }

    @Test
    fun `base de radares ruim e recusada e a atual fica`() {
        assertEquals(1, heart.loadSpeedCameras(radarJson))
        assertEquals(-1, heart.loadSpeedCameras("lixo"))
        assertEquals(60, heart.onLocation(fix(start)).radarLimitKmh)
    }

    @Test
    fun `ignorar o radar marca o ultimo aviso e some`() {
        assertEquals(1, heart.loadSpeedCameras(radarJson))
        assertEquals("", heart.ignoreRecentCamera().key)
        assertEquals(60, heart.onLocation(fix(start)).radarLimitKmh)
        val ignored = heart.ignoreRecentCamera()
        assertEquals("-22.90000,-43.19902", ignored.key)
        assertEquals(-1, heart.onLocation(fix(start)).radarLimitKmh)
        // o app guarda a chave e devolve na próxima abertura
        assertEquals(1, heart.loadSpeedCameras(radarJson))
        heart.setIgnoredCameras(listOf(ignored.key))
        assertEquals(-1, heart.onLocation(fix(start)).radarLimitKmh)
    }

    @Test
    fun `base baixada pequena demais e recusada`() {
        http.on("https://cowdash.com.br/radares.json", radarJson)
        val result = heart.downloadSpeedCameras()
        assertEquals("", result.json)
        assertNotNull(result.error)
    }

    @Test
    fun `sem internet o download dos radares devolve o erro`() {
        http.fail("https://cowdash.com.br/radares.json", "sem sinal")
        val result = heart.downloadSpeedCameras()
        assertTrue(result.error.orEmpty().contains("sem sinal"))
    }

    // ---- pontos próximos ----

    @Test
    fun `painel pede recentes ao autenticar e o app responde com a lista`() {
        authenticate()
        assertEquals(listOf(30), listener.poiRequests)
        val before = transport.sent.size
        heart.sendPoiList(30, listOf(PoiPlace(-22.9, -43.2, "Casa 1.2km"), PoiPlace(-22.8, -43.1, "Trabalho 3km")))
        val frames = sentTlvs(before)
        assertEquals(2, frames.size)
        assertTrue(frames[0].any { it.group == 5 && it.id == 0x2E && it.firstByte() == 30 })
        assertEquals(listOf(0x2F, 0x30, 0x31, 0x32, 0x33), frames[1].map { it.id })
    }

    @Test
    fun `escolha do painel vira onPoiChosen com o lugar da lista`() {
        authenticate()
        heart.sendPoiList(10, listOf(PoiPlace(-22.9, -43.2, "Posto A 1.2km"), PoiPlace(-22.8, -43.1, "Posto B 3km")))
        panelSays(Tlv(9, 3, byteArrayOf(1, 10)))
        assertEquals(listOf(PoiPlace(-22.8, -43.1, "Posto B 3km")), listener.poiChosen)
        panelSays(Tlv(9, 3, byteArrayOf(4, 10)))
        assertEquals(1, listener.poiChosen.size, "índice fora da lista é ignorado")
        panelSays(Tlv(9, 3, byteArrayOf(0xAA.toByte(), 12)))
        assertEquals(listOf(30, 12), listener.poiRequests)
    }

    @Test
    fun `lista do tipo que nunca foi mandado nao escolhe nada`() {
        authenticate()
        panelSays(Tlv(9, 3, byteArrayOf(0, 11)))
        assertTrue(listener.poiChosen.isEmpty())
    }

    @Test
    fun `findNearby devolve os mais proximos com o rotulo do painel`() {
        http.on(
            "https://nominatim.openstreetmap.org/search",
            """[{"lat":"-22.9005","lon":"-43.2005","name":"Posto Teste"}]""",
        )
        val list = heart.findNearby(10, fix(start))
        assertNull(list.error)
        assertEquals(1, list.items.size)
        assertTrue(list.items[0].label.startsWith("Posto Teste"), list.items[0].label)
        assertTrue(list.items[0].label.length <= 19)
    }

    @Test
    fun `findNearby sem gps explica o problema`() {
        val list = heart.findNearby(10, null)
        assertTrue(list.items.isEmpty())
        assertEquals("Sem GPS para procurar por perto.", list.error)
    }

    // ---- rolê e mapa ----

    private fun ride(
        steps: Int,
        meterStep: Double,
    ) {
        var lon = -43.2
        repeat(steps) {
            clock.ms += 1_000
            lon += meterStep / 102_500.0
            heart.onLocation(fix(-22.9 to lon, speedMs = 15.0))
        }
    }

    @Test
    fun `rolê longo e salvo com o json do android e o resumo`() {
        heart.startTrip()
        assertTrue(heart.isRecordingTrip)
        ride(steps = 70, meterStep = 10.0)
        val summary = heart.finishTrip()
        assertFalse(heart.isRecordingTrip)
        assertTrue(summary.saved)
        assertTrue(summary.meters > 600, "metros ${summary.meters}")
        assertTrue(summary.json.startsWith("{\"inicio\":"))
        assertTrue(summary.json.contains("\"terminada\":true"))
        assertTrue(summary.maxKmh in 50.0..60.0, "vmax ${summary.maxKmh}")
        assertEquals(1, listener.tripSnapshots.size, "um snapshot por minuto")
        assertTrue(listener.tripSnapshots[0].contains("\"terminada\":false"))
    }

    @Test
    fun `rolê curto demais e descartado`() {
        heart.startTrip()
        ride(steps = 3, meterStep = 10.0)
        val summary = heart.finishTrip()
        assertFalse(summary.saved)
        assertEquals("", summary.json)
    }

    @Test
    fun `sem gravar nao ha rolê para salvar`() {
        ride(steps = 3, meterStep = 10.0)
        assertFalse(heart.finishTrip().saved)
        assertTrue(listener.tripSnapshots.isEmpty())
    }

    @Test
    fun `mapPose so existe depois do primeiro gps e cola na rota quando ela existe`() {
        assertNull(heart.mapPose(clock.nowMs()))
        heart.onLocation(fix(start))
        val free = assertNotNull(heart.mapPose(clock.nowMs()))
        assertFalse(free.onRoute)
        assertTrue(heart.setDestination(destination.first, destination.second))
        heart.onLocation(fix(start))
        routeFrom()
        heart.onLocation(fix(start))
        val onRoute = assertNotNull(heart.mapPose(clock.nowMs()))
        assertTrue(onRoute.onRoute)
        assertEquals(-22.9, onRoute.lat, 0.0005)
    }

    @Test
    fun `duas instancias nao dividem paradas nem radares`() {
        val other =
            CowHeart(
                FakeTransport(),
                FakeCrypto(),
                FakeClock(),
                FakeHttp(),
                FakeLog(),
                RecordingListener(),
                FakePodTransport(),
                FakeScheduler(),
            )
        assertEquals(1, heart.loadSpeedCameras(radarJson))
        assertTrue(heart.setDestination(destination.first, destination.second))
        assertTrue(heart.addStop(stopA.first, stopA.second, "A"))
        assertTrue(other.stops().isEmpty())
        assertEquals(-1, other.onLocation(fix(start)).radarLimitKmh)
    }
}
