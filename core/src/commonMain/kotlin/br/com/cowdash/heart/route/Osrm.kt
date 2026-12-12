package br.com.cowdash.heart.route

import br.com.cowdash.heart.search.fixedDecimal
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.round

/** O que o OSRM respondeu: a rota pronta, ou o motivo legível de não servir. */
internal sealed interface OsrmReply {
    class Ok(
        val route: Route,
    ) : OsrmReply

    class Failed(
        val reason: String,
    ) : OsrmReply
}

/** Pedido e leitura do OSRM público (`router.project-osrm.org`). */
internal object Osrm {
    private const val BASE = "https://router.project-osrm.org/route/v1/driving/"
    private const val OPTIONS = "overview=full&geometries=geojson&steps=true"
    private const val BEARING_TOLERANCE_DEG = 60
    private const val NO_EXIT = 255

    /** URL do pedido sem paradas; ver a sobrecarga com [stops]. */
    fun buildUrl(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        bearingDeg: Double?,
    ): String = buildUrl(fromLat, fromLon, toLat, toLon, bearingDeg, emptyList())

    /**
     * URL do pedido, de [fromLat], [fromLon] a [toLat], [toLon] (o OSRM pede longitude primeiro), passando por
     * [stops] (lat, lon, na ordem): `origem;parada1;...;destino`. Com [bearingDeg] (rumo da moto, qualquer ângulo
     * ≥ 0, guardado em 0–359) acrescenta `&bearings=<rumo>,60` e um `;` vazio por ponto depois do primeiro, para o
     * OSRM só encaixar a moto na pista do sentido em que ela anda (bug T-0002: mandava "retorno"). `null`,
     * negativo ou não finito = sem rumo.
     */
    fun buildUrl(
        fromLat: Double,
        fromLon: Double,
        toLat: Double,
        toLon: Double,
        bearingDeg: Double?,
        stops: List<Pair<Double, Double>>,
    ): String {
        val all = listOf(fromLat to fromLon) + stops + listOf(toLat to toLon)
        val points = all.joinToString(";") { "${fixedDecimal(it.second, 6)},${fixedDecimal(it.first, 6)}" }
        val base = "$BASE$points?$OPTIONS"
        if (bearingDeg == null || !bearingDeg.isFinite() || bearingDeg < 0) return base
        val heading = round(bearingDeg).toLong() % 360
        // uma entrada por ponto: só a primeira tem rumo, as outras ficam vazias
        return "$base&bearings=$heading,$BEARING_TOLERANCE_DEG${";".repeat(all.size - 1)}"
    }

    private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun JsonObject.finite(key: String): Double =
        (this[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 } ?: 0.0

    private fun JsonElement.pointOrNull(): Pair<Double, Double>? {
        val a = this as? JsonArray ?: return null
        val lon = (a.getOrNull(0) as? JsonPrimitive)?.doubleOrNull
        val lat = (a.getOrNull(1) as? JsonPrimitive)?.doubleOrNull
        return if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
    }

    /** Lê a resposta do OSRM. Código diferente de "Ok", sem geometria, truncada ou lixo: [OsrmReply.Failed]. */
    fun parse(json: String): OsrmReply {
        val root =
            try {
                Json.parseToJsonElement(json) as? JsonObject
            } catch (_: IllegalArgumentException) {
                null
            } ?: return OsrmReply.Failed("resposta do OSRM ilegível")
        val code = root["code"]?.let { (it as? JsonPrimitive)?.contentOrNull } ?: "Ok"
        if (code != "Ok") return OsrmReply.Failed("OSRM respondeu $code")
        val r0 = (root["routes"] as? JsonArray)?.firstOrNull() as? JsonObject
        val points =
            ((r0?.get("geometry") as? JsonObject)?.get("coordinates") as? JsonArray)
                ?.mapNotNull { it.pointOrNull() }
                .orEmpty()
        if (r0 == null || points.size < 2) return OsrmReply.Failed("OSRM sem geometria da rota")
        val steps = mutableListOf<RouteStep>()
        val legs = r0["legs"] as? JsonArray ?: JsonArray(emptyList())
        for ((l, leg) in legs.withIndex()) {
            val legSteps = (leg as? JsonObject)?.get("steps") as? JsonArray ?: continue
            for ((i, st) in legSteps.withIndex()) {
                val step = stepOf(st as? JsonObject) ?: continue
                // a "partida" de cada trecho depois de uma parada não é manobra de verdade
                if (l > 0 && i == 0 && step.type == "depart") continue
                steps += step
            }
        }
        val route =
            Route(
                lats = DoubleArray(points.size) { points[it].first },
                lons = DoubleArray(points.size) { points[it].second },
                steps = steps,
                durationS = r0.finite("duration"),
                distanceM = r0.finite("distance"),
            )
        return OsrmReply.Ok(route)
    }

    private fun stepOf(step: JsonObject?): RouteStep? {
        val man = step?.get("maneuver") as? JsonObject ?: return null
        val at = man["location"]?.pointOrNull() ?: return null
        val exit = (man["exit"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 0..NO_EXIT } ?: NO_EXIT
        return RouteStep(
            type = man.text("type"),
            modifier = man.text("modifier"),
            exit = exit,
            name = step.text("name").ifEmpty { step.text("ref") },
            lat = at.first,
            lon = at.second,
        )
    }
}
