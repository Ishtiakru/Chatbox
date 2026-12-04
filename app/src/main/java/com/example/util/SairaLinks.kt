package com.example.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Finds tappable links in Saira's answers and opens them safely.
 *
 * Handles raw links (https://…, www.…), markdown links ([label](https://…)), e-mail addresses,
 * tel: / mailto: links and **bold** markers. Trailing punctuation the AI glues onto a link
 * (".", ",", ")", "।", quotes, **) is cut off so the link never opens to an error page.
 */
object SairaLinks {

    /** One piece of an answer: plain text, or a link ([url] is what gets opened). */
    data class Piece(val text: String, val url: String? = null, val bold: Boolean = false)

    private val MD_LINK = Regex("""\[([^\]\n]{1,200})]\(\s*((?:https?://|www\.|mailto:|tel:)[^\s)]+)\s*\)""")
    private val RAW = Regex(
        """(?i)\b(?:https?://[^\s<>"'`\u0980-\u09FF]+|www\.[a-z0-9-]+(?:\.[a-z0-9-]+)+[^\s<>"'`\u0980-\u09FF]*|mailto:[^\s<>"'`]+|tel:\+?[0-9][0-9\- ]{4,}[0-9]|[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,})"""
    )
    private val BOLD = Regex("""\*\*([^*\n]{1,300})\*\*""")
    private const val TRAILING = ".,;:!?)]}>\"'`*।’”»"

    /** Splits [text] into plain / bold / link pieces, in order. */
    fun split(text: String): List<Piece> {
        val out = mutableListOf<Piece>()
        var i = 0
        while (i < text.length) {
            val md = MD_LINK.find(text, i)
            val raw = RAW.find(text, i)
            val next = listOfNotNull(md, raw).minByOrNull { it.range.first }
            if (next == null) {
                addPlain(out, text.substring(i))
                break
            }
            if (next.range.first > i) addPlain(out, text.substring(i, next.range.first))
            if (next === md) {
                val url = normalize(md.groupValues[2])
                if (url != null) out += Piece(md.groupValues[1].trim('*'), url) else addPlain(out, md.value)
                i = md.range.last + 1
            } else {
                var token = next.value
                while (token.isNotEmpty() && token.last() in TRAILING && !balancedParen(token)) token = token.dropLast(1)
                val url = normalize(token)
                if (url != null && token.isNotEmpty()) {
                    out += Piece(token, url)
                    i = next.range.first + token.length
                } else {
                    addPlain(out, next.value)
                    i = next.range.last + 1
                }
            }
        }
        return out.filter { it.text.isNotEmpty() }
    }

    /** "( … )" inside wiki-style links must keep its closing bracket. */
    private fun balancedParen(token: String): Boolean =
        token.endsWith(")") && token.count { it == '(' } >= token.count { it == ')' }

    private fun addPlain(out: MutableList<Piece>, s: String) {
        var i = 0
        for (m in BOLD.findAll(s)) {
            if (m.range.first > i) out += Piece(s.substring(i, m.range.first).replace("**", ""))
            out += Piece(m.groupValues[1], bold = true)
            i = m.range.last + 1
        }
        if (i < s.length) out += Piece(s.substring(i).replace("**", ""))
    }

    /** A link the phone can open, or null when it isn't one. */
    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        val t = if (balancedParen(trimmed)) trimmed else trimmed.trimEnd(*TRAILING.toCharArray())
        if (t.isEmpty()) return null
        val low = t.lowercase()
        return when {
            low.startsWith("https://") || low.startsWith("http://") -> t.takeIf { it.length > low.indexOf("://") + 4 }
            low.startsWith("www.") -> "https://$t"
            low.startsWith("mailto:") -> t
            low.startsWith("tel:") -> "tel:" + t.substring(4).filter { it.isDigit() || it == '+' }
            Regex("""^[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,}$""", RegexOption.IGNORE_CASE).matches(t) -> "mailto:$t"
            else -> null // intent:, javascript:, file: … are never opened
        }
    }

    /**
     * Opens [url] straight in the right place: the site in the browser, or the site's own app
     * when it is installed (YouTube, Facebook, WhatsApp, Play Store…); tel: opens the dialer.
     * Never crashes — if nothing can open it, the link is copied and the user is told.
     */
    fun open(context: Context, url: String) {
        val target = normalize(url) ?: run {
            copy(context, url)
            return
        }
        val uri = Uri.parse(target)
        val intent = when (uri.scheme?.lowercase()) {
            "tel" -> Intent(Intent.ACTION_DIAL, uri)
            "mailto" -> Intent(Intent.ACTION_SENDTO, uri)
            else -> Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
        // No default handler: let the user pick any app that can open it.
        try {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), "Open link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {
        }
        copy(context, target)
    }

    private fun copy(context: Context, text: String) {
        runCatching {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                ?.setPrimaryClip(ClipData.newPlainText("link", text))
            Toast.makeText(context, "লিংকটা খোলার মতো অ্যাপ নেই — কপি করে রাখা হয়েছে", Toast.LENGTH_LONG).show()
        }
    }
}
