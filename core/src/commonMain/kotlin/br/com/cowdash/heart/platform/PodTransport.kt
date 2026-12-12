package br.com.cowdash.heart.platform

/** Códigos que [PodTransport.write] devolve. */
public object PodWrite {
    /** A escrita começou; o app avisa o fim com `CowHeart.podWriteDone`. */
    public const val OK: Int = 0

    /** A pilha do Bluetooth está ocupada: o núcleo tenta de novo daqui a 50 ms. */
    public const val BUSY: Int = 1

    /** Erro permanente (sem conexão, sem permissão): não adianta repetir. */
    public const val FATAL: Int = 2
}

/**
 * Saída de pacotes para o Tripper Pod (Bluetooth LE). O BLE aceita **uma escrita por vez**: o núcleo só chama
 * [write] de novo depois que o app avisar o fim da anterior. Nunca bloqueia.
 */
public interface PodTransport {
    /** Começa a escrever os 20 bytes de [packet] na característica do Pod e devolve um código de [PodWrite]. */
    public fun write(packet: ByteArray): Int
}
