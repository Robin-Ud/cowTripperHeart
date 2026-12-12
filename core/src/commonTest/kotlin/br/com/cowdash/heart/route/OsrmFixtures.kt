package br.com.cowdash.heart.route

import br.com.cowdash.heart.platform.HttpFetcher
import br.com.cowdash.heart.platform.HttpResult

/** Rota curta real do OSRM (formato v1): saída, curva à esquerda, rotatória (2ª saída) e chegada. */
internal const val OSRM_CURTA =
    """{"code":"Ok","routes":[{"geometry":{"coordinates":[[-43.2,-22.9],[-43.1995,-22.9],[-43.199,-22.8995],""" +
        """[-43.1985,-22.899],[-43.198,-22.899],[-43.1975,-22.8985]],"type":"LineString"},"legs":[{"steps":[""" +
        """{"geometry":{"coordinates":[[-43.2,-22.9],[-43.1995,-22.9]],"type":"LineString"},"maneuver":""" +
        """{"bearing_after":90,"bearing_before":0,"location":[-43.2,-22.9],"modifier":"right","type":"depart"},""" +
        """"mode":"driving","driving_side":"right","name":"Rua das Flores","intersections":[],"weight":8.1,""" +
        """"duration":7.5,"distance":55.2},""" +
        """{"geometry":{"coordinates":[[-43.1995,-22.9],[-43.199,-22.8995]],"type":"LineString"},"maneuver":""" +
        """{"bearing_after":45,"bearing_before":90,"location":[-43.1995,-22.9],"modifier":"left","type":"turn"},""" +
        """"mode":"driving","driving_side":"right","name":"","ref":"BR-116","intersections":[],"weight":6,""" +
        """"duration":5.5,"distance":70.1},""" +
        """{"geometry":{"coordinates":[[-43.199,-22.8995],[-43.1985,-22.899]],"type":"LineString"},"maneuver":""" +
        """{"bearing_after":90,"bearing_before":45,"location":[-43.199,-22.8995],"modifier":"right",""" +
        """"type":"roundabout","exit":2},"mode":"driving","driving_side":"right","name":"Avenida Brasil",""" +
        """"intersections":[],"weight":10,"duration":9,"distance":80},""" +
        """{"geometry":{"coordinates":[[-43.1975,-22.8985],[-43.1975,-22.8985]],"type":"LineString"},"maneuver":""" +
        """{"bearing_after":0,"bearing_before":90,"location":[-43.1975,-22.8985],"type":"arrive"},""" +
        """"mode":"driving","driving_side":"right","name":"Avenida Brasil","intersections":[],"weight":0,""" +
        """"duration":0,"distance":0}],"weight":24.1,"duration":22,"distance":205.3,"summary":"Rua das Flores"}],""" +
        """"weight_name":"routability","weight":24.1,"duration":22,"distance":205.3}],"waypoints":[""" +
        """{"hint":"x","distance":3.1,"name":"Rua das Flores","location":[-43.2,-22.9]},""" +
        """{"hint":"y","distance":2.2,"name":"Avenida Brasil","location":[-43.1975,-22.8985]}]}"""

/** Duas paradas (dois legs): a "partida" do 2º leg deve sumir. */
internal const val OSRM_DOIS_LEGS =
    """{"code":"Ok","routes":[{"geometry":{"coordinates":[[-43.2,-22.9],[-43.19,-22.9],[-43.18,-22.9]]},""" +
        """"legs":[{"steps":[{"maneuver":{"location":[-43.2,-22.9],"type":"depart","modifier":"right"},""" +
        """"name":"A"},{"maneuver":{"location":[-43.19,-22.9],"type":"arrive"},"name":"A"}]},""" +
        """{"steps":[{"maneuver":{"location":[-43.19,-22.9],"type":"depart","modifier":"right"},"name":"B"},""" +
        """{"maneuver":{"location":[-43.18,-22.9],"type":"turn","modifier":"left"},"name":"B"},""" +
        """{"maneuver":{"location":[-43.18,-22.9],"type":"arrive"},"name":"B"}]}],""" +
        """"duration":30.5,"distance":2000.0}]}"""

/** HTTP falso do OSRM: a URL com `bearings=` e a sem ele recebem respostas diferentes (o prefixo não separa). */
internal class FakeOsrmHttp(
    private val withBearings: HttpResult,
    private val without: HttpResult,
) : HttpFetcher {
    val requested = mutableListOf<String>()

    override fun get(
        url: String,
        timeoutMs: Int,
    ): HttpResult {
        requested.add(url)
        return if (url.contains("bearings=")) withBearings else without
    }
}
