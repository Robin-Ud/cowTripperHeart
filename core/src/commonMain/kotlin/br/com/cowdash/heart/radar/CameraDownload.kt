package br.com.cowdash.heart.radar

/** Resultado de conferir a base de radares baixada: a contagem, ou o motivo legível da recusa. */
internal sealed interface DownloadCheck {
    class Valid(
        val count: Int,
    ) : DownloadCheck

    class Rejected(
        val reason: String,
    ) : DownloadCheck
}

/** Regras para aceitar a base de radares baixada do site. */
internal object CameraDownload {
    private const val MAX_BYTES = 8_000_000
    private const val MIN_CAMERAS = 5000

    /**
     * Confere a base baixada antes de guardá-la: até 8 000 000 bytes, JSON válido e pelo menos 5000 radares
     * (menos que isso é base suspeita e a atual fica).
     */
    fun validateDownload(body: ByteArray): DownloadCheck {
        if (body.size > MAX_BYTES) return DownloadCheck.Rejected("base grande demais (${body.size} bytes)")
        val parsed = CameraBase.parse(body.decodeToString()) ?: return DownloadCheck.Rejected("base com defeito")
        if (parsed.size < MIN_CAMERAS) return DownloadCheck.Rejected("base suspeita, só ${parsed.size} radares")
        return DownloadCheck.Valid(parsed.size)
    }
}
