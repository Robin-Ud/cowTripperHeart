package br.com.cowdash.heart.trip

import br.com.cowdash.heart.fakes.FakeClock
import br.com.cowdash.heart.platform.LocationFix
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TripRecorderTest {
    private val clock = FakeClock(ms = 100_000, epoch = 1_700_000_000_000)
    private val rec = TripRecorder(clock)

    private fun fix(
        lon: Double = 0.0,
        speedMs: Double = 5.0,
        alt: Double = 10.0,
    ) = LocationFix(0.0, lon, -1.0, speedMs, 5.0, alt, clock.ms)

    private fun advance(ms: Long) {
        clock.ms += ms
        clock.epoch += ms
    }

    @Test
    fun `so grava depois do start`() {
        assertFalse(rec.onLocation(fix()))
        assertEquals(
            """{"inicio":0,"metros":0,"movimento_s":0,"terminada":false,"pontos":[],"vmax_kmh":0.0,"vmedia_kmh":0.0}""",
            rec.snapshotJson(),
        )
        assertFalse(rec.isRecording)
    }

    @Test
    fun `primeiro ponto entra e ponto so a 15 m ou 5 s`() {
        rec.start()
        rec.onLocation(fix())
        advance(1000)
        rec.onLocation(fix(lon = 0.00005)) // 5,6 m e 1 s: fora
        assertEquals(1, rec.snapshotJson().split("],[").size)
        advance(1000)
        rec.onLocation(fix(lon = 0.00015)) // 16,7 m: entra
        assertEquals(2, rec.snapshotJson().split("],[").size)
        advance(5000)
        rec.onLocation(fix(lon = 0.00015)) // parado mas 5 s: entra
        assertEquals(3, rec.snapshotJson().split("],[").size)
    }

    @Test
    fun `parado nao soma movimento`() {
        rec.start()
        rec.onLocation(fix(speedMs = 0.5))
        advance(5000)
        rec.onLocation(fix(speedMs = 0.5))
        assertEquals(0, rec.summary().movingSec)
    }

    @Test
    fun `tempo em movimento e limitado a 10 s por intervalo`() {
        rec.start()
        rec.onLocation(fix())
        advance(30_000)
        rec.onLocation(fix())
        assertEquals(10, rec.summary().movingSec)
        advance(4000)
        rec.onLocation(fix())
        assertEquals(14, rec.summary().movingSec)
    }

    @Test
    fun `descarta abaixo de 500 m`() {
        rec.start()
        rec.onLocation(fix())
        rec.onLocation(fix(lon = 0.004)) // 445 m
        val r = rec.finish()
        assertFalse(r.saved)
        assertEquals("", r.json)
        assertFalse(rec.isRecording)
    }

    @Test
    fun `salva acima de 500 m e marca terminada`() {
        rec.start()
        rec.onLocation(fix())
        rec.onLocation(fix(lon = 0.005)) // 556 m
        assertTrue(rec.snapshotJson().contains("\"terminada\":false"))
        val r = rec.finish()
        assertTrue(r.saved)
        assertTrue(r.json.contains("\"terminada\":true"))
        assertTrue(r.json.contains("\"metros\":557") || r.json.contains("\"metros\":556"))
    }

    @Test
    fun `altitude NaN vira null`() {
        rec.start()
        rec.onLocation(fix(alt = Double.NaN))
        assertTrue(rec.snapshotJson().contains("0.000000,null,18.0,"))
    }

    @Test
    fun `json exato de um caso pequeno`() {
        rec.start()
        rec.onLocation(fix())
        advance(2000)
        rec.onLocation(fix(lon = 0.0002, speedMs = 0.0, alt = Double.NaN))
        val expected =
            "{\"inicio\":1700000000000,\"metros\":22,\"movimento_s\":0,\"terminada\":false," +
                "\"pontos\":[[0.000000,0.000000,10.0,18.0,1700000000000],[0.000000,0.000200,null,0.0,1700000002000]]," +
                "\"vmax_kmh\":18.0,\"vmedia_kmh\":0.0}"
        assertEquals(expected, rec.snapshotJson())
    }

    @Test
    fun `resumo traz velocidade maxima e media`() {
        rec.start()
        rec.onLocation(fix(speedMs = 10.0))
        advance(10_000)
        rec.onLocation(fix(lon = 0.001, speedMs = 5.0)) // 111 m em 10 s
        val s = rec.summary()
        assertEquals(36.0, s.maxKmh, 1e-6)
        assertEquals(10, s.movingSec)
        assertEquals(1_700_000_000_000, s.startedAtEpochMs)
        assertEquals(111.32 / 10 * 3.6, s.avgKmh, 1e-6)
    }

    @Test
    fun `snapshot pedido a cada 60 s`() {
        rec.start()
        assertFalse(rec.onLocation(fix()))
        advance(59_000)
        assertFalse(rec.onLocation(fix()))
        advance(1000)
        assertTrue(rec.onLocation(fix()))
        advance(30_000)
        assertFalse(rec.onLocation(fix()))
        advance(30_000)
        assertTrue(rec.onLocation(fix()))
    }

    @Test
    fun `start duas vezes nao zera a gravacao`() {
        rec.start()
        rec.onLocation(fix())
        rec.onLocation(fix(lon = 0.001))
        val before = rec.metersSoFar
        advance(1000)
        rec.start()
        assertEquals(before, rec.metersSoFar, 0.0)
        assertEquals(1_700_000_000_000, rec.summary().startedAtEpochMs)
    }

    @Test
    fun `depois do finish as leituras sao ignoradas`() {
        rec.start()
        rec.onLocation(fix())
        rec.onLocation(fix(lon = 0.005))
        assertTrue(rec.finish().saved)
        val before = rec.metersSoFar
        assertFalse(rec.onLocation(fix(lon = 0.01)))
        assertEquals(before, rec.metersSoFar, 0.0)
        assertFalse(rec.finish().saved)
    }
}
