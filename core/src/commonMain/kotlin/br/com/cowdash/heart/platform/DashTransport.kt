package br.com.cowdash.heart.platform

/**
 * Saída de pacotes para o painel (UDP, porta 2000).
 *
 * Quem implementa precisa **espaçar os pacotes em pelo menos 20 ms** (o painel perde a abertura se vierem
 * colados; o Android e o iPhone fazem isso hoje) e não pode bloquear a thread que chamou o núcleo.
 */
public interface DashTransport {
    public fun send(bytes: ByteArray)
}
