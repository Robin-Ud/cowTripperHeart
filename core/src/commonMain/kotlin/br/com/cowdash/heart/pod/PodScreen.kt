package br.com.cowdash.heart.pod

import br.com.cowdash.heart.nav.NavState
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.protocol.pod.PodProtocol

/** Tudo o que decide o que o Pod mostra agora. Quem monta é o [PodLink]. */
internal class PodScene(
    val nav: NavState?,
    val night: Boolean,
    val bearing: Float,
    val compassWhenIdle: Boolean,
    /** Há quanto tempo (ms) chegou a última posição; 0 quando ainda não houve nenhuma. */
    val gpsAgeMs: Long,
    /** Bateria do celular em %, ou -1 se carregando ou desconhecida. */
    val batteryPct: Int,
    val stopAhead: Boolean,
    /** Distância (m) do radar à frente, ou -1. */
    val radarMeters: Int,
    val nowMs: Long,
)

/**
 * Escolhe a tela de navegação do Pod. Guarda só o último ícone (uma manobra sem ícone conhecido mantém o anterior) e
 * o instante do último aviso de bateria. Sem rota devolve `null`: o Pod mostra o relógio dele (ou a bússola, se o app
 * pedir).
 */
internal class PodScreen(
    private val log: LogSink,
) {
    private var lastIcon = FIRST_ICON
    private var batteryFlashAt: Long? = null

    fun current(scene: PodScene): ByteArray? {
        val n = scene.nav
        if (n == null) {
            return if (scene.compassWhenIdle) PodProtocol.compass(scene.bearing, scene.night) else null
        }
        // túnel ou serra: avisa em vez de congelar a seta
        if (scene.gpsAgeMs > GPS_LOST_MS) {
            return PodProtocol.alert(PodProtocol.ICON_GPS_LOST, n.metersToTurn, n.metersLeft, scene.night)
        }
        if (batteryFlash(scene.batteryPct, scene.nowMs)) {
            return PodProtocol.alert(PodProtocol.ICON_BATTERY, n.metersToTurn, n.metersLeft, scene.night)
        }
        var icon = PodProtocol.icon(n.maneuver, n.roundaboutExit)
        // chegada numa parada do meio da rota: ícone de parada, não de destino
        if (n.maneuver in 0..2 && scene.stopAhead) icon = PodProtocol.ICON_STOP
        if (icon >= 0) lastIcon = icon
        return PodProtocol.navigation(lastIcon, n.metersToTurn, n.metersLeft, scene.radarMeters, scene.night)
    }

    /** Esquece o último ícone (nova rota). */
    fun reset() {
        lastIcon = FIRST_ICON
    }

    /** Bateria fraca: pisca 3 s a cada 10 min (sem carregar). */
    private fun batteryFlash(
        pct: Int,
        now: Long,
    ): Boolean {
        if (pct < 0 || pct > BATTERY_LOW_PCT) {
            batteryFlashAt = null
            return false
        }
        val at = batteryFlashAt
        val start =
            if (at == null || now - at > BATTERY_FLASH_EVERY_MS) {
                log.line("Pod: bateria do celular em $pct%, aviso no Tripper")
                now
            } else {
                at
            }
        batteryFlashAt = start
        return now - start < BATTERY_FLASH_MS
    }

    companion object {
        /** Em frente (vermelho), o ícone antes da primeira manobra conhecida. */
        const val FIRST_ICON = 0x09
        const val BATTERY_LOW_PCT = 15
        const val BATTERY_FLASH_EVERY_MS = 10 * 60_000L
        const val BATTERY_FLASH_MS = 3_000L
        const val GPS_LOST_MS = 10_000L
    }
}
