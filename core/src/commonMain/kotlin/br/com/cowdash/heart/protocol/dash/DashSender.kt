package br.com.cowdash.heart.protocol.dash

import br.com.cowdash.heart.platform.DashTransport
import br.com.cowdash.heart.platform.LogSink

/** Numera e envia quadros. A sequência é por instância (nunca global) e dá a volta em 255. */
internal class DashSender(
    private val transport: DashTransport,
    private val log: LogSink,
) {
    private var seq = 0

    fun send(
        label: String,
        tlvs: List<Tlv>,
    ) {
        seq = (seq + 1) and 0xFF
        val bytes = DashFrame.frame(seq, tlvs)
        transport.send(bytes)
        log.line("→ $label: ${bytes.toHex()}")
    }

    /** Igual a [send], sem registrar no log: para o reenvio de 1 s da seta, que encheria o anel de log. */
    fun sendQuiet(tlvs: List<Tlv>) {
        seq = (seq + 1) and 0xFF
        transport.send(DashFrame.frame(seq, tlvs))
    }
}
