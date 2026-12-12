package br.com.cowdash.heart

import br.com.cowdash.heart.platform.DashCrypto
import br.com.cowdash.heart.platform.DashTransport
import br.com.cowdash.heart.platform.HeartClock
import br.com.cowdash.heart.platform.LogSink
import br.com.cowdash.heart.protocol.dash.DashEcho
import br.com.cowdash.heart.protocol.dash.DashFrame
import br.com.cowdash.heart.protocol.dash.DashSender
import br.com.cowdash.heart.protocol.dash.DashSession
import br.com.cowdash.heart.protocol.dash.DashSessionEvents
import br.com.cowdash.heart.protocol.dash.toHex

/**
 * Porta de entrada do núcleo. Uma instância por conexão com o painel; nada é global.
 *
 * **Não é thread-safe:** todas as chamadas (e os avisos do [HeartListener]) precisam vir da mesma fila ou
 * thread. O app serializa; o núcleo não cria threads.
 */
public class CowHeart(
    transport: DashTransport,
    crypto: DashCrypto,
    private val clock: HeartClock,
    private val log: LogSink,
    private val listener: HeartListener,
) {
    private val session =
        DashSession(
            crypto,
            DashSender(transport, log),
            log,
            object : DashSessionEvents {
                override fun onAuthenticated() = listener.onAuthenticated()

                override fun onAuthRejected(
                    code: Int,
                    attempt: Int,
                    retrying: Boolean,
                ) = listener.onAuthRejected(code, attempt, retrying)
            },
        )

    /** O painel já aceitou a autenticação desta conexão. */
    public val isAuthenticated: Boolean get() = session.authenticated

    /** Começa uma conexão: zera a autenticação e manda a abertura para o painel [ssid]. */
    public fun connect(
        ssid: String,
        deviceName: String,
    ) {
        session.start(ssid, deviceName, clock.timeOfDay())
    }

    /** Entrega um pacote recebido do painel (porta 2000 ou 2002), com quem mandou. */
    public fun onPacket(
        data: ByteArray,
        fromIp: String,
        fromPort: Int,
    ) {
        if (DashEcho.isOwn(fromIp, fromPort, data)) return
        log.line("← [$fromIp:$fromPort] ${data.toHex()}")
        val now = clock.timeOfDay()
        for (tlv in DashFrame.parse(data)) session.handle(tlv, now)
    }

    /** Encerra a conexão: esquece a autenticação. */
    public fun disconnect() {
        session.reset()
    }
}
