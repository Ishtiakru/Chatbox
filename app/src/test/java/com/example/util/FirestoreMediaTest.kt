package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreMediaTest {
    @Test
    fun recognisesOwnMediaLinks() {
        assertTrue(FirestoreMedia.isMediaUrl("https://media.chatbox.app/AbCdEf0123456789xyz.jpg"))
        assertFalse(FirestoreMedia.isMediaUrl("https://files.catbox.moe/abc123.jpg"))
        assertFalse(FirestoreMedia.isMediaUrl(null))
        assertFalse(FirestoreMedia.isMediaUrl(""))
    }

    @Test
    fun extractsDocumentId() {
        assertEquals("AbCdEf0123456789xyz", FirestoreMedia.idOf("https://media.chatbox.app/AbCdEf0123456789xyz.jpg"))
        assertEquals("AbCdEf0123456789xyz", FirestoreMedia.idOf("https://media.chatbox.app/AbCdEf0123456789xyz.m4a?x=1"))
        assertNull(FirestoreMedia.idOf("https://media.chatbox.app/../secret.jpg"))
        assertNull(FirestoreMedia.idOf("https://files.catbox.moe/AbCdEf0123456789xyz.jpg"))
    }
}
