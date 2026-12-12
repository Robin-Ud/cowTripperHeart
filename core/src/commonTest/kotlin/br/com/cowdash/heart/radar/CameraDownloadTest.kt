package br.com.cowdash.heart.radar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CameraDownloadTest {
    private fun body(count: Int) =
        """{"r":[${List(count) { "[-20.0,-45.0,60,0]" }.joinToString(",")}]}""".encodeToByteArray()

    @Test
    fun `base com 5000 radares vale`() {
        val r = CameraDownload.validateDownload(body(5000)) as DownloadCheck.Valid
        assertEquals(5000, r.count)
    }

    @Test
    fun `base com menos de 5000 radares e recusada`() {
        val r = CameraDownload.validateDownload(body(4999)) as DownloadCheck.Rejected
        assertTrue(r.reason.contains("4999"), r.reason)
    }

    @Test
    fun `base com defeito e recusada`() {
        assertTrue(CameraDownload.validateDownload("<html>".encodeToByteArray()) is DownloadCheck.Rejected)
    }

    @Test
    fun `base maior que 8 milhoes de bytes e recusada`() {
        assertTrue(
            CameraDownload.validateDownload(ByteArray(8_000_001) { ' '.code.toByte() }) is DownloadCheck.Rejected,
        )
    }
}
