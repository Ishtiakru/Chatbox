package com.example.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoHopTest {

    @Test
    fun hopsAcrossChatoxInRequestedOrder() {
        // C h a t (skip b) o x
        assertEquals(listOf(0, 1, 2, 3, 5, 6), LogoHop.PATH.toList())
        val landings = mutableListOf<Int>()
        var t = 0f
        while (t < LogoHop.CYCLE_MS) {
            val f = LogoHop.frameAt(t)
            if (f.from == f.to && landings.lastOrNull() != f.to) landings += f.to
            t += 5f
        }
        assertEquals(listOf(1, 2, 3, 5, 6), landings)
    }

    @Test
    fun startsOnCAndIsFast() {
        val start = LogoHop.frameAt(0f)
        assertEquals(0, start.from)
        assertEquals(0f, start.lift, 0.0001f)
        assertTrue("each hop should be quick", LogoHop.HOP_MS <= 400)
        assertTrue("whole loop under 5 s", LogoHop.CYCLE_MS < 5_000)
    }

    @Test
    fun arcPeaksMidHopAndLandsOnLetters() {
        val mid = LogoHop.frameAt(LogoHop.HOP_MS / 2f)
        assertEquals(1f, mid.lift, 0.01f)
        val landed = LogoHop.frameAt(LogoHop.HOP_MS + 1f)
        assertEquals(0f, landed.lift, 0.0001f)
        assertEquals(1, landed.to)
    }

    @Test
    fun winksOnceOnX() {
        var shut = 0
        var wasShut = false
        var t = 0f
        while (t < LogoHop.CYCLE_MS) {
            val f = LogoHop.frameAt(t)
            val isShut = f.eyeOpen < 0.05f
            if (isShut && !wasShut) {
                shut++
                assertEquals(6, f.to) // on the "x"
            }
            wasShut = isShut
            t += 5f
        }
        assertEquals(1, shut)
    }

    @Test
    fun loopsBackToC() {
        val end = LogoHop.frameAt(LogoHop.CYCLE_MS - 0.5f)
        assertEquals(0, end.to)
        assertEquals(LogoHop.frameAt(10f), LogoHop.frameAt(LogoHop.CYCLE_MS + 10f))
    }
}
