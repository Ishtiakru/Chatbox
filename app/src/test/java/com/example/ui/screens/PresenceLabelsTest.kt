package com.example.ui.screens

import com.example.data.model.ChatboxMessage
import com.example.data.model.messageSentAtMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresenceLabelsTest {
    @Test
    fun lastActiveLabel_formatsAgo() {
        val now = 1_764_345_600_000L
        assertEquals("Active just now", lastActiveLabel(now - 20_000L, now))
        assertEquals("Active 5m ago", lastActiveLabel(now - 5 * 60_000L, now))
        assertEquals("Active 2h ago", lastActiveLabel(now - 2 * 3_600_000L, now))
        assertEquals("Active 3d ago", lastActiveLabel(now - 3 * 86_400_000L, now))
    }

    @Test
    fun messageSentAt_prefersFieldThenId() {
        assertEquals(42L, messageSentAtMs(ChatboxMessage(id = "x", from = "me", text = "a", time = "", sentAtMs = 42L)))
        assertEquals(
            1_764_345_600_123L,
            messageSentAtMs(ChatboxMessage(id = "msg_1764345600123_4821", from = "me", text = "a", time = ""))
        )
        assertEquals(0L, messageSentAtMs(ChatboxMessage(id = "live_Ab3kPq9", from = "them", text = "a", time = "")))
    }

    @Test
    fun messageTimeLabel_todayIsJustTime() {
        val now = System.currentTimeMillis()
        val label = messageTimeLabel(now, now)
        assertTrue(label, label.contains(":") && !label.startsWith("Yesterday"))
        assertTrue(messageTimeLabel(now - 86_400_000L - 60_000L, now).let { it.startsWith("Yesterday") || it.contains(" ") })
    }
}
