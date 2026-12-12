package br.com.cowdash.heart.trip

import br.com.cowdash.heart.nav.distance
import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.LocationFix
import br.com.cowdash.heart.search.fixedDecimal
import kotlin.math.max
import kotlin.math.min

private const val MOVING_KMH = 3.0
private const val MOVING_STEP_MAX_MS = 10_000L
private const val POINT_MIN_METERS = 15.0
private const val POINT_MAX_GAP_MS = 5_000L
private const val SNAPSHOT_EVERY_MS = 60_000L
private const val MIN_TRIP_METERS = 500.0
private const val MS_TO_KMH = 3.6

/** Resultado de [TripRecorder.finish]: [saved] diz se a viagem vale ser guardada; [json] é o documento final. */
internal data class TripResult(
    val saved: Boolean,
    val json: String,
    val meters: Double,
    val movingSec: Long,
)

/** Resumo da gravação: metros, tempo em movimento, velocidades (km/h) e início em milissegundos desde 1970. */
internal data class TripSummaryData(
    val meters: Double,
    val movingSec: Long,
    val maxKmh: Double,
    val avgKmh: Double,
    val startedAtEpochMs: Long,
)

private class TripPoint(
    val lat: Double,
    val lon: Double,
    val altitudeM: Double,
    val kmh: Double,
    val epochMs: Long,
)

/**
 * Diário de viagem (lógica pura, sem I/O): grava quando o usuário manda, junta pontos [lat, lon, alt, km/h, t]
 * e monta o JSON no mesmo formato do Android. Salvar o arquivo é com quem chama.
 */
internal class TripRecorder(
    private val clock: HeartClock,
) {
    private val points = ArrayList<TripPoint>()
    private var recording = false
    private var startedAtEpochMs = 0L
    private var lastMoveAt = 0L
    private var lastPointAt = 0L
    private var lastSnapshotAt = 0L
    private var meters = 0.0
    private var movingMs = 0L
    private var maxKmh = 0.0

    val isRecording: Boolean get() = recording

    val metersSoFar: Double get() = meters

    /** Começa a gravar; se já grava, não faz nada (não zera). */
    fun start() {
        if (recording) return
        recording = true
        startedAtEpochMs = clock.epochMs()
        points.clear()
        meters = 0.0
        movingMs = 0L
        maxKmh = 0.0
        lastMoveAt = 0L
        lastPointAt = 0L
        lastSnapshotAt = clock.nowMs()
    }

    /** Recebe uma leitura do GPS. Devolve true quando passou 1 min desde o último pedido de gravação em disco. */
    fun onLocation(fix: LocationFix): Boolean {
        if (!recording) return false
        val now = clock.nowMs()
        val kmh = fix.speedMs * MS_TO_KMH
        if (kmh > MOVING_KMH) {
            if (lastMoveAt > 0) movingMs += min(now - lastPointAt, MOVING_STEP_MAX_MS)
            lastMoveAt = now
        }
        maxKmh = max(maxKmh, kmh)
        val last = points.lastOrNull()
        val d = if (last == null) 0.0 else distance(last.lat, last.lon, fix.lat, fix.lon)
        if (last == null || d >= POINT_MIN_METERS || now - lastPointAt >= POINT_MAX_GAP_MS) {
            points.add(TripPoint(fix.lat, fix.lon, fix.altitudeM, kmh, clock.epochMs()))
            meters += d
            lastPointAt = now
        }
        if (now - lastSnapshotAt >= SNAPSHOT_EVERY_MS) {
            lastSnapshotAt = now
            return true
        }
        return false
    }

    /** Encerra a gravação. Abaixo de 500 m descarta ([TripResult.saved] false); fora de gravação também. */
    fun finish(): TripResult {
        if (!recording) return TripResult(false, "", meters, movingMs / 1000)
        recording = false
        if (meters < MIN_TRIP_METERS) return TripResult(false, "", meters, movingMs / 1000)
        return TripResult(true, toJson(done = true), meters, movingMs / 1000)
    }

    /** Documento parcial (`terminada` false) para o app salvar de tempos em tempos. */
    fun snapshotJson(): String = toJson(done = false)

    fun summary(): TripSummaryData = TripSummaryData(meters, movingMs / 1000, maxKmh, averageKmh(), startedAtEpochMs)

    private fun averageKmh(): Double = if (movingMs > 0) meters / (movingMs / 1000.0) * MS_TO_KMH else 0.0

    private fun toJson(done: Boolean): String {
        val out = StringBuilder()
        out.append("{\"inicio\":").append(startedAtEpochMs)
        out.append(",\"metros\":").append(fixedDecimal(meters, 0))
        out.append(",\"movimento_s\":").append(movingMs / 1000)
        out.append(",\"terminada\":").append(done)
        out.append(",\"pontos\":[")
        points.forEachIndexed { i, p ->
            if (i > 0) out.append(',')
            out
                .append('[')
                .append(fixedDecimal(p.lat, 6))
                .append(',')
                .append(fixedDecimal(p.lon, 6))
                .append(',')
            out.append(if (p.altitudeM.isNaN()) "null" else fixedDecimal(p.altitudeM, 1))
            out
                .append(',')
                .append(fixedDecimal(p.kmh, 1))
                .append(',')
                .append(p.epochMs)
                .append(']')
        }
        out.append("],\"vmax_kmh\":").append(fixedDecimal(maxKmh, 1))
        out.append(",\"vmedia_kmh\":").append(fixedDecimal(averageKmh(), 1)).append('}')
        return out.toString()
    }
}
