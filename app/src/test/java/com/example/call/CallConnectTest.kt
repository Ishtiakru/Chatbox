package com.example.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallConnectTest {

    @Test
    fun deadOpenRelayIsGoneAndPastedTurnUrlsAreParsed() {
        assertTrue(CallIceConfig.STUN_URLS.none { "openrelay" in it })
        val parsed = CallIceConfig.parseUrls(
            "turn:global.relay.metered.ca:80\nturns:global.relay.metered.ca:443?transport=tcp, junk\n" +
                "turn:openrelay.metered.ca:80 turn:global.relay.metered.ca:80"
        )
        assertEquals(
            listOf("turn:global.relay.metered.ca:80", "turns:global.relay.metered.ca:443?transport=tcp"),
            parsed
        )
        assertTrue(CallIceConfig.parseUrls("").isEmpty())
        assertTrue(CallIceConfig.parseUrls((1..10).joinToString("\n") { "turn:h$it.example:3478" }).size <= CallIceConfig.MAX_URLS)
    }

    @Test
    fun sdpIsSentQuicklyInsteadOfWaitingForSlowServers() {
        // No TURN: as soon as the public address (srflx) is known, ~0.5 s.
        assertTrue(CallSignals.shouldKeepGathering(100, haveSrflx = true, haveRelay = false, turnConfigured = false))
        assertFalse(CallSignals.shouldKeepGathering(600, haveSrflx = true, haveRelay = false, turnConfigured = false))
        // With TURN: wait for the relay candidate, but not forever.
        assertTrue(CallSignals.shouldKeepGathering(600, haveSrflx = true, haveRelay = false, turnConfigured = true))
        assertFalse(CallSignals.shouldKeepGathering(300, haveSrflx = true, haveRelay = true, turnConfigured = true))
        assertFalse(CallSignals.shouldKeepGathering(2_100, haveSrflx = true, haveRelay = false, turnConfigured = true))
        // Hard cap (was 5 s per side).
        assertFalse(CallSignals.shouldKeepGathering(3_000, haveSrflx = false, haveRelay = false, turnConfigured = false))
    }

    @Test
    fun callInvitesSurviveSmallPhoneClockErrors() {
        assertTrue(CallSignals.isFreshCallInvite(0))
        assertTrue(CallSignals.isFreshCallInvite(-600_000)) // phone clock 10 min behind
        assertTrue(CallSignals.isFreshCallInvite(700_000))  // phone clock ~12 min ahead
        assertFalse(CallSignals.isFreshCallInvite(3_600_000)) // an hour-old invite never rings
    }

    @Test
    fun finishedCallsNeverRingAgain() {
        val finished = CallSignals.finishedCallIds(
            listOf("call_1|start|0", "call_1|missed|0", "call_2|start|1", "call_2|sdp|1|offer|0|1|abc", "call_3|end|0")
        )
        assertEquals(setOf("call_1", "call_3"), finished)
    }
}
