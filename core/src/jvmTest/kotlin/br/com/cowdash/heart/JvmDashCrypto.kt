package br.com.cowdash.heart

import br.com.cowdash.heart.platform.DashCrypto
import java.math.BigInteger
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.spec.RSAPublicKeySpec
import javax.crypto.Cipher

/** Cripto real com javax.crypto: referência para o lado Swift e prova do handshake de ponta a ponta. */
class JvmDashCrypto : DashCrypto {
    private val random = SecureRandom()

    override fun randomBytes(count: Int): ByteArray = ByteArray(count).also { random.nextBytes(it) }

    override fun rsaPkcs1Encrypt(
        modulus: ByteArray,
        exponent: ByteArray,
        plain: ByteArray,
    ): ByteArray? =
        runCatching {
            val pub =
                KeyFactory
                    .getInstance("RSA")
                    .generatePublic(RSAPublicKeySpec(BigInteger(1, modulus), BigInteger(1, exponent)))
            Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                init(Cipher.ENCRYPT_MODE, pub)
                doFinal(plain)
            }
        }.getOrNull()
}
