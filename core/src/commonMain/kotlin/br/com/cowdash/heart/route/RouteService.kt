package br.com.cowdash.heart.route

import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.LocationFix
import br.com.cowdash.heart.search.HTTP_TIMEOUT_MS

/** Resultado de calcular a rota: a rota, ou o motivo legível de não ter dado. */
internal sealed interface RouteResult {
    class Success(
        val route: Route,
    ) : RouteResult

    class Failure(
        val message: String,
    ) : RouteResult
}

/** Cálculo da rota até o destino pelo OSRM. Sem estado: cada chamada é independente. */
internal object RouteService {
    /**
     * Rota da posição [from] até ([toLat], [toLon]). Pede primeiro com o rumo da moto (o OSRM encaixava a moto
     * na pista do sentido oposto e mandava "retorno": bug T-0002); se a chamada falhar ou a resposta não servir
     * (rumo apertado demais, começo de rua sem saída), repete sem o rumo. Sem rumo (`bearingDeg < 0`) vai direto
     * sem. [stops] (lat, lon, na ordem) são as paradas entre a posição e o destino. Nunca lança: o erro volta em [RouteResult.Failure].
     */
    fun compute(
        fetcher: HttpFetcher,
        from: LocationFix,
        toLat: Double,
        toLon: Double,
        stops: List<Pair<Double, Double>> = emptyList(),
    ): RouteResult {
        if (!toLat.isFinite() || !toLon.isFinite() || toLat !in -90.0..90.0 || toLon !in -180.0..180.0) {
            return RouteResult.Failure("Destino com coordenadas inválidas.")
        }
        if (from.bearingDeg >= 0 && from.bearingDeg.isFinite()) {
            val withHeading = request(fetcher, Osrm.buildUrl(from.lat, from.lon, toLat, toLon, from.bearingDeg, stops))
            if (withHeading is RouteResult.Success) return withHeading
        }
        return request(fetcher, Osrm.buildUrl(from.lat, from.lon, toLat, toLon, null, stops))
    }

    private fun request(
        fetcher: HttpFetcher,
        url: String,
    ): RouteResult {
        val res = fetcher.get(url, HTTP_TIMEOUT_MS)
        val body =
            res.body ?: return RouteResult.Failure("Sem internet para traçar a rota (${res.error ?: "sem resposta"}).")
        return when (val reply = Osrm.parse(body)) {
            is OsrmReply.Ok -> RouteResult.Success(reply.route)
            is OsrmReply.Failed -> RouteResult.Failure("Não consegui traçar a rota: ${reply.reason}.")
        }
    }
}
