package com.example.call

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnPasteTest {

    @Test
    fun meteredDashboardSnippetIsUnderstood() {
        val snippet = """
            var myPeerConnection = new RTCPeerConnection({
              iceServers: [
                  { urls: "stun:stun.relay.metered.ca:80" },
                  { urls: "turn:global.relay.metered.ca:80", username: "a1b2c3d4", credential: "Xy9/kLm+Q" },
                  { urls: "turn:global.relay.metered.ca:80?transport=tcp", username: "a1b2c3d4", credential: "Xy9/kLm+Q" },
                  { urls: "turn:global.relay.metered.ca:443", username: "a1b2c3d4", credential: "Xy9/kLm+Q" },
                  { urls: "turns:global.relay.metered.ca:443?transport=tcp", username: "a1b2c3d4", credential: "Xy9/kLm+Q" },
              ],
            });
        """.trimIndent()
        val t = CallIceConfig.parsePasted(snippet)!!
        assertEquals(4, t.urls.size)
        assertEquals("turn:global.relay.metered.ca:80?transport=tcp", t.urls[1])
        assertEquals("turns:global.relay.metered.ca:443?transport=tcp", t.urls[3])
        assertEquals("a1b2c3d4", t.username)
        assertEquals("Xy9/kLm+Q", t.password)
        assertTrue(t.usable)
    }

    @Test
    fun apiJsonAndApiLinkAreUnderstood() {
        val json = """[{"urls":"stun:stun.relay.metered.ca:80"},{"urls":"turn:a.relay.metered.ca:80","username":"u","credential":"p"}]"""
        val t = CallIceConfig.parsePasted(json)!!
        assertEquals(listOf("turn:a.relay.metered.ca:80"), t.urls)
        assertEquals("u", t.username); assertEquals("p", t.password)

        val link = CallIceConfig.parsePasted("fetch(\"https://chatbox.metered.live/api/v1/turn/credentials?apiKey=abc_123-XYZ\")")!!
        assertEquals("https://chatbox.metered.live/api/v1/turn/credentials?apiKey=abc_123-XYZ", link.apiUrl)
        assertTrue(link.urls.isEmpty())
        assertTrue(link.usable)
    }

    @Test
    fun junkAndDeadServersAreIgnored() {
        assertNull(CallIceConfig.parsePasted("hello world"))
        assertNull(CallIceConfig.parsePasted("turn:openrelay.metered.ca:80"))
        assertNull(CallIceConfig.parsePasted(""))
    }

    @Test
    fun effectivePrefersSavedUrlsWithoutApi() {
        val saved = TurnServer(listOf("turn:x.example:3478"), "u", "p")
        CallIceConfig.turn = saved
        assertEquals(saved, CallIceConfig.effective())
        CallIceConfig.turn = TurnServer(emptyList(), "", "", "https://x.metered.live/api/v1/turn/credentials?apiKey=k")
        assertNull(CallIceConfig.effective()) // nothing fetched yet
        CallIceConfig.turn = null
    }
}
