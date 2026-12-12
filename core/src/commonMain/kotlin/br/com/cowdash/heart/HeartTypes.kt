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

/**
 * O que uma posição do GPS resultou: [arrived] (chegou; a navegação já foi encerrada), [needsRoute] (calcule outra
 * rota), [radarLimitKmh] (limite do radar à frente: -1 sem radar, 0 limite desconhecido), [radarDistanceM] (metros
 * até ele, só vale com radar) e [overSpeed] (acima do limite mais 3 km/h).
 */
public class LocationOutcome(
    public val arrived: Boolean,
    public val needsRoute: Boolean,
    public val radarLimitKmh: Int,
    public val radarDistanceM: Int,
    public val overSpeed: Boolean,
)

/** Uma parada (ou o destino) com o nome que o app mostra. */
public data class Waypoint(
    val lat: Double,
    val lon: Double,
    val name: String,
)

/** Um ponto de interesse. [label] já vem no formato do painel ("Nome 1.2km", até 19 caracteres). */
public data class PoiPlace(
    val lat: Double,
    val lon: Double,
    val label: String,
)

/** Resultado de [CowHeart.findNearby]: os mais próximos (até 5) ou, se falhou, o motivo legível em [error]. */
public class PoiList(
    public val items: List<PoiPlace>,
    public val error: String?,
)

/** Onde desenhar a moto agora. [onRoute] diz se ela está colada na linha da rota (senão é a posição suavizada). */
public data class MapPose(
    val lat: Double,
    val lon: Double,
    val bearingDeg: Double,
    val onRoute: Boolean,
)

/** Resultado de [CowHeart.ignoreRecentCamera]: a [key] para o app guardar (vazia se nada foi marcado) e o texto. */
public class IgnoreResult(
    public val key: String,
    public val message: String,
)

/** Resultado de [CowHeart.downloadSpeedCameras]: o [json] e a contagem, ou o motivo em [error]. */
public class CameraDownloadResult(
    public val json: String,
    public val count: Int,
    public val error: String?,
)

/**
 * Resumo do rolê de [CowHeart.finishTrip]. [saved] é falso quando a viagem foi curta demais (menos de 500 m) ou
 * não estava gravando; senão o app guarda [json]. As velocidades são em km/h.
 */
public class TripSummary(
    public val saved: Boolean,
    public val json: String,
    public val meters: Double,
    public val movingSec: Long,
    public val maxKmh: Double,
    public val avgKmh: Double,
    public val startedAtEpochMs: Long,
)

/** Pedido de rota aberto por [CowHeart.beginRouteRequest]; só o [id] é público, o resto é interno. */
public class RouteRequest internal constructor(
    public val id: Int,
    internal val from: LocationFix,
    internal val toLat: Double,
    internal val toLon: Double,
    internal val stops: List<Pair<Double, Double>>,
)

/** Resposta de [CowHeart.computeRoute]: com [error] preenchido a rota falhou; senão devolva a [CowHeart.deliverRoute]. */
public class RouteResponse internal constructor(
    public val requestId: Int,
    public val error: String?,
    internal val route: Route?,
)
