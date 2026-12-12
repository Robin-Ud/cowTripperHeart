package br.com.cowdash.heart

import br.com.cowdash.heart.nav.NavState
import br.com.cowdash.heart.protocol.dash.DashMessages
import br.com.cowdash.heart.protocol.dash.DashSender

/**
 * O que o painel vê da navegação: abre com "início da navegação" (05 56 55), manda a seta só quando muda e a
 * repete a cada [tick] (1 s), e fecha com "fim" + "inativa". Só fala com o painel depois de autenticado.
 *
 * Segue o iPhone validado na moto (iF0): marca de projeção 06 05 sempre DESLIGADA e sem "navegação ativa"
 * (06 05 = 55). No Android essa marca acompanha o vídeo; sem vídeo o painel espera imagem e dá tempo esgotado.
 */
internal class PanelNavigation(
    private val sender: DashSender,
    private val isAuthenticated: () -> Boolean,
) {
    private var started = false
    private var current: NavState? = null
    private var lastSent: NavState? = null

    fun update(state: NavState) {
        current = state
        push(changedOnly = true)
    }

    /** Reenvio de 1 s: o painel apaga a seta se ficar sem notícia. */
    fun tick() = push(changedOnly = false)

    /** O painel acabou de autenticar (ou reautenticar): recomeça do "início da navegação". */
    fun onPanelReady() {
        started = false
        lastSent = null
        push(changedOnly = false)
    }

    /** A conexão caiu ou recomeçou: o painel esqueceu tudo. */
    fun onDisconnected() {
        started = false
        lastSent = null
    }

    fun end() {
        current = null
        lastSent = null
        if (started && isAuthenticated()) {
            sender.send("fim da navegação", DashMessages.navEnd())
            sender.send("navegação inativa", DashMessages.navInactive())
        }
        started = false
    }

    private fun push(changedOnly: Boolean) {
        val state = current ?: return
        if (!isAuthenticated()) return
        if (!started) {
            sender.send("início da navegação", DashMessages.navStart())
            started = true
        }
        if (changedOnly && state == lastSent) return
        sender.sendQuiet(
            DashMessages.navStep(
                maneuver = state.maneuver,
                exit = state.roundaboutExit,
                metersToTurn = state.metersToTurn,
                metersLeft = state.metersLeft,
                eta = state.eta,
                remaining = state.remaining,
                remainingUnit = state.remainingUnit,
                street = state.street,
                projectionOn = false,
            ),
        )
        lastSent = state
    }
}
