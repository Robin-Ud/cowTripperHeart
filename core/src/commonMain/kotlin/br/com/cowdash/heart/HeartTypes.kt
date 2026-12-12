package br.com.cowdash.heart

import br.com.cowdash.heart.platform.LocationFix
import br.com.cowdash.heart.route.Route

/** Um passo da navegação, como o painel o mostra. Distâncias em metros; [eta] é "HHMM" e [remaining] "HHMMDD". */
public data class NavStep(
    val maneuver: Int,
    val roundaboutExit: Int,
    val metersToTurn: Int,
    val metersLeft: Int,
    val eta: String,
    val remaining: String,
    val street: String,
)

/** Uma sugestão de destino. [distanceText] já vem formatado ("1,2 km") ou vazio sem posição. */
public data class PlaceSuggestion(
    val title: String,
    val detail: String,
    val lat: Double,
    val lon: Double,
    val distanceText: String,
    val isStreet: Boolean,
)

/** Resultado de [CowHeart.suggest]: as sugestões (talvez nenhuma) ou, se a rede falhou, o motivo em [error]. */
public class SuggestionList(
    public val items: List<PlaceSuggestion>,
    public val error: String?,
)

/** Resultado de [CowHeart.findDestination]: quando [found], o lugar; senão o motivo legível em [problem]. */
public class DestinationResult(
    public val found: Boolean,
    public val lat: Double,
    public val lon: Double,
    public val name: String,
    public val problem: String,
)

/** O que uma posição do GPS resultou: [arrived] (chegou; a navegação já foi encerrada) e [needsRoute] (calcule outra rota). */
public class LocationOutcome(
    public val arrived: Boolean,
    public val needsRoute: Boolean,
)

/** Pedido de rota aberto por [CowHeart.beginRouteRequest]; só o [id] é público, o resto é interno. */
public class RouteRequest internal constructor(
    public val id: Int,
    internal val from: LocationFix,
    internal val toLat: Double,
    internal val toLon: Double,
)

/** Resposta de [CowHeart.computeRoute]: com [error] preenchido a rota falhou; senão devolva a [CowHeart.deliverRoute]. */
public class RouteResponse internal constructor(
    public val requestId: Int,
    public val error: String?,
    internal val route: Route?,
)
