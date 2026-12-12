package br.com.cowdash.heart.nav

/**
 * Um passo de navegação já traduzido para o painel. [maneuver] é o código da seta, [roundaboutExit] a saída da
 * rotatória (255 se não se aplica), [eta] "HHMM", [remaining] "HHMMDD", [remainingUnit] 48/16/32 e [street]
 * o nome da via do passo.
 */
internal data class NavState(
    val maneuver: Int,
    val roundaboutExit: Int,
    val metersToTurn: Int,
    val metersLeft: Int,
    val eta: String,
    val remaining: String,
    val remainingUnit: Int,
    val street: String?,
)
