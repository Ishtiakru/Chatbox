package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SairaLinksTest {

    private fun links(text: String) = SairaLinks.split(text).filter { it.url != null }.map { it.text to it.url }

    @Test
    fun rawLinkStopsBeforeBengaliPunctuationAndLetters() {
        assertEquals(listOf("https://www.facebook.com" to "https://www.facebook.com"), links("ফেসবুক: https://www.facebook.com।"))
        assertEquals(listOf("https://www.google.com" to "https://www.google.com"), links("লিংক: https://www.google.comএ যান"))
    }

    @Test
    fun wwwGetsHttpsAndTrailingCommaIsDropped() {
        assertEquals(listOf("www.daraz.com.bd" to "https://www.daraz.com.bd"), links("Visit www.daraz.com.bd, then buy."))
    }

    @Test
    fun markdownLinkShowsLabelAndOpensUrl() {
        assertEquals(
            listOf("YouTube" to "https://www.youtube.com/results?search_query=bangla+song"),
            links("[YouTube](https://www.youtube.com/results?search_query=bangla+song) দেখো")
        )
    }

    @Test
    fun balancedBracketsStayInsideTheLink() {
        assertEquals(
            listOf("https://en.wikipedia.org/wiki/Dhaka_(city)" to "https://en.wikipedia.org/wiki/Dhaka_(city)"),
            links("Wiki https://en.wikipedia.org/wiki/Dhaka_(city).")
        )
        assertEquals(listOf("https://wa.me/8801712345678" to "https://wa.me/8801712345678"), links("(https://wa.me/8801712345678)"))
    }

    @Test
    fun emailAndPhone() {
        assertEquals(
            listOf("test.user@gmail.com" to "mailto:test.user@gmail.com", "tel:01712-345678" to "tel:01712345678"),
            links("mail test.user@gmail.com or tel:01712-345678!")
        )
    }

    @Test
    fun boldIsRenderedAndStrayStarsRemoved() {
        val pieces = SairaLinks.split("এটা **জরুরি** কথা **https://google.com**")
        assertTrue(pieces.any { it.bold && it.text == "জরুরি" })
        assertTrue(pieces.none { it.text.contains("**") })
        assertEquals(listOf("https://google.com" to "https://google.com"), pieces.filter { it.url != null }.map { it.text to it.url })
    }

    @Test
    fun unsafeSchemesAreNeverLinks() {
        assertNull(SairaLinks.normalize("intent://scan/#Intent;scheme=zxing;end"))
        assertNull(SairaLinks.normalize("javascript:alert(1)"))
        assertNull(SairaLinks.normalize("file:///sdcard/a.txt"))
        assertEquals("plain text only", SairaLinks.split("plain text only").single().text)
    }
}
