package br.com.cowdash.heart.platform

/** Criptografia do handshake do painel; cada plataforma usa a sua (javax.crypto, Security.framework). */
public interface DashCrypto {
    /** [count] bytes aleatórios criptograficamente seguros. */
    public fun randomBytes(count: Int): ByteArray

    /**
     * RSA com PKCS#1 v1.5 usando a chave pública do painel. [modulus] e [exponent] vêm sem sinal (big-endian,
     * possivelmente com zeros à esquerda). Devolve `null` se não conseguir cifrar (o núcleo registra e espera outra tentativa).
     */
    public fun rsaPkcs1Encrypt(
        modulus: ByteArray,
        exponent: ByteArray,
        plain: ByteArray,
    ): ByteArray?
}
