package br.com.cowdash.heart.log

/** Linhas guardadas em memória por padrão (igual ao Logger.java de referência). */
internal const val DEFAULT_LOG_LINES: Int = 400

/**
 * Anel de log em memória: guarda as últimas [capacity] linhas e descarta a mais velha ao encher.
 *
 * Não carimba hora nem lê relógio (quem escreve a linha já a entrega pronta) e não tem estado global.
 * Não é seguro entre threads: quem compartilha a instância precisa serializar o acesso.
 *
 * @param capacity máximo de linhas; valor menor que 1 vira 1.
 * @param header texto fixo no começo do [history] (versão, aparelho…); vazio = sem cabeçalho.
 */
internal class LogRing(
    capacity: Int = DEFAULT_LOG_LINES,
    private val header: String = "",
) {
    private val capacity: Int = capacity.coerceAtLeast(1)
    private val buffer = ArrayDeque<String>()

    val size: Int get() = buffer.size

    fun append(line: String) {
        buffer.addLast(line)
        while (buffer.size > capacity) buffer.removeFirst()
    }

    /** Cópia das linhas, da mais antiga para a mais nova. */
    fun lines(): List<String> = buffer.toList()

    /** Cabeçalho (se houver) e as linhas em ordem cronológica, cada uma terminada em `\n`. */
    fun history(): String {
        val sb = StringBuilder()
        if (header.isNotEmpty()) sb.append(header).append('\n')
        for (line in buffer) sb.append(line).append('\n')
        return sb.toString()
    }
}
