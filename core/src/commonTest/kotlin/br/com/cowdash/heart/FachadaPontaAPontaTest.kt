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

/**
 * A prova do beta sem moto: um painel falso em memória + uma rota gravada do OSRM + o GPS andando pela linha.
 * Passa se as setas chegam em sequência, as distâncias diminuem e o fim da navegação é enviado.
 */
class FachadaPontaAPontaTest {
    private val transport = FakeTransport()
    private val clock = FakeClock()
    private val http = FakeHttp().apply { on("https://router.project-osrm.org/route/v1/driving/", OSRM_CURTA) }
    private val listener = RecordingListener()
    private val heart =
        CowHeart(transport, FakeCrypto(), clock, http, FakeLog(), listener, FakePodTransport(), FakeScheduler())

    // OSRM_CURTA: sai de (-22.9, -43.2) e termina em (-22.8985, -43.1975).
    private val line =
        listOf(
            -22.9 to -43.2,
            -22.9 to -43.1995,
            -22.8995 to -43.199,
            -22.899 to -43.1985,
            -22.899 to -43.198,
            -22.8985 to -43.1975,
        )

    private fun fix(
        lat: Double,
        lon: Double,
    ) = LocationFix(
        lat,
        lon,
        bearingDeg = 90.0,
        speedMs = 10.0,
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

    /** Os TLVs (sem o cabeçalho) de cada quadro enviado depois do índice [from]. */
    private fun sentTlvs(from: Int = 0): List<List<Tlv>> = transport.sent.drop(from).map { DashFrame.parse(it).drop(1) }

    private fun isNavStart(t: List<Tlv>) = t.size == 1 && t[0].group == 5 && t[0].id == 86 && t[0].firstByte() == 0x55

    private fun isNavEnd(t: List<Tlv>) = t.size == 1 && t[0].group == 5 && t[0].id == 86 && t[0].firstByte() == 0xAA

    private fun isNavInactive(t: List<Tlv>) = t.size == 1 && t[0].group == 6 && t[0].id == 5 && t[0].firstByte() == 0xAA

    private fun isNavStep(t: List<Tlv>) = t.any { it.group == 5 && it.id == 2 }

    private fun metersLeft(t: List<Tlv>): Int {
        val value = t.first { it.group == 5 && it.id == 9 }.data
        val unit = t.first { it.group == 5 && it.id == 70 }.firstByte()
        val raw = ((value[0].toInt() and 0xFF) shl 8) or (value[1].toInt() and 0xFF)
        return if (unit == 16) raw * 100 else raw
    }

    private fun routeTo(
        lat: Double,
        lon: Double,
    ) {
        assertTrue(heart.setDestination(lat, lon))
        val first = fix(line[0].first, line[0].second)
        val outcome = heart.onLocation(first)
        assertTrue(outcome.needsRoute, "sem rota ainda: tem de pedir o cálculo")
        val request = assertNotNull(heart.beginRouteRequest(first))
        val response = heart.computeRoute(request)
        assertNull(response.error)
        assertTrue(heart.deliverRoute(response))
    }

    // comportamento atual; não mudar sem testar na moto (sequência igual à do iPhone validado: início, setas, fim)
    @Test
    fun `da partida a chegada o painel recebe inicio setas e fim`() {
        authenticate()
        val before = transport.sent.size
        routeTo(-22.8985, -43.1975)

        // anda pela linha em passos de ~1/4 de trecho, um GPS por segundo
        val walk = ArrayList<Pair<Double, Double>>()
        for (i in 0 until line.size - 1) {
            for (k in 0 until 4) {
                val t = k / 4.0
                walk.add(
                    (line[i].first + (line[i + 1].first - line[i].first) * t) to
                        (line[i].second + (line[i + 1].second - line[i].second) * t),
                )
            }
        }
        var arrivedAt = -1
        for ((i, p) in walk.withIndex()) {
            clock.ms += 1000
            val outcome = heart.onLocation(fix(p.first, p.second))
            assertFalse(outcome.needsRoute, "na linha não pede outra rota")
            if (outcome.arrived) {
                arrivedAt = i
                break
            }
            heart.tick()
        }
        // chega dentro dos 40 m do destino, ou seja, só nos últimos pontos da caminhada
        assertTrue(arrivedAt >= walk.size - 3, "chegou cedo demais: ponto $arrivedAt de ${walk.size}")
        assertEquals(1, listener.arrived)

        val sent = sentTlvs(before)
        // 1. o início da navegação sai uma vez, antes da primeira seta
        val starts = sent.indices.filter { isNavStart(sent[it]) }
        assertEquals(1, starts.size)
        assertTrue(sent.indexOfFirst { isNavStep(it) } > starts[0])
        // 2. as distâncias até o destino nunca aumentam e terminam perto de zero
        val lefts = sent.filter { isNavStep(it) }.map { metersLeft(it) }
        assertTrue(lefts.size >= walk.size, "uma seta por segundo")
        assertEquals(lefts.sortedDescending(), lefts, "a distância restante só diminui")
        assertTrue(lefts.first() > 250, "começa perto do total da rota")
        assertTrue(lefts.last() < 100, "termina perto do destino")
        // 3. o fim da navegação é o que fecha o painel: fim, depois inativa, nesta ordem e por último
        assertTrue(isNavEnd(sent[sent.size - 2]))
        assertTrue(isNavInactive(sent.last()))
        // 4. sem vídeo a marca de projeção nunca liga (06 05 = 55) e não existe "navegação ativa"
        assertTrue(sent.none { f -> f.any { it.group == 6 && it.id == 5 && it.firstByte() == 0x55 } })
    }

    @Test
    fun `o app e avisado de cada passo novo e da chegada`() {
        authenticate()
        routeTo(-22.8985, -43.1975)
        for ((lat, lon) in line.dropLast(1)) heart.onLocation(fix(lat, lon))
        assertTrue(listener.steps.isNotEmpty())
        assertEquals(listener.steps.distinct(), listener.steps, "só avisa quando o passo muda")
        val origem = listener.steps.first()
        assertTrue(origem.metersLeft in 250..400, "a geometria da fixture tem ~327 m: ${origem.metersLeft}")
        assertEquals(255, listener.steps.first { it.maneuver != 49 && it.maneuver != 10 }.roundaboutExit)
    }

    @Test
    fun `sem autenticar nada de navegacao sai e depois de autenticar comeca do inicio`() {
        heart.connect("RE_Painel", "Moto")
        val afterOpening = transport.sent.size
        routeTo(-22.8985, -43.1975)
        heart.onLocation(fix(-22.9, -43.2))
        heart.tick()
        assertEquals(afterOpening, transport.sent.size, "painel ainda não autenticou: nada de seta")

        panelSays(Tlv(7, 2, ByteArray(16) { (it + 1).toByte() }), Tlv(7, 3, byteArrayOf(1, 0, 1)))
        panelSays(Tlv.ofByte(7, 1, 1))
        val sent = sentTlvs(afterOpening)
        assertTrue(sent.any { isNavStart(it) }, "ao autenticar começa pelo início da navegação")
        assertTrue(sent.any { isNavStep(it) })
    }

    @Test
    fun `tick reenvia a seta atual a cada segundo`() {
        authenticate()
        routeTo(-22.8985, -43.1975)
        heart.onLocation(fix(-22.9, -43.2))
        val count = transport.sent.size
        heart.tick()
        heart.tick()
        assertEquals(count + 2, transport.sent.size)
    }

    @Test
    fun `parar a navegacao manda o fim ao painel e esquece o destino`() {
        authenticate()
        routeTo(-22.8985, -43.1975)
        heart.onLocation(fix(-22.9, -43.2))
        val before = transport.sent.size
        heart.stopNavigation()
        val sent = sentTlvs(before)
        assertTrue(isNavEnd(sent[0]))
        assertTrue(isNavInactive(sent[1]))
        assertNull(heart.beginRouteRequest(fix(-22.9, -43.2)), "sem destino não há pedido de rota")
        // parar de novo não manda nada
        val again = transport.sent.size
        heart.stopNavigation()
        assertEquals(again, transport.sent.size)
    }

    // lição da fila do Pod: retorno velho não pode alterar o estado
    @Test
    fun `resposta de um pedido velho e ignorada`() {
        authenticate()
        heart.setDestination(-22.8985, -43.1975)
        val first = assertNotNull(heart.beginRouteRequest(fix(-22.9, -43.2)))
        val old = heart.computeRoute(first)
        val second = assertNotNull(heart.beginRouteRequest(fix(-22.9, -43.2)))
        assertFalse(heart.deliverRoute(old), "o pedido ${first.id} ficou velho")
        assertTrue(heart.deliverRoute(heart.computeRoute(second)))
    }

    @Test
    fun `trocar o destino invalida a rota que ainda estava calculando`() {
        authenticate()
        heart.setDestination(-22.8985, -43.1975)
        val request = assertNotNull(heart.beginRouteRequest(fix(-22.9, -43.2)))
        val response = heart.computeRoute(request)
        heart.setDestination(-22.95, -43.25)
        assertFalse(heart.deliverRoute(response))
    }

    @Test
    fun `falha da rede na rota volta como erro e nao lanca`() {
        authenticate()
        val off = FakeHttp().apply { fail("https://router.project-osrm.org/", "sem internet") }
        val offline =
            CowHeart(
                transport,
                FakeCrypto(),
                clock,
                off,
                FakeLog(),
                RecordingListener(),
                FakePodTransport(),
                FakeScheduler(),
            )
        offline.setDestination(-22.8985, -43.1975)
        val request = assertNotNull(offline.beginRouteRequest(fix(-22.9, -43.2)))
        val response = offline.computeRoute(request)
        assertNotNull(response.error)
        assertFalse(offline.deliverRoute(response))
    }

    @Test
    fun `destino invalido e recusado`() {
        assertFalse(heart.setDestination(Double.NaN, 0.0))
        assertFalse(heart.setDestination(91.0, 0.0))
        assertFalse(heart.setDestination(0.0, 181.0))
        assertNull(heart.beginRouteRequest(fix(-22.9, -43.2)))
    }

    @Test
    fun `desconectar e reconectar recomeca a navegacao no painel`() {
        authenticate()
        routeTo(-22.8985, -43.1975)
        heart.onLocation(fix(-22.9, -43.2))
        heart.disconnect()
        val before = transport.sent.size
        heart.onLocation(fix(-22.9, -43.2))
        assertEquals(before, transport.sent.size, "desconectado: nada sai")
        authenticate()
        val sent = sentTlvs(before)
        assertTrue(sent.any { isNavStart(it) })
    }
}
