package br.com.cowdash.heart.search

import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.HttpResult
import br.com.cowdash.heart.platform.LocationFix

/** Guarda o timeout pedido em cada chamada e repassa ao [inner]. */
internal class TimeoutLog(
    private val inner: HttpFetcher,
) : HttpFetcher {
    val timeouts = mutableListOf<Int>()

    override fun get(
        url: String,
        timeoutMs: Int,
    ): HttpResult {
        timeouts.add(timeoutMs)
        return inner.get(url, timeoutMs)
    }
}

/** Posição de teste: o centro da cidade do Rio, com GPS sem rumo. */
internal fun fixAt(
    lat: Double = -22.90,
    lon: Double = -43.20,
) = LocationFix(lat, lon, -1.0, 0.0, 5.0, Double.NaN, 0)

internal const val PHOTON_VAZIO = """{"features":[]}"""

internal fun photonCom(
    lat: Double,
    lon: Double,
    nome: String,
    cidade: String = "Rio de Janeiro",
) = """{"features":[{"geometry":{"coordinates":[$lon,$lat]},""" +
    """"properties":{"name":"$nome","countrycode":"BR","city":"$cidade"}}]}"""

internal fun nominatimCom(
    lat: Double,
    lon: Double,
    nome: String,
) = """[{"lat":"$lat","lon":"$lon","display_name":"$nome"}]"""

internal const val PHOTON_URL = "https://photon.komoot.io/"
internal const val NOMINATIM_URL = "https://nominatim.openstreetmap.org/"
internal const val NOMINATIM_PERTO = NOMINATIM_URL + "search?format=json&limit=1&countrycodes=br&bounded=1"
