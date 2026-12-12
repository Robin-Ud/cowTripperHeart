package br.com.cowdash.heart.platform

/** Destino das linhas de log do núcleo. */
public interface LogSink {
    public fun line(text: String)
}
