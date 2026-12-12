package br.com.cowdash.heart.route

/**
 * Uma manobra como o OSRM descreve. [type] e [modifier] são os textos do OSRM ("turn"/"left", "roundabout"/"",
 * "off ramp"/"slight right"…, vazios se faltarem). [exit] é a saída da rotatória, ou 255 se não houver.
 * [name] já cai para a referência da via ("BR-116") quando a rua não tem nome. ([lat], [lon]) é onde a manobra acontece.
 */
internal class RouteStep(
    val type: String,
    val modifier: String,
    val exit: Int,
    val name: String,
    val lat: Double,
    val lon: Double,
)

/**
 * Rota calculada: a linha ([lats]/[lons], mesmo tamanho, pelo menos 2 pontos), as manobras em ordem e os totais do OSRM.
 * Os passos de "partida" de trechos depois da primeira parada já foram descartados (não são manobra de verdade).
 */
internal class Route(
    val lats: DoubleArray,
    val lons: DoubleArray,
    val steps: List<RouteStep>,
    val durationS: Double,
    val distanceM: Double,
) {
    init {
        require(lats.size == lons.size) { "linha com latitudes e longitudes de tamanhos diferentes" }
        require(lats.size >= 2) { "rota precisa de ao menos 2 pontos" }
    }
}
