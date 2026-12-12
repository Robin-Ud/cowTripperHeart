package br.com.cowdash.heart.log

/**
 * Máscara de dados pessoais das linhas de log (o repositório é público e o log vai para relatos de erro).
 *
 * Igual ao Logger.java do app de referência, só esconde o endereço MAC (identifica a moto): fica apenas
 * o final, ex.: `**:**:**:**:5E:6F`. Aceita `:` ou `-` como separador e hexadecimal maiúsculo ou minúsculo;
 * a saída sempre usa `:`. Horas como `10:31:05.123` não casam. Função pura, sem idioma e sem exceção.
 */
internal object LogMask {
    private val mac = Regex("(?:[0-9A-Fa-f]{2}[:-]){4}([0-9A-Fa-f]{2})[:-]([0-9A-Fa-f]{2})")

    /** Teto de passadas: cada uma tira pelo menos 12 caracteres hexadecimais, então sempre termina antes. */
    private const val MAX_PASSES = 1_000

    /**
     * Devolve [text] com os MACs escondidos. Repete até estabilizar, para que mascarar duas vezes dê o
     * mesmo resultado (uma sequência longa de pares hexadecimais pode formar um novo MAC depois da 1ª passada).
     */
    fun mask(text: String): String {
        var current = text
        repeat(MAX_PASSES) {
            val next = current.replace(mac) { "**:**:**:**:${it.groupValues[1]}:${it.groupValues[2]}" }
            if (next == current) return current
            current = next
        }
        return current
    }
}
