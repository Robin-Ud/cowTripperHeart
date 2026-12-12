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

    /** Botão do guidão apertado no painel (código em [buttonName]). */
    fun onButton(code: Int) {}

    /** O painel avisou o modo da tela: digital (09 07 = AA) ou analógico (55). */
    fun onScreenMode(digital: Boolean) {}

    /** POI: [first] = 0xAA quando o painel pediu a lista, senão o número escolhido; [type] é o tipo. */
    fun onPoi(
        first: Int,
        type: Int,
    ) {}
}

/**
 * Handshake com o painel: recebe a chave RSA, manda a chave de sessão AES (cifrada junto com o SSID) e
 * espera o aceite (07 01 = 1). Sem sockets e sem relógio próprio. Uma instância por conexão.
 *
 * Divergência do Android: lá o contador de recusas nunca volta a zero (depois de 5 recusas em toda a vida do
 * app ele nunca mais pede autenticação). Aqui o contador é da sessão e zera a cada conexão e ao autenticar.
 *
 * Eventos do painel (grupo 9): botões com eco, sincronias e modo de tela. Os callbacks de vídeo do Android
 * (`onKeyFrameWanted`, pedidos de quadro-chave) NÃO foram portados: não há vídeo neste núcleo.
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
        when (tlv.group) {
            AUTH_GROUP -> handleAuth(tlv, time)
            EVENT_GROUP -> handleEvent(tlv)
        }
    }

    private fun handleEvent(tlv: Tlv) {
        val v = tlv.firstByte()
        when (tlv.id) {
            EV_BUTTON -> {
                log.line("   ★ BOTÃO 0x${hex2(v)} ($v) = ${buttonName(v)}")
                if (v in ECHO_BUTTONS) sender.send("eco botão 0x${hex2(v)}", listOf(Tlv.ofByte(6, 0x80, v)))
                events.onButton(v)
            }
            EV_SYNC_A -> if (v == DashFrame.YES) syncFrames(first = 18, second = 17)
            EV_SYNC_B -> if (v == DashFrame.YES) syncFrames(first = 17, second = 18)
            EV_SETTINGS -> if (v == 1) sender.send("ajustes 06 0E", listOf(Tlv.ofByte(6, 14, DashFrame.YES)))
            EV_ACK -> if (v == DashFrame.YES) sender.send("resposta 06 80", listOf(Tlv.ofByte(6, 128, 10)))
            EV_SCREEN_MODE -> {
                // Medido em 15/11/2026: 09 07 = AA no modo DIGITAL, 55 no modo ANALÓGICO.
                val digital = v == DashFrame.NO
                log.line("   painel em modo " + if (digital) "DIGITAL (AA)" else "ANALÓGICO (55)")
                events.onScreenMode(digital)
            }
            EV_POI -> handlePoi(tlv)
            else -> log.line("   evento 09 ${hex2(tlv.id)} = $v")
        }
    }

    private fun syncFrames(
        first: Int,
        second: Int,
    ) {
        sender.send("sincronia 06 ${hex2(first)}", listOf(Tlv.ofByte(6, first, DashFrame.YES)))
        sender.send("sincronia 06 ${hex2(second)}", listOf(Tlv.ofByte(6, second, DashFrame.YES)))
    }

    private fun handlePoi(tlv: Tlv) {
        if (tlv.data.size < 2) return
        val first = tlv.data.u(0)
        val type = tlv.data.u(1)
        log.line("   POI: painel ${if (first == 0xAA) "pediu a lista" else "escolheu #$first"} tipo $type")
        events.onPoi(first, type)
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
        const val EVENT_GROUP = 9
        const val EV_BUTTON = 0
        const val EV_POI = 3
        const val EV_SYNC_A = 4
        const val EV_SETTINGS = 5
        const val EV_SYNC_B = 6
        const val EV_SCREEN_MODE = 7
        const val EV_ACK = 10
        const val RESULT_ID = 1
        const val ACCEPTED = 1
        const val MAX_REJECTIONS = 5
        const val KEY_BYTES = 32
    }
}
