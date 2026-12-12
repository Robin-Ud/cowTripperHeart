package br.com.cowdash.heart.search

import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.LocationFix
import kotlin.math.round

/** Resultado de achar o destino em texto: o ponto, ou a explicação legível para mostrar na tela. */
internal sealed interface FindResult {
    class Found(
        val lat: Double,
        val lon: Double,
        val name: String,
    ) : FindResult

    class Problem(
        val text: String,
    ) : FindResult
}

/**
 * Destino em texto (nome, endereço ou coordenadas coladas): Photon primeiro, Nominatim de reserva.
 * Uma instância por serviço; o [limiter] espaça as consultas à reserva entre todas as buscas.
 */
internal class PlaceFinder(
    private val fetcher: HttpFetcher,
    private val limiter: ReserveLimiter,
) {
    /**
     * [near] é o centro da busca (GPS ou a última posição gravada; `null` sem nenhuma) e [fresh] diz se é o GPS
     * de agora. Coordenadas coladas no texto valem direto, sem rede.
     */
    fun find(
        text: String,
        near: LocationFix?,
        fresh: Boolean,
    ): FindResult {
        PlaceQuery.parseCoords(text)?.let {
            return FindResult.Found(it.lat, it.lon, "${fixedDecimal(it.lat, 5)},${fixedDecimal(it.lon, 5)}")
        }
        // normaliza uma vez: o mesmo texto vai para o Photon e para a reserva
        val cleaned = PlaceQuery.cleanQuery(text)
        val q = PlaceQuery.expand(cleaned)
        PlaceQuery.queryProblem(cleaned, q)?.let { return FindResult.Problem(it) }
        val wantsNear = PlaceQuery.nearIntent(cleaned)
        if (wantsNear && near == null) {
            return FindResult.Problem(
                "Ainda sem posição do GPS para saber o que é perto. Espere o sinal ou digite também a cidade.",
            )
        }
        // posição gravada pode ser de outra cidade: "perto" só vale com o GPS de agora
        if (wantsNear && !fresh) {
            return FindResult.Problem(
                "O GPS ainda não fixou e a última posição pode ser de outra cidade. " +
                    "Espere o sinal ou digite também a cidade.",
            )
        }
        var found =
            when (val r = PlaceSearch.search(fetcher, q, near)) {
                is SearchResult.Failure -> return noConnection(r.message)
                is SearchResult.Ok -> r.items
            }
        if (wantsNear) found = found.filter { (it.meters ?: Double.MAX_VALUE) <= NEAR_M }
        val place: Reserved = pick(found, q) ?: reservePlace(q, near, wantsNear) ?: return notFound(q, wantsNear)
        return when (place) {
            is Reserved.Failed -> noConnection(place.message)
            is Reserved.Hit ->
                farCheck(q, near, fresh, wantsNear, place) ?: FindResult.Found(place.lat, place.lon, place.name)
        }
    }

    private sealed interface Reserved {
        class Hit(
            val lat: Double,
            val lon: Double,
            val name: String,
            val isArea: Boolean,
        ) : Reserved

        class Failed(
            val message: String,
        ) : Reserved
    }

    /** Com cidade digitada, o 1º do mapa que for dela; senão o 1º. */
    private fun pick(
        found: List<Suggestion>,
        q: String,
    ): Reserved.Hit? {
        val s = found.firstOrNull { PlaceQuery.localityMatches(q, it.title + ", " + it.detail) } ?: found.firstOrNull()
        return s?.let {
            Reserved.Hit(it.lat, it.lon, if (it.detail.isEmpty()) it.title else "${it.title}, ${it.detail}", it.isArea)
        }
    }

    /** `null` quando a reserva não achou nada; [Reserved.Failed] quando a rede falhou. */
    private fun reservePlace(
        q: String,
        near: LocationFix?,
        wantsNear: Boolean,
    ): Reserved? {
        val local = if (near != null) reserve(q, near, bounded = true) else null
        if (local is Reserved.Failed) return local
        if (local is Reserved.Hit && PlaceQuery.localityMatches(q, local.name)) return local
        if (wantsNear && near != null) return null // pediu perto: a consulta larga só traria o que está longe
        return reserve(q, near, bounded = false)
    }

    private fun reserve(
        q: String,
        near: LocationFix?,
        bounded: Boolean,
    ): Reserved? {
        limiter.waitTurn()
        val res = fetcher.get(PlaceSearch.reserveUrl(q, near, bounded), HTTP_TIMEOUT_MS)
        val body = res.body ?: return Reserved.Failed(res.error ?: "sem resposta da reserva")
        val first = PlaceSearch.parseReserve(body).firstOrNull() ?: return null
        return Reserved.Hit(first.lat, first.lon, first.displayName.ifEmpty { q }, first.isArea)
    }

    /** Só achou longe e a consulta não diz onde: em vez de levar até lá, pede a cidade. */
    private fun farCheck(
        q: String,
        near: LocationFix?,
        fresh: Boolean,
        wantsNear: Boolean,
        hit: Reserved.Hit,
    ): FindResult? {
        if (near == null || wantsNear || hit.isArea || PlaceQuery.reserveAcceptsFar(q)) return null
        val m = flatDistanceM(near.lat, near.lon, hit.lat, hit.lon)
        if (m <= PlaceSearch.FAR_M) return null
        val km = thousands(round(m / 1000).toLong())
        val where = if (fresh) "daqui" else "da última posição do GPS"
        return FindResult.Problem(
            "Achei \"$q\" só longe $where: ${PlaceQuery.shortPlace(hit.name)}, a $km km. " +
                "Se é lá mesmo, digite também a cidade depois de uma vírgula.",
        )
    }

    private fun notFound(
        q: String,
        wantsNear: Boolean,
    ): FindResult =
        FindResult.Problem(
            if (wantsNear) {
                "Não achei \"$q\" perto daqui. Tente com o nome do lugar e a cidade."
            } else {
                "Não achei \"$q\". Tente com rua e número, ou com bairro e cidade."
            },
        )

    private fun noConnection(detail: String): FindResult =
        FindResult.Problem("Sem internet para buscar o endereço ($detail). Tente de novo.")

    private companion object {
        const val NEAR_M = 30_000.0

        /** 1234 vira "1.234" (ponto de milhar do português, sem depender do idioma do aparelho). */
        fun thousands(n: Long): String {
            val digits = n.toString()
            val sb = StringBuilder()
            for ((i, c) in digits.withIndex()) {
                if (i > 0 && (digits.length - i) % 3 == 0) sb.append('.')
                sb.append(c)
            }
            return sb.toString()
        }
    }
}
