package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

// org.json (used to read the vision reply) is real only under Robolectric.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhotoFixTest {

    @Test
    fun understandsStraightenRequests() {
        assertTrue(PhotoFix.wantsStraighten("eta accurate soja kore dew"))
        assertTrue(PhotoFix.wantsStraighten("ছবিটা বাঁকা হয়ে গেছে, সোজা করে দাও"))
        assertTrue(PhotoFix.wantsStraighten("please straighten this page"))
        assertTrue(PhotoFix.wantsStraighten("picture er quality valo kore dao"))
        assertTrue(PhotoFix.wantsStraighten("document ta scan kore dew"))
        assertFalse(PhotoFix.wantsStraighten("eta ki likha ache?"))
        assertFalse(PhotoFix.wantsStraighten("what is in this photo"))
    }

    @Test
    fun parsesVisionCornersInAnyOrder() {
        val reply = "```json\n{\"kind\":\"document\",\"corners\":[[900,950],[100,50],[950,100],[50,900]],\"rotate\":0}\n```"
        val plan = PhotoFix.parsePlan(reply, 1000, 2000)!!
        assertTrue(plan.document)
        val q = plan.corners!!
        // tl, tr, br, bl
        assertEquals(100f, q[0], 0.5f); assertEquals(100f, q[1], 0.5f)
        assertEquals(950f, q[2], 0.5f); assertEquals(200f, q[3], 0.5f)
        assertEquals(900f, q[4], 0.5f); assertEquals(1900f, q[5], 0.5f)
        assertEquals(50f, q[6], 0.5f); assertEquals(1800f, q[7], 0.5f)
    }

    @Test
    fun rejectsTinyOrBrokenCornersButKeepsRotation() {
        val tiny = PhotoFix.parsePlan("{\"kind\":\"document\",\"corners\":[[0,0],[10,0],[10,10],[0,10]],\"rotate\":0}", 1000, 1000)!!
        assertNull(tiny.corners)
        val photo = PhotoFix.parsePlan("{\"kind\":\"photo\",\"corners\":[],\"rotate\":-4.5}", 800, 600)!!
        assertNull(photo.corners)
        assertEquals(-4.5f, photo.rotateDeg, 0.01f)
        assertNull(PhotoFix.parsePlan("sorry, I can't", 10, 10))
        assertEquals(0f, PhotoFix.parsePlan("{\"rotate\":170}", 10, 10)!!.rotateDeg, 0f)
    }

    @Test
    fun findsATiltedPageOnADarkTable() {
        val w = 200; val h = 240
        // page corners (tilted quadrilateral)
        val quad = floatArrayOf(40f, 30f, 170f, 50f, 155f, 215f, 25f, 195f)
        val px = IntArray(w * h) { 0xFF3A2A1E.toInt() } // wood
        for (y in 0 until h) for (x in 0 until w) if (inside(quad, x + 0.5f, y + 0.5f)) px[y * w + x] = 0xFFF2F0EA.toInt()
        val found = PhotoFix.detectDocument(px, w, h)
        assertNotNull(found)
        for (i in 0 until 8) assertTrue("corner $i: ${found!![i]} vs ${quad[i]}", abs(found[i] - quad[i]) <= 3f)
        val (ow, oh) = PhotoFix.outputSize(found!!)
        assertTrue(oh > ow) // portrait page stays portrait
    }

    @Test
    fun plainPictureHasNoPage() {
        val px = IntArray(100 * 100) { 0xFF808080.toInt() }
        assertNull(PhotoFix.detectDocument(px, 100, 100))
    }

    @Test
    fun levelCropIsInsideThePicture() {
        assertEquals(400 to 300, PhotoFix.innerRectAfterRotation(400, 300, 0f))
        val (w, h) = PhotoFix.innerRectAfterRotation(400, 300, 5f)
        assertTrue(w in 300..399 && h in 200..299)
    }

    @Test
    fun autoLevelsStretchesAFadedScan() {
        // faded paper: greys between 90 and 170
        val px = IntArray(1000) { i -> val v = 90 + (i % 81); (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
        val out = PhotoFix.autoLevels(px, perChannel = true)
        val lum = out.map { PhotoFix.luma(it) }
        assertTrue(lum.minOrNull()!! <= 5)
        assertTrue(lum.maxOrNull()!! >= 250)
        val sharp = PhotoFix.sharpen(out, 40, 25)
        assertEquals(out.size, sharp.size)
    }

    private fun inside(q: FloatArray, x: Float, y: Float): Boolean {
        var sign = 0
        for (i in 0 until 4) {
            val ax = q[i * 2]; val ay = q[i * 2 + 1]
            val bx = q[(i + 1) % 4 * 2]; val by = q[(i + 1) % 4 * 2 + 1]
            val c = (bx - ax) * (y - ay) - (by - ay) * (x - ax)
            val s = if (c >= 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }
}
