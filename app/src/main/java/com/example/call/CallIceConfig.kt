package com.example.call

/**
 * ICE servers for Chatbox calls.
 *
 * STUN (free, Google / Cloudflare) finds a direct phone-to-phone route, which works on
 * most Wi-Fi and many mobile networks. When both phones sit behind strict mobile-carrier
 * NATs a TURN relay is needed; the old free "Open Relay" TURN (openrelay.metered.ca) was
 * shut down (its DNS now points at 192.0.2.1 / 100::1), so it only made every call wait
 * for a 5 s gathering timeout. The admin can now set a working TURN server in the Admin
 * panel; it is stored in Firestore `settings/callConfig` and picked up by every phone.
 */
data class TurnServer(val urls: List<String>, val username: String, val password: String) {
    val usable: Boolean get() = urls.isNotEmpty()
}

object CallIceConfig {
    val STUN_URLS: List<String> = listOf(
        "stun:stun.l.google.com:19302",
        "stun:stun1.l.google.com:19302",
        "stun:stun2.l.google.com:19302",
        "stun:stun.cloudflare.com:3478"
    )

    /** Hosts known to be dead — ignored even if someone saves them. */
    private val DEAD_HOSTS = listOf("openrelay.metered.ca")

    /** Latest admin-configured TURN relay (null = none). */
    @Volatile
    var turn: TurnServer? = null

    const val MAX_URLS = 6

    /** Splits a pasted list (new lines, commas, spaces) into valid turn:/turns: URLs. */
    fun parseUrls(text: String): List<String> =
        text.split('\n', ',', ' ', '\t', ';')
            .map { it.trim() }
            .filter { it.startsWith("turn:") || it.startsWith("turns:") }
            .filter { u -> DEAD_HOSTS.none { u.contains(it) } }
            .filter { it.length <= 200 }
            .distinct()
            .take(MAX_URLS)
}
