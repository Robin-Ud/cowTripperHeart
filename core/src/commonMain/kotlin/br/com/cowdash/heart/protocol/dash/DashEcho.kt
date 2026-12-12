package br.com.cowdash.heart.protocol.dash

/** O broadcast volta para quem mandou: pacote nosso (cabeçalho "K1G") vindo de outro endereço da rede do painel. */
internal object DashEcho {
    private const val PANEL_IP = "192.168.1.1"
    private const val NET_PREFIX = "192.168.1."
    const val CONTROL_PORT = 2000

    fun isOwn(
        fromIp: String,
        fromPort: Int,
        data: ByteArray,
    ): Boolean =
        fromIp != PANEL_IP &&
            fromIp.startsWith(NET_PREFIX) &&
            fromPort == CONTROL_PORT &&
            data.size > 16 &&
            data[12] == 'K'.code.toByte() &&
            data[13] == '1'.code.toByte()
}
