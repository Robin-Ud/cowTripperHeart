package br.com.cowdash.heart.protocol.pod

/**
 * Pacotes do Tripper Pod (o display redondo de navegação da Meteor, Hunter, Classic e Scram 411),
 * que fala por Bluetooth LE com o nome RE_DISP. Não é o Tripper Dash da Himalayan 450.
 *
 * Protocolo conforme documentado pelo projeto WazeTripper (github.com/jnsdias/wazetripper,
 * docs/PROTOCOL.md, Apache 2.0). Todo pacote tem 20 bytes: 18 de dados + CRC-16/CCITT-FALSE.
 * A noite entra sempre por parâmetro: este objeto não guarda estado.
 */
internal object PodProtocol {
    const val DEVICE_NAME = "RE_DISP"
    const val SERVICE = "01FF0100-BA5E-F4EE-5CA1-EB1E5E4B1CE0"
    const val CHARACTERISTIC = "01FF0101-BA5E-F4EE-5CA1-EB1E5E4B1CE0"

    const val ICON_NONE = 0xFF
    const val ICON_RADAR = 0x3C

    /** Em frente, vermelho (o 0x09 é amarelo). */
    const val ICON_STRAIGHT = 0x3B

    /** Parada intermediária (pino com pontinhos). */
    const val ICON_STOP = 0x40

    /** Bateria fraca. */
    const val ICON_BATTERY = 0x44

    /** Alerta de sinal. */
    const val ICON_GPS_LOST = 0x45
    const val RADAR_SHOW_M = 300

    private val COMPASS_CODES = intArrayOf(0x10, 0x50, 0x20, 0x70, 0x40, 0x80, 0x30, 0x60) // N NE E SE S SW W NW

    fun showPin(): ByteArray = packet(0x21, 0x01)

    fun resume(): ByteArray = packet(0x21, 0x00)

    fun ping(): ByteArray = packet(0x03)

    /** Ícone de ligação: o Pod desenha por cima da tela atual. */
    fun callIcon(): ByteArray = packet(0x40, 0x05)

    /** Só os dígitos 0-9 do texto, até 6; o resto é ignorado (espaço, letra, dígito não ASCII). */
    fun pin(text: String): ByteArray {
        val p = ByteArray(18)
        p[0] = 0x20
        var n = 0
        for (c in text) {
            if (n == 6) break
            if (c in '0'..'9') {
                p[1 + n] = c.code.toByte()
                n++
            }
        }
        return withCrc(p)
    }

    /** Hora do relógio do Pod, 24 h. Fora da faixa dá a volta (24 → 0, -1 → 23); cada campo por conta própria. */
    fun clock(
        hour: Int,
        minute: Int,
    ): ByteArray = packet(0x50, hour.mod(24), minute.mod(60))

    fun compass(
        bearing: Float,
        night: Boolean,
    ): ByteArray {
        val p = ByteArray(18)
        p[0] = 0x10
        p[1] = 0x11
        p[2] = 0x41
        p[6] = (if (night) 1 else 0).toByte()
        p[7] = 0xFF.toByte()
        p[11] = 0xFF.toByte()
        p[12] = 0xFF.toByte()
        p[13] = 0xFF.toByte()
        p[14] = compassSector(bearing).toByte()
        return withCrc(p)
    }

    /** Rumo em graus → código da bússola (setores de 45°). */
    fun compassSector(bearing: Float): Int {
        val sector = (((bearing % 360 + 360 + 22.5f) % 360) / 45f).toInt()
        return COMPASS_CODES[sector.coerceIn(0, 7)]
    }

    /**
     * Tela de navegação.
     * [radarMeters]: radar à frente em até 300 m (ou -1): vira a seta pequena de radar e a distância embaixo.
     */
    fun navigation(
        icon: Int,
        metersToTurn: Int,
        metersLeft: Int,
        radarMeters: Int,
        night: Boolean,
    ): ByteArray {
        val p = ByteArray(18)
        val toTurn = maxOf(0, metersToTurn)
        val d = distance(toTurn)
        p[0] = 0x10
        p[1] = 0x11
        p[2] = icon.toByte()
        p[3] = d[0].toByte()
        p[4] = d[1].toByte()
        p[5] = d[2].toByte()
        p[6] = (intensity(toTurn) + (if (night) 1 else 0)).toByte()
        val radar = radarMeters in 0..RADAR_SHOW_M
        p[7] = (if (radar) ICON_RADAR else ICON_NONE).toByte()
        p[8] = 0xFF.toByte()
        p[9] = 0xFF.toByte()
        p[10] = 0x41
        val bottom = if (radar) distance(radarMeters) else distance(metersLeft)
        p[11] = bottom[0].toByte()
        p[12] = bottom[1].toByte()
        p[13] = bottom[2].toByte()
        return withCrc(p)
    }

