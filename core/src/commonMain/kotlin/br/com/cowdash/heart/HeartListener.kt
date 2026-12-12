package br.com.cowdash.heart

/** Avisos do núcleo para o app. Chamados na mesma thread/fila que chamou o núcleo. */
public interface HeartListener {
    /** O painel aceitou a autenticação; já dá para mandar navegação. */
    public fun onAuthenticated()

    /** O painel recusou a autenticação [attempt] vez(es); [retrying] é falso depois da 5ª. */
    public fun onAuthRejected(
        code: Int,
        attempt: Int,
        retrying: Boolean,
    )
}
