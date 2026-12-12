package br.com.cowdash.heart.search

import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.LocationFix
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

/** Distância em metros entre dois pontos (plano local, boa para até algumas centenas de km). */
internal fun flatDistanceM(
    lat1: Double,
    lon1: Double,
    lat2: Double,
    lon2: Double,
): Double {
    val k = cos((lat1 + lat2) / 2 * PI / 180) * 111_320
    return hypot((lon2 - lon1) * k, (lat2 - lat1) * 110_540)
}

/**
 * Uma sugestão de lugar. [meters] é a distância até a moto, ou `null` quando não há posição (nada é inventado).
 * [isArea]: cidade, município ou estado, destino que vale mesmo longe. Sem `equals`: duas sugestões só são
 * iguais se forem a mesma instância.
 */
internal class Suggestion(
    val title: String,
    val detail: String,
    val lat: Double,
    val lon: Double,
    val meters: Double?,
    val isStreet: Boolean,
    val number: String,
    val isArea: Boolean = false,
) {
    /** "850 m" ou "12,3 km"; vazio se não há posição. */
    fun distance(): String {
        val m = meters ?: return ""
        if (m < 1000) return "${(m / 10).toInt() * 10} m"
        val tenths = (m / 100 + 0.5).toLong()
        return "${tenths / 10},${tenths % 10} km"
    }
}

/** Uma resposta da reserva (Nominatim): onde fica, como se chama e se é cidade/estado. */
internal class ReservePlace(
    val lat: Double,
    val lon: Double,
    val displayName: String,
    val isArea: Boolean,
)

/** Resultado da busca: a lista (talvez vazia) ou o motivo legível de a rede ter falhado. */
internal sealed interface SearchResult {
    class Ok(
        val items: List<Suggestion>,
    ) : SearchResult

    class Failure(
        val message: String,
    ) : SearchResult
}

/**
 * Busca de endereços (Photon, dados do OpenStreetMap, sem chave) e leitura da reserva (Nominatim).
 * Sem posição ([LocationFix] nulo) não há distância nem filtro por distância e nenhum centro é inventado.
 */
internal object PlaceSearch {
    const val PHOTON = "https://photon.komoot.io/api/?limit=8&q="
    const val NOMINATIM = "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=br"
    const val FAR_M = 300_000.0
    private const val NEAR_ENOUGH_M = 100_000.0
    private const val DUPLICATE_HOUSE_M = 80.0
    private const val VIEWBOX_DEGREES = 0.25
    private val numberAtEnd = Regex("^(.*?)[,\\s]+(?:n[º°o.]?\\s*)?(\\d{1,5})\\s*$")

    /** URL do Photon; com posição, ela puxa o resultado para perto (viés de localização). */
    fun photonUrl(
        q: String,
        near: LocationFix?,
    ): String {
        val bias =
            if (near == null) {
                ""
            } else {
                "&lat=${fixedDecimal(near.lat, 5)}&lon=${fixedDecimal(near.lon, 5)}&location_bias_scale=0.2"
            }
        return PHOTON + formUrlEncode(q) + bias + "&zoom=12"
    }

    /** URL da reserva. Com posição e [bounded], só procura num quadrado de ~0,25° (~28 km) em volta dela. */
    fun reserveUrl(
        q: String,
        near: LocationFix?,
        bounded: Boolean,
    ): String {
        var url = NOMINATIM
        if (bounded && near != null) {
            val west = (near.lon - VIEWBOX_DEGREES).coerceAtLeast(-180.0)
            val east = (near.lon + VIEWBOX_DEGREES).coerceAtMost(180.0)
            val north = (near.lat + VIEWBOX_DEGREES).coerceAtMost(90.0)
            val south = (near.lat - VIEWBOX_DEGREES).coerceAtLeast(-90.0)
            url += "&bounded=1&viewbox=${fixedDecimal(west, 5)},${fixedDecimal(north, 5)}," +
                "${fixedDecimal(east, 5)},${fixedDecimal(south, 5)}"
        }
        return "$url&q=${formUrlEncode(q)}"
    }

    /** Sugestões para o texto digitado. Consulta com menos de 3 letras não chama a rede. */
    fun search(
        fetcher: HttpFetcher,
        query: String,
        near: LocationFix?,
    ): SearchResult {
        val q = PlaceQuery.expand(query)
        if (q.length < 3) return SearchResult.Ok(emptyList())
        val first =
            when (val r = fetch(fetcher, q, near)) {
                is SearchResult.Failure -> return r
                is SearchResult.Ok -> r.items
            }
        val m = numberAtEnd.matchEntire(q)
        val street =
            m
                ?.groupValues
                ?.get(1)
                ?.trim()
                .orEmpty()
        val number = m?.groupValues?.get(2).orEmpty()
        if (m == null || street.length < 3) return SearchResult.Ok(dedupe(first))
        // 1º com o número: o mapa já tem muitos números de casa; só depois a rua, com o número marcado aproximado.
        val exact = first.filter { it.number == number }.toMutableList()
        if (exact.isEmpty()) {
            val approx = mutableListOf<Suggestion>()
            val byStreet =
                when (val r = fetch(fetcher, street, near)) {
                    is SearchResult.Failure -> return r
                    is SearchResult.Ok -> r.items
                }
            for (s in byStreet) {
                if (s.number == number) {
                    exact += s
                } else if (s.isStreet) {
                    approx +=
                        Suggestion(
                            "${s.title}, $number",
                            "número aproximado · ${s.detail}",
                            s.lat,
                            s.lon,
                            s.meters,
                            false,
                            number,
                        )
                }
            }
            exact += dedupe(approx)
        }
        return SearchResult.Ok(dedupe(exact.ifEmpty { first }))
    }

