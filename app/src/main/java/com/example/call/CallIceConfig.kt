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
data class TurnServer(
    val urls: List<String>,
    val username: String,
    val password: String,
    /** Optional credentials API (metered.ca: https://<app>.metered.live/api/v1/turn/credentials?apiKey=…). */
    val apiUrl: String = ""
) {
    val usable: Boolean get() = urls.isNotEmpty() || apiUrl.isNotBlank()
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

    /** Fresh servers fetched from [TurnServer.apiUrl] (null = not fetched / failed). */
    @Volatile
    var fetched: TurnServer? = null
    @Volatile
    private var fetchedFrom: String = ""
    @Volatile
    private var fetchedAt: Long = 0L
    private const val FETCH_TTL_MS = 6 * 60 * 60 * 1000L

    /** What a call should use right now: API-fetched servers first, else the saved ones. */
    fun effective(): TurnServer? {
        val t = turn ?: return null
        val f = fetched?.takeIf { fetchedFrom == t.apiUrl && t.apiUrl.isNotBlank() && it.urls.isNotEmpty() }
        return f ?: t.takeIf { it.urls.isNotEmpty() }
    }

    /** Downloads fresh credentials from the API URL (cached for 6 h). Safe to call often. */
    suspend fun refresh(force: Boolean = false): TurnServer? {
        val t = turn ?: return null
        if (t.apiUrl.isBlank()) return effective()
        val fresh = fetchedFrom == t.apiUrl && System.currentTimeMillis() - fetchedAt < FETCH_TTL_MS && fetched != null
        if (fresh && !force) return effective()
        val r = fetchIce(t.apiUrl)
        if (r != null) {
            fetched = r; fetchedFrom = t.apiUrl; fetchedAt = System.currentTimeMillis()
        }
        return effective()
    }

    /** GET the credentials API and parse its iceServers JSON. Null on any failure. */
    suspend fun fetchIce(apiUrl: String): TurnServer? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val conn = java.net.URL(apiUrl).openConnection() as java.net.HttpURLConnection
            try {
                conn.connectTimeout = 8_000
                conn.readTimeout = 8_000
                conn.setRequestProperty("Accept", "application/json")
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                parsePasted(body)?.takeIf { it.urls.isNotEmpty() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private val TURN_URL_RE = Regex("""turns?:[A-Za-z0-9.\-_\[\]:]+(?:\?transport=(?:udp|tcp))?""")
    private val USER_RE = Regex("""["']?username["']?\s*[:=]\s*["']([^"'\s]{1,200})["']""", RegexOption.IGNORE_CASE)
    private val PASS_RE = Regex("""["']?(?:credential|password)["']?\s*[:=]\s*["']([^"'\s]{1,200})["']""", RegexOption.IGNORE_CASE)
    private val API_RE = Regex("""https://[A-Za-z0-9.\-]+/api/v1/turn/credentials\?apiKey=[A-Za-z0-9_\-]+""")

    /**
     * Understands whatever the admin pastes from a TURN provider: the dashboard's
     * "iceServers" code snippet / JSON, a credentials API link, or plain URL lines.
     * Null = nothing usable found.
     */
    fun parsePasted(text: String): TurnServer? {
        if (text.isBlank()) return null
        val api = API_RE.find(text)?.value.orEmpty().take(300)
        val urls = TURN_URL_RE.findAll(text).map { it.value }
            .filter { u -> DEAD_HOSTS.none { u.contains(it) } }
            .filter { it.length <= 200 }
            .distinct().take(MAX_URLS).toList()
        val user = USER_RE.find(text)?.groupValues?.get(1).orEmpty()
        val pass = PASS_RE.find(text)?.groupValues?.get(1).orEmpty()
        return TurnServer(urls, user, pass, api).takeIf { it.usable }
    }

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
