package br.com.cowdash.heart.poi

import br.com.cowdash.heart.nav.distance
import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.LocationFix
import br.com.cowdash.heart.search.HTTP_TIMEOUT_MS
import br.com.cowdash.heart.search.ReserveLimiter
import br.com.cowdash.heart.search.fixedDecimal
import br.com.cowdash.heart.search.formUrlEncode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Um achado do mapa, ainda sem rótulo: [meters] é a distância até a moto. */
internal class PoiCandidate(
    val lat: Double,
    val lon: Double,
    val name: String,
    val meters: Double,
)

/** Lugar pronto para o painel: o ponto e o [label] (até 19 caracteres, "Nome 1.2km"). */
internal class PoiPlaceData(
    val lat: Double,
    val lon: Double,
    val label: String,
)

/** Resultado da busca de pontos próximos: a lista (talvez vazia) ou o motivo legível do problema. */
internal sealed interface PoiFindResult {
    class Found(
        val places: List<PoiPlaceData>,
    ) : PoiFindResult

    class Problem(
        val text: String,
    ) : PoiFindResult
}

/**
 * Pontos próximos pedidos pelo menu do painel, no Nominatim. Tipos: 10 posto, 11 restaurante, 12 Royal Enfield,
 * 13 estacionamento. Favoritos e recentes (20 e 30) ficam com o app.
 */
internal object PoiSearch {
    const val MAX = 5
    private const val BASE =
        "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=40&bounded=1&countrycodes=br"
    private const val LABEL_ROOM = 18

    /** URL da busca do [type] num quadrado de ±[span] graus em volta do ponto; `null` para tipo desconhecido. */
    fun buildUrl(
        type: Int,
        lat: Double,
        lon: Double,
        span: Double,
    ): String? {
        val param =
            when (type) {
                10 -> "amenity=fuel"
                11 -> "amenity=restaurant"
                12 -> "q=" + formUrlEncode("Royal Enfield")
                13 -> "amenity=parking"
                else -> return null
            }
        val box =
            listOf(lon - span, lat + span, lon + span, lat - span).joinToString(",") { fixedDecimal(it, 5) }
        return "$BASE&$param&viewbox=$box"
    }

    /** Quadrados crescentes: a busca para quando acha 5 (os mais próximos de verdade). */
    fun spansFor(type: Int): List<Double> = if (type == 12) listOf(0.6, 2.5) else listOf(0.015, 0.035, 0.08)

    /** Lê a resposta do Nominatim; itens sem lat/lon são ignorados e resposta quebrada dá lista vazia. */
    fun parse(
        json: String,
        type: Int,
        lat: Double,
        lon: Double,
    ): List<PoiCandidate> {
        val items =
            try {
                Json.parseToJsonElement(json) as? JsonArray
            } catch (_: IllegalArgumentException) {
                null
            } ?: return emptyList()
        val fallback =
            when (type) {
                10 -> "Posto"
                13 -> "Estacionamento"
                else -> "Sem nome"
            }
        return items.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            val la = number(o, "lat")
            val lo = number(o, "lon")
            if (la == null || lo == null) return@mapNotNull null
            val name = (o["name"] as? JsonPrimitive)?.contentOrNull.orEmpty().ifEmpty { fallback }
            PoiCandidate(la, lo, name, distance(lat, lon, la, lo))
        }
    }

    private fun number(
        o: JsonObject,
        key: String,
    ): Double? = (o[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }

    /** Os [max] mais próximos, do mais perto para o mais longe. */
    fun top(
        candidates: List<PoiCandidate>,
        max: Int = MAX,
    ): List<PoiCandidate> = candidates.sortedBy { it.meters }.take(max)

    /** "Nome 1.2km" em até 19 caracteres, como o painel mostra. */
    fun label(
        name: String,
        meters: Double,
    ): String {
        val d = if (meters < 1000) "${(meters / 10).toInt() * 10}m" else "${fixedDecimal(meters / 1000, 1)}km"
        var n = name.trim()
        val room = (LABEL_ROOM - d.length).coerceAtLeast(0)
        if (n.length > room) n = n.take(room).trim()
        return "$n $d"
    }

    /**
     * Procura o [type] perto de [near], tentando os quadrados em ordem e parando quando acha 5. O [limiter] espaça
     * as consultas (política de 1 pedido por segundo do Nominatim). Tipo desconhecido dá lista vazia.
     */
    fun find(
        fetcher: HttpFetcher,
        limiter: ReserveLimiter,
        type: Int,
        near: LocationFix?,
    ): PoiFindResult {
        if (near == null) return PoiFindResult.Problem("Sem GPS para procurar por perto.")
        var found = emptyList<PoiCandidate>()
        for (span in spansFor(type)) {
            val url = buildUrl(type, near.lat, near.lon, span) ?: return PoiFindResult.Found(emptyList())
            limiter.waitTurn()
            val res = fetcher.get(url, HTTP_TIMEOUT_MS)
            val body =
                res.body
                    ?: return PoiFindResult.Problem(
                        "Sem internet para buscar pontos próximos (${res.error ?: "sem resposta"}). Tente de novo.",
                    )
            found = parse(body, type, near.lat, near.lon)
            if (found.size >= MAX) break
        }
        return PoiFindResult.Found(top(found).map { PoiPlaceData(it.lat, it.lon, label(it.name, it.meters)) })
    }
}
