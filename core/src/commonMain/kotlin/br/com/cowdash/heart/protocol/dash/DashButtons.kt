package br.com.cowdash.heart.protocol.dash

/** Botões que o painel espera ver ecoados (06 80 [código]); 23 atender e 24 música não têm eco. */
internal val ECHO_BUTTONS: Set<Int> = setOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 18, 19, 20, 21, 25, 32, 33, 34)

/** Nome legível do botão do painel, para o log. */
internal fun buttonName(code: Int): String =
    when (code) {
        3 -> "volume chamada +"
        4 -> "volume chamada -"
        5 -> "play/pausa"
        6 -> "volume +"
        7 -> "volume -"
        8 -> "mudo"
        9 -> "próxima faixa"
        10 -> "faixa anterior"
        11 -> "iniciar navegação"
        18 -> "parar navegação"
        19 -> "zoom +"
        20 -> "zoom -"
        21 -> "recentralizar"
        23 -> "atender"
        24 -> "tocar música"
        25 -> "ir ao POI"
        32 -> "remover parada"
        33 -> "discar"
        34 -> "reiniciar bússola"
        else -> "desconhecido"
    }
