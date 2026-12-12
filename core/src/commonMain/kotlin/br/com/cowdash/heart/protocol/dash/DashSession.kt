package br.com.cowdash.heart.protocol.dash

import br.com.cowdash.heart.platform.DashCrypto
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.platform.TimeOfDay

/** Avisos da sessão para quem a usa. */
internal interface DashSessionEvents {
    fun onAuthenticated()

    /** O painel recusou a autenticação; [retrying] diz se o núcleo pediu outra tentativa. */
    fun onAuthRejected(
        code: Int,
        attempt: Int,
        retrying: Boolean,
    )
}

/**
 * Handshake com o painel: recebe a chave RSA, manda a chave de sessão AES (cifrada junto com o SSID) e
 * espera o aceite (07 01 = 1). Sem sockets e sem relógio próprio. Uma instância por conexão.
 *
 * Divergência do Android: lá o contador de recusas nunca volta a zero (depois de 5 recusas em toda a vida do
 * app ele nunca mais pede autenticação). Aqui o contador é da sessão e zera a cada conexão e ao autenticar.
 */
internal class DashSession(
    private val crypto: DashCrypto,
    private val sender: DashSender,
    private val log: LogSink,
    private val events: DashSessionEvents,
) {
    private var ssid = ""
    private var modulus: ByteArray? = null
    private var exponent: ByteArray? = null
    private var aesKey: ByteArray? = null
    private var rejections = 0

    var authenticated: Boolean = false
        private set

    /** Nova conexão: zera a autenticação e manda a abertura. */
    fun start(
        ssid: String,
        deviceName: String,
        time: TimeOfDay,
    ) {
        this.ssid = ssid
        reset()
        rejections = 0
        log.line("Apresentando ao painel como: ${deviceName.trim()}")
        for (frame in DashMessages.openingBurst(deviceName.trim(), time)) sender.send("abertura", frame)
    }

    fun reset() {
        modulus = null
        exponent = null
        aesKey = null
        authenticated = false
    }

    fun handle(
        tlv: Tlv,
        time: TimeOfDay,
    ) {
        if (tlv.group == AUTH_GROUP) handleAuth(tlv, time)
    }

    private fun handleAuth(
        tlv: Tlv,
        time: TimeOfDay,
    ) {
        if (tlv.id == RESULT_ID) {
            handleResult(tlv, time)
            return
        }
        if (tlv.data.isEmpty()) return
        // Os mais longos que 8 bytes são o módulo; os curtos, o expoente.
        if (tlv.data.size > 8) {
            modulus = tlv.data
            log.line("   chave RSA do painel: módulo ${tlv.data.size * 8} bits (id ${tlv.id})")
        } else {
            exponent = tlv.data
            log.line("   chave RSA do painel: expoente (id ${tlv.id})")
        }
        if (modulus != null && exponent != null && aesKey == null) sendSessionKey()
    }

    private fun handleResult(
        tlv: Tlv,
        time: TimeOfDay,
    ) {
        val code = tlv.firstByte()
        if (code != ACCEPTED) {
            rejections++
            val retrying = rejections < MAX_REJECTIONS
            log.line("✖ Painel RECUSOU a autenticação ($rejections/$MAX_REJECTIONS), código $code")
            reset()
            if (retrying) sender.send("pede auth de novo", DashMessages.askAuth())
            events.onAuthRejected(code, rejections, retrying)
        } else if (aesKey != null && !authenticated) {
            authenticated = true
            rejections = 0
            log.line("✔ AUTENTICADO no painel ($ssid)")
            events.onAuthenticated()
            sender.send("relógio", listOf(DashMessages.clock(time)))
        }
    }

    private fun sendSessionKey() {
        val m = modulus ?: return
        val e = exponent ?: return
        val key = crypto.randomBytes(KEY_BYTES)
        if (key.size != KEY_BYTES) {
            log.line("ERRO: a plataforma devolveu ${key.size} bytes aleatórios em vez de $KEY_BYTES")
            return
        }
        val encrypted = crypto.rsaPkcs1Encrypt(m, e, ssid.encodeToByteArray() + key)
        if (encrypted == null) {
            log.line("ERRO ao cifrar a chave de sessão")
            return
        }
        aesKey = key
        sender.send("chave de sessão (SSID + AES)", listOf(Tlv(8, 0, encrypted)))
    }

    private companion object {
        const val AUTH_GROUP = 7
        const val RESULT_ID = 1
        const val ACCEPTED = 1
        const val MAX_REJECTIONS = 5
        const val KEY_BYTES = 32
    }
}
