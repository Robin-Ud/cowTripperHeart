package br.com.cowdash.heart.log

/**
 * Máscara de dados pessoais das linhas de log (o repositório é público e o log vai para relatos de erro).
 *
 * Esconde o endereço MAC (identifica a moto; fica só o final, ex.: `**:**:**:**:5E:6F`, como no Logger.java do
 * app de referência) e, DIFERENTE do Android, também coordenadas (`**.**`) e e-mails (`***@***`). Endereços de rua,
 * nomes de lugar e telefones NÃO são mascarados (não há como reconhecê-los com segurança): o núcleo não os registra. Aceita `:` ou `-` como separador e hexadecimal maiúsculo ou minúsculo;
 * a saída sempre usa `:`. Horas como `10:31:05.123` não casam. Função pura, sem idioma e sem exceção.
 */
internal object LogMask {
    /** Número decimal com 4 casas ou mais (-23.5505, -46,6333): é coordenada, e revela casa, trajeto e destino. */
    private val coordinate = Regex("-?\\d{1,3}[.,]\\d{4,}")

    /** Partes com tamanho máximo (RFC 5321): sem isso o regex fica quadrático em texto longo sem arroba. */
    private val email = Regex("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,255}\\.[A-Za-z]{2,24}")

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
            val next =
                current
                    .replace(coordinate, "**.**")
                    .replace(email, "***@***")
                    .replace(mac) { "**:**:**:**:${it.groupValues[1]}:${it.groupValues[2]}" }
            if (next == current) return current
            current = next
        }
        return current
    }
}
