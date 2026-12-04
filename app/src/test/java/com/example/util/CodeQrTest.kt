package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeQrTest {

    private val code = CodeQr("Ishtiakru/Chatbox", "1.0.0.174", 274, "1f613b2c0ffee1234567890abcdef1234567890a")

    @Test
    fun payloadRoundTrips() {
        val parsed = CodeQr.parse(code.encode())
        assertEquals(code, parsed)
        assertEquals("https://github.com/Ishtiakru/Chatbox/archive/1f613b2c0ffee1234567890abcdef1234567890a.zip", parsed!!.zipUrl)
        assertEquals("1f613b2", parsed.shortSha)
    }

    @Test
    fun foreignOrBrokenQrIsNotChatboxCode() {
        assertNull(CodeQr.parse("https://wa.me/qr/ABCDEF"))
        assertNull(CodeQr.parse("CHATBOX-CODE|v1|repo=bad repo|ver=1"))
        assertNull(CodeQr.parse(null))
        // unknown commit → ZIP of main
        assertEquals("https://github.com/a/b/archive/main.zip", CodeQr("a/b", "1", 1, "").zipUrl)
    }

    @Test
    fun qrImageEncodesAndDecodes() {
        val m = QrCodes.matrix(code.encode(), 400)
        val px = QrCodes.pixels(m)
        val text = QrCodes.decode(px, m.width, m.height)
        assertEquals(code.encode(), text)
    }

    @Test
    fun qrWithLogoInTheMiddleStillDecodes() {
        val m = QrCodes.matrix(code.encode(), 400)
        val px = QrCodes.pixels(m)
        // paint a white "logo" box over the centre ~20% (level-H error correction covers it)
        val w = m.width
        val c0 = (w * 0.40).toInt()
        val c1 = (w * 0.60).toInt()
        for (y in c0 until c1) for (x in c0 until c1) px[y * w + x] = 0xFFFFFFFF.toInt()
        assertEquals(code.encode(), QrCodes.decode(px, w, m.height))
    }

    @Test
    fun blankPictureHasNoQr() {
        val px = IntArray(200 * 200) { 0xFFFFFFFF.toInt() }
        assertNull(QrCodes.decode(px, 200, 200))
        assertTrue(code.encode().length < 200) // tiny payload → big, easy-to-scan modules
    }
}
