package br.com.cowdash.heart.nav

/**
 * Manobra do OSRM → código do painel. Trânsito pela direita (Brasil): rotatória anti-horária = 49.
 * Códigos do painel: ímpar = direita em 3/4 (entrar), 5/6 (bifurcação) e 7/8 (saída). Antes da 1.03 estava trocado.
 * Tabela idêntica à do app Java (sem melhorias).
 */
internal fun dashManeuver(
    type: String,
    modifier: String,
): Int {
    val left = modifier.contains("left")
    val right = modifier.contains("right")
    when (type) {
        "arrive" -> return if (left) {
            1
        } else if (right) {
            2
        } else {
            0
        }
        "depart" -> return 60
        "roundabout", "rotary", "roundabout turn", "exit roundabout", "exit rotary" -> return 49
        "merge" -> return if (right) {
            3
        } else if (left) {
            4
        } else {
            27
        }
        "fork" -> return if (right) {
            5
        } else if (left) {
            6
        } else {
            9
        }
        "off ramp" -> return if (right) {
            7
        } else if (left) {
            8
        } else {
            9
        }
        "on ramp" -> return if (left) {
            43
        } else if (right) {
            44
        } else {
            9
        }
    }
    return when (modifier) {
        "uturn" -> 26
        "sharp left" -> 22
        "sharp right" -> 23
        "slight left" -> if (type == "turn") 24 else 43
        "slight right" -> if (type == "turn") 25 else 44
        "left" -> 20
        "right" -> 21
        else -> 9
    }
}
