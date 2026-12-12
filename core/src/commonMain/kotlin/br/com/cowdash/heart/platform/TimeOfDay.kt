package br.com.cowdash.heart.platform

/** Hora local do aparelho. Sempre dentro da faixa: 0–23 h, 0–59 min, 0–59 s (o painel não aceita outra). */
public data class TimeOfDay(
    val hour: Int,
    val minute: Int,
    val second: Int,
) {
    init {
        require(hour in 0..23) { "hora fora de 0–23: $hour" }
        require(minute in 0..59) { "minuto fora de 0–59: $minute" }
        require(second in 0..59) { "segundo fora de 0–59: $second" }
    }
}
