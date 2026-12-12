package br.com.cowdash.heart.radar

import br.com.cowdash.heart.search.fixedDecimal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Uma base de radares já lida: vetores do mesmo tamanho. [axis] é a direção da rua (0–180) ou -1; [dir] o sentido ou -1. */
internal class CameraBase(
    val lat: DoubleArray,
    val lon: DoubleArray,
    val limit: IntArray,
    val dir: IntArray,
    val axis: IntArray,
) {
    val size: Int get() = lat.size

    companion object {
        val EMPTY = CameraBase(DoubleArray(0), DoubleArray(0), IntArray(0), IntArray(0), IntArray(0))

        /** Lê `{"r":[[lat,lon,limite,sentido,eixo?],...]}`; `null` se não for JSON válido, sem "r" ou com linha quebrada. */
        fun parse(json: String): CameraBase? {
            val root =
                try {
                    Json.parseToJsonElement(json)
                } catch (_: IllegalArgumentException) {
                    return null
                }
            val rows = (root as? JsonObject)?.get("r") as? JsonArray ?: return null
            val n = rows.size
            val la = DoubleArray(n)
            val lo = DoubleArray(n)
            val li = IntArray(n)
            val di = IntArray(n)
            val ax = IntArray(n)
            for (i in 0 until n) {
                val row = rows[i] as? JsonArray ?: return null
                if (row.size < 4) return null
                val nums = row.map { ((it as? JsonPrimitive)?.doubleOrNull) ?: return null }
                if (nums.any { !it.isFinite() }) return null
                la[i] = nums[0]
                lo[i] = nums[1]
                li[i] = nums[2].toInt()
                di[i] = nums[3].toInt()
                ax[i] = if (nums.size > 4) nums[4].toInt() else -1
            }
            return CameraBase(la, lo, li, di, ax)
        }
    }
}

/** Resultado de "não tem radar aqui": [key] é o radar marcado (`null` se nada foi marcado) e [message] o texto para o usuário. */
internal class IgnoreOutcome(
    val key: String?,
    val message: String,
)

/**
 * Radares (OpenStreetMap + ANTT) e o aviso do mais próximo à frente da moto. Só a lógica: sem desenho, sem
 * arquivo e sem relógio próprio (o tempo vem nos parâmetros). Uma instância por serviço.
 */
internal class SpeedCameras {
    private var base = CameraBase.EMPTY
    private val ignored = HashSet<String>()
    private var nearest = -1
    private var nearestDist = 0.0
    private var lastSeen = -1
    private var lastSeenAt = 0L

    /** Troca a base de uma vez. Devolve quantos radares entraram, ou -1 (e mantém a base antiga) se o texto não serve. */
    fun load(json: String): Int {
        val parsed = CameraBase.parse(json) ?: return -1
        base = parsed
        nearest = -1
        lastSeen = -1
        return parsed.size
    }

    /** Radares marcados como inexistentes (chave "lat,lon" com 5 casas). */
    fun setIgnored(keys: List<String>) {
        ignored.clear()
        ignored.addAll(keys)
    }

    /**
     * Escolhe o radar mais próximo à frente da moto. [headingDeg] negativo (rumo desconhecido) não avisa:
     * divergência do Android, que usava o rumo do mapa.
     */
    fun update(
        lat: Double,
        lon: Double,
        headingDeg: Double,
        speedMs: Double,
        nowMs: Long,
    ) {
        val b = base
        var best = -1
        // já avisando: mantém o alcance cheio (reduzir a velocidade não apaga o aviso)
        var bestD = if (nearest >= 0) RANGE_M else max(MIN_RANGE_M, min(RANGE_M, speedMs * WARN_SECONDS))
        if (headingDeg >= 0) {
            val k = cos(lat * PI / 180) * 111_320
            for (i in 0 until b.size) {
                val dy = (b.lat[i] - lat) * 110_540
                if (abs(dy) > RANGE_M) continue
                val dx = (b.lon[i] - lon) * k
                if (abs(dx) > RANGE_M) continue
                val d = hypot(dx, dy)
                if (d >= bestD) continue
                val brg = (atan2(dx, dy) * 180 / PI + 360) % 360
                if (d > MIN_AHEAD_M && angle(brg, headingDeg) > AHEAD_DEG) continue
                val dir = b.dir[i]
                if (dir >= 0 && angle(dir.toDouble(), headingDeg) > 60) continue
                // sem sentido conhecido: só vale para quem anda ao longo da rua do radar (nunca para quem cruza)
                val axis = b.axis[i]
                if (dir < 0 &&
                    axis >= 0 &&
                    min(angle(axis.toDouble(), headingDeg), angle(axis + 180.0, headingDeg)) > AXIS_DEG
                ) {
                    continue
                }
                if (ignored.isNotEmpty() && key(b.lat[i], b.lon[i]) in ignored) continue
                best = i
                bestD = d
            }
        }
        if (best >= 0) {
            lastSeen = best
            lastSeenAt = nowMs
        }
        nearest = best
        nearestDist = bestD
    }

    /** "Não tem radar aqui": marca o radar do último aviso (até 2 minutos depois de passar) e zera o aviso atual. */
    fun ignoreRecent(nowMs: Long): IgnoreOutcome {
        val i = lastSeen
        if (i < 0 || i >= base.size || nowMs - lastSeenAt > RECENT_MS) {
            return IgnoreOutcome(null, "Nenhum aviso de radar nos últimos 2 minutos.")
        }
        val k = key(base.lat[i], base.lon[i])
        ignored.add(k)
        nearest = -1
        lastSeen = -1
        return IgnoreOutcome(k, "Radar removido. Não vai mais avisar nesse ponto.")
    }

    /** Limite do radar à frente (-1 = nenhum; 0 = limite desconhecido). */
    fun aheadLimit(): Int = if (nearest < 0) -1 else base.limit[nearest]

    /** Distância, em metros, até o radar à frente (só faz sentido com [aheadLimit] diferente de -1). */
    fun aheadDistance(): Int = nearestDist.roundToInt()

    companion object {
        private const val RANGE_M = 400.0
        private const val WARN_SECONDS = 12.0
        private const val MIN_RANGE_M = 150.0
        private const val AHEAD_DEG = 40.0
        private const val MIN_AHEAD_M = 25.0
        private const val AXIS_DEG = 35.0
        private const val TOLERANCE_KMH = 3
        private const val RECENT_MS = 120_000L

        /** Acima do limite (mais a tolerância de 3 km/h)? Limite desconhecido nunca passa. */
        fun over(
            limit: Int,
            speedKmh: Double,
        ): Boolean = limit > 0 && speedKmh > limit + TOLERANCE_KMH

        private fun key(
            lat: Double,
            lon: Double,
        ): String = "${fixedDecimal(lat, 5)},${fixedDecimal(lon, 5)}"

        private fun angle(
            a: Double,
            b: Double,
        ): Double {
            val d = abs(a - b) % 360
            return if (d > 180) 360 - d else d
        }
    }
}
