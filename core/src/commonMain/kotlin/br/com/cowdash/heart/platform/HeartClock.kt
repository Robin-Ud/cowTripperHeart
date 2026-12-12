package br.com.cowdash.heart.platform

/** Relógio do aparelho. É a única fonte de tempo do núcleo (nada de relógio do sistema na lógica). */
public interface HeartClock {
    /** Milissegundos monotônicos, para medir intervalos. */
    public fun nowMs(): Long

    /** Milissegundos desde 1970 em UTC: posição do sol (noite do Pod) e hora dos pontos da viagem. */
    public fun epochMs(): Long

    /** Hora local, para o relógio do painel. */
    public fun timeOfDay(): TimeOfDay

    /** Dorme [ms] ms, bloqueando. Só os caminhos de rede usam (intervalo entre consultas ao Nominatim). */
    public fun sleepMs(ms: Long)
}
