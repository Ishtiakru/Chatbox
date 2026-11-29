package com.example.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogoHopTest {

    private fun sample(step: Float = 5f): List<LogoHop.Frame> {
        val out = mutableListOf<LogoHop.Frame>()
        var t = 0f
        while (t < LogoHop.CYCLE_MS) {
            out += LogoHop.frameAt(t)
            t += step
        }
        return out
    }

    @Test
    fun mainLogoStartsHomeThenToursChatoxInRequestedOrder() {
        // C h a t (skip b) o x
        assertEquals(listOf(0, 1, 2, 3, 5, 6), LogoHop.PATH.toList())
        val stops = mutableListOf<Int>()
        for (f in sample()) {
            if (f.from == f.to && stops.lastOrNull() != f.to) stops += f.to
        }
        assertEquals(listOf(LogoHop.HOME, 0, 1, 2, 3, 5, 6), stops)
    }

    @Test
    fun homeIsFullSizeWithoutFaceAndLettersAreSmaller() {
        val home = LogoHop.frameAt(0f)
        assertEquals(LogoHop.HOME, home.from)
        assertEquals(1f, home.scale, 0.0001f)
        assertEquals(0f, home.eyesAlpha, 0.0001f)
        val onLetter = sample().first { it.from == it.to && it.to == 3 }
        assertEquals(LogoHop.LETTER_SCALE, onLetter.scale, 0.0001f)
        assertEquals(1f, onLetter.eyesAlpha, 0.0001f)
    }

    @Test
    fun hopsAreFastAndArcPeaksMidway() {
        assertTrue(LogoHop.HOP_MS <= 400)
        assertTrue(LogoHop.CYCLE_MS < 6_000)
        val firstHopStart = (LogoHop.HOME_MS + LogoHop.DROP_MS + LogoHop.REST_MS).toFloat()
        val mid = LogoHop.frameAt(firstHopStart + LogoHop.HOP_MS / 2f)
        assertEquals(0, mid.from)
        assertEquals(1, mid.to)
        assertEquals(1f, mid.lift, 0.01f)
    }

    @Test
    fun winksOnceOnX() {
        var shut = 0
        var wasShut = false
        for (f in sample()) {
            val isShut = f.eyeOpen < 0.05f
            if (isShut && !wasShut) {
                shut++
                assertEquals(6, f.to)
            }
            wasShut = isShut
        }
        assertEquals(1, shut)
    }

    @Test
    fun jumpsBackHomeAndLoops() {
        val end = LogoHop.frameAt(LogoHop.CYCLE_MS - 0.5f)
        assertEquals(LogoHop.HOME, end.to)
        assertEquals(1f, end.scale, 0.01f)
        assertEquals(LogoHop.frameAt(10f), LogoHop.frameAt(LogoHop.CYCLE_MS + 10f))
    }
}