    private fun fetch(
        fetcher: HttpFetcher,
        q: String,
        near: LocationFix?,
    ): SearchResult {
        val res = fetcher.get(photonUrl(q, near), HTTP_TIMEOUT_MS)
        val body = res.body ?: return SearchResult.Failure(res.error ?: "sem resposta da busca")
        val parsed = parse(body, near)
        return SearchResult.Ok(if (near == null) parsed else dropFar(parsed))
    }

    /** Com algum resultado a menos de 100 km, some o que está a mais de 300 km (outro estado). */
    fun dropFar(items: List<Suggestion>): List<Suggestion> {
        if (items.none { (it.meters ?: Double.MAX_VALUE) < NEAR_ENOUGH_M }) return items
        return items.filter { (it.meters ?: 0.0) <= FAR_M }
    }

    /** A mesma rua vem em vários pedaços: fica só o mais perto de cada nome+bairro, sem mudar a ordem. */
    fun dedupe(items: List<Suggestion>): List<Suggestion> {
        val out = mutableListOf<Suggestion>()
        val seen = mutableMapOf<String, Int>() // posição em out, ou -1 se era gêmea
        val houses = mutableListOf<Suggestion>()
        for (s in items) {
            val key = fold(s.title) + "|" + fold(s.detail)
            val at = seen[key]
            if (at != null) {
                val old = out.getOrNull(at)
                val sm = s.meters
                val om = old?.meters
                if (old != null && sm != null && (om == null || sm < om)) {
                    val h = houses.indexOfFirst { it === old }
                    if (h >= 0) houses[h] = s
                    out[at] = s
                }
                continue
            }
            // Censo e mapa davam a mesma casa duas vezes: mesmo título, com número, a menos de 80 m.
            var twin = false
            if (s.number.isNotEmpty()) {
                twin =
                    houses.any {
                        fold(it.title) == fold(s.title) &&
                            flatDistanceM(it.lat, it.lon, s.lat, s.lon) < DUPLICATE_HOUSE_M
                    }
                if (!twin) houses += s
            }
            seen[key] = if (twin) -1 else out.size
            if (!twin) out += s
        }
        return out
    }

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject

    private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject.number(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }

    private fun parseRoot(json: String): JsonElement? =
        try {
            Json.parseToJsonElement(json)
        } catch (_: IllegalArgumentException) {
            null
        }

    /** Lê a resposta do Photon; só Brasil. Resposta quebrada, truncada ou de outro formato dá lista vazia. */
    fun parse(
        json: String,
        near: LocationFix?,
    ): List<Suggestion> {
        val features = parseRoot(json).obj()?.get("features") as? JsonArray ?: return emptyList()
        return features.mapNotNull { suggestionOf(it.obj(), near) }
    }

    private fun suggestionOf(
        feature: JsonObject?,
        near: LocationFix?,
    ): Suggestion? {
        if (feature == null) return null
        val props = feature["properties"].obj() ?: return null
        val coords = feature["geometry"].obj()?.get("coordinates") as? JsonArray ?: return null
        val lon = (coords.getOrNull(0) as? JsonPrimitive)?.doubleOrNull
        val lat = (coords.getOrNull(1) as? JsonPrimitive)?.doubleOrNull
        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val country = props.text("countrycode")
        if (country.isNotEmpty() && !country.equals("BR", ignoreCase = true)) return null
        val street = props.text("street")
        val number = props.text("housenumber")
        val name = props.text("name")
        val streetAndNumber = street + (if (number.isEmpty()) "" else ", $number")
        val title = name.ifEmpty { streetAndNumber }
        if (title.isBlank()) return null
        val parts = mutableListOf<String>()
        if (name.isNotEmpty() && street.isNotEmpty()) parts += streetAndNumber
        for (k in listOf("district", "locality", "city", "state")) {
            val v = props.text(k)
            if (v.isNotEmpty() && v !in parts && v != title) parts += v
            if (parts.size >= 3) break
        }
        val key = props.text("osm_key")
        return Suggestion(
            title = title,
            detail = parts.joinToString(", "),
            lat = lat,
            lon = lon,
            meters = near?.let { flatDistanceM(it.lat, it.lon, lat, lon) },
            isStreet = key == "highway" && name.isNotEmpty(),
            number = number,
            isArea = isArea(key, props.text("osm_value")),
        )
    }

    /** Lê a resposta do Nominatim (lista de lugares). Entrada quebrada ou fora da faixa é descartada. */
    fun parseReserve(json: String): List<ReservePlace> {
        val list = parseRoot(json) as? JsonArray ?: return emptyList()
        return list.mapNotNull { item ->
            val o = item.obj() ?: return@mapNotNull null
            val lat = o.number("lat")
            val lon = o.number("lon")
            if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                null
            } else {
                ReservePlace(lat, lon, o.text("display_name"), isArea(o.text("class"), o.text("type")))
            }
        }
    }

    /**
     * Cidade, vila, município ou estado? Photon manda osm_key/osm_value; Nominatim, class/type
     * (cidade costuma vir como boundary/administrative).
     */
    fun isArea(
        key: String,
        value: String,
    ): Boolean =
        when (key) {
            "boundary" -> value == "administrative"
            "place" -> value in setOf("city", "town", "village", "municipality", "state")
            else -> false
        }
}
