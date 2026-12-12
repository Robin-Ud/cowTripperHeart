package br.com.cowdash.heart.nav

/**
 * Espera crescente entre tentativas que falham em sequência: cada falha dobra a espera base, até [MAX_MS].
 * Cada instância tem a sua contagem.
 */
internal class RetryBackoff {
    private var failureCount = 0

    /** Quantas falhas seguidas já foram contadas. */
    val failures: Int get() = failureCount

    /** Espera para a próxima tentativa (base dobrada a cada falha seguida, no máximo [MAX_MS]); conta uma falha. */
    fun next(baseMs: Long): Long {
        val wait = minOf(MAX_MS, baseMs.coerceAtLeast(0L) shl minOf(failureCount, MAX_SHIFT))
        failureCount++
        return wait
    }

    /** Zera a contagem: a próxima tentativa volta a esperar só a base. */
    fun reset() {
        failureCount = 0
    }

    internal companion object {
        const val MAX_MS = 30_000L
        private const val MAX_SHIFT = 20
    }
}
