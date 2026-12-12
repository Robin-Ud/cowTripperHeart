package br.com.cowdash.heart.platform

/** Resposta de um GET: [body] preenchido em sucesso, [error] (texto legível) em falha. Nunca os dois. */
public data class HttpResult(
    val body: String?,
    val error: String?,
)

/**
 * GET HTTP **bloqueante**, implementado por cada plataforma (OkHttp, URLSession). Quem chama o núcleo para
 * buscar ou rotear faz isso numa fila de trabalho, nunca na fila que recebe o GPS. Timeout obrigatório.
 */
public interface HttpFetcher {
    public fun get(
        url: String,
        timeoutMs: Int,
    ): HttpResult
}