    /**
     * Alerta no lugar da seta (bateria, GPS): mesmo formato da navegação, que o Tripper já aceita.
     * Nunca mandar campo vazio (FF) nem unidade fora de 1/2: não testado / reinicia o aparelho.
     */
    fun alert(
        icon: Int,
        metersToTurn: Int,
        metersLeft: Int,
        night: Boolean,
    ): ByteArray = navigation(icon, metersToTurn, metersLeft, -1, night)

    /** Até 999 m em metros (unidade 1); acima, km × 10 arredondado (unidade 2): 1999 m = 2,0 km. */
    fun distance(meters: Int): IntArray {
        val m = maxOf(0, meters)
        var v = if (m <= 999) m else ((m + 50L) / 100).toInt()
        v = minOf(v, 0xFFFF)
        return intArrayOf((v shr 8) and 0xFF, v and 0xFF, if (m <= 999) 1 else 2)
    }

    /** Intensidade que os apps do Tripper mandam conforme a manobra se aproxima. Negativo conta como 0 (na manobra). */
    fun intensity(metersToTurn: Int): Int =
        when {
            metersToTurn <= 10 -> 0x50
            metersToTurn <= 20 -> 0x40
            metersToTurn <= 45 -> 0x30
            metersToTurn <= 70 -> 0x20
            metersToTurn <= 95 -> 0x10
            else -> 0x00
        }

    /**
     * Código de manobra do app (o mesmo do Tripper Dash) → ícone do Pod. Trânsito pela direita.
     * -1 = sem ícone conhecido (mantém o anterior).
     */
    fun icon(
        dashCode: Int,
        roundaboutExit: Int,
    ): Int =
        when (dashCode) {
            0 -> 0x00 // destino
            1 -> 0x01 // destino à esquerda
            2 -> 0x02 // destino à direita
            3 -> 0x03 // convergir à direita
            4 -> 0x04 // convergir à esquerda
            27 -> 0x1B // convergir
            5 -> 0x05 // bifurcação à direita
            6 -> 0x06 // bifurcação à esquerda
            7 -> 0x2D // saída à direita
            8 -> 0x2E // saída à esquerda
            9, 60 -> ICON_STRAIGHT // em frente / início (vermelho, como as outras setas)
            // rotatória (anti-horária no Brasil); só há ícone de saída 1 a 9, o resto vai sem número
            10, 49 -> if (roundaboutExit < 1 || roundaboutExit > 9) 0x31 else 0x32 + roundaboutExit - 1
            20 -> 0x14 // esquerda
            21 -> 0x15 // direita
            22 -> 0x16 // acentuada à esquerda
            23 -> 0x17 // acentuada à direita
            24 -> 0x18 // suave à esquerda
            25 -> 0x19 // suave à direita
            26 -> 0x3D // retorno
            28 -> 0x1C // recalculando
            29 -> 0x1D // acesso à direita
            30 -> 0x1E // acesso à esquerda
            43 -> 0x28 // mantenha à esquerda
            44 -> 0x27 // mantenha à direita
            62 -> 0x3E // balsa
            else -> -1
        }

    /** Pacote de 20 bytes com [head] no começo, zeros no resto e o CRC no fim. */
    fun packet(vararg head: Int): ByteArray {
        val p = ByteArray(18)
        for (i in head.indices) p[i] = head[i].toByte()
        return withCrc(p)
    }

    fun withCrc(p18: ByteArray): ByteArray {
        val crc = crc16(p18)
        val out = ByteArray(20)
        p18.copyInto(out, 0, 0, 18)
        out[18] = (crc shr 8).toByte()
        out[19] = crc.toByte()
        return out
    }

    /** CRC-16/CCITT-FALSE: polinômio 0x1021, início 0xFFFF. */
    fun crc16(bytes: ByteArray): Int {
        var crc = 0xFFFF
        for (x in bytes) {
            crc = crc xor ((x.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x1021) and 0xFFFF else (crc shl 1) and 0xFFFF
            }
        }
        return crc
    }
}
