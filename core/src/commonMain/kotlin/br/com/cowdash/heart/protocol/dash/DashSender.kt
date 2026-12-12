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
}
