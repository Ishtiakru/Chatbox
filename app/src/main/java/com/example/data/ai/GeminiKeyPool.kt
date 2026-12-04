package com.example.data.ai

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.example.data.repository.FirebaseProviders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Firestore-managed pool of Gemini API keys ("300/400 APIs, one limit ends →
 * the next API takes over").
 *
 * Keys live in `settings/aiKeyPool` (array field `keys`) inside the app's
 * Firestore database, so the pool can be grown or replaced WITHOUT rebuilding
 * the app: sync the document (see .github/workflows/sync-keypool.yml) and every
 * installed APK picks the new keys up within minutes.
 *
 * Per-key cooldowns are device-local: a key that hits its free-tier quota is
 * cooled down here and skipped until the cooldown expires; when every key is
 * cooling the provider delegates to the Firebase AI Logic fallback, so the
 * user-visible behavior stays "always answers, never an error".
 */
class GeminiKeyPool(context: Context?) {

    private val appContext: Context? = context?.applicationContext
        ?: runCatching { com.google.firebase.FirebaseApp.getInstance().applicationContext }.getOrNull()

    private val prefs: SharedPreferences? = appContext?.let { ctx ->
        runCatching {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull()
    }

    private val cursor = AtomicInteger(0)
    private val refreshScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedKeys: List<String>? = null

    @Volatile
    private var loadedAtMs: Long = 0L

    /** Keys that are present and not cooling right now, load-balanced round-robin. */
    suspend fun availableKeys(): List<String> = withContext(Dispatchers.IO) {
        val keys = ensureLoaded()
        val cooling = coolingMap()
        val now = System.currentTimeMillis()
        val turn = cursor.getAndIncrement()
        // Every key parked on this device (stale cooldowns): trying them beats a dead Saira.
        KeyRotation.order(keys, cooling, now, turn).ifEmpty { KeyRotation.order(keys, emptyMap(), now, turn) }
    }

    fun markCooling(key: String, durationMs: Long) {
        val editor = prefs?.edit() ?: return
        editor.putLong(hashOf(key), System.currentTimeMillis() + durationMs).apply()
        Log.w(TAG, "Gemini key ${key.take(6)}… cooled for ${durationMs / 1000}s")
    }

    /** Force a reload on the next call (used after an explicit sync). */
    fun invalidate() {
        cachedKeys = null
        loadedAtMs = 0L
    }

    private suspend fun ensureLoaded(): List<String> {
        val now = System.currentTimeMillis()
        val cached = cachedKeys
        if (cached != null && (now - loadedAtMs) < CACHE_TTL_MS) return cached
        // Never make a reply wait on Firestore: serve the stale/bundled pool
        // immediately and refresh in the background.
        val instant = cached?.takeIf { it.isNotEmpty() } ?: bundledKeys().takeIf { it.isNotEmpty() }
        if (instant != null) {
            if (cachedKeys == null) cachedKeys = instant
            loadedAtMs = now
            refreshScope.launch {
                val fresh = runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(15_000L) { fetchFromFirestore() }
                }.getOrNull()
                if (!fresh.isNullOrEmpty()) {
                    AiDiagnostics.lastKeyCount = fresh.size
                    cachedKeys = fresh
                    loadedAtMs = System.currentTimeMillis()
                }
            }
            return instant
        }
        val freshResult = runCatching { kotlinx.coroutines.withTimeoutOrNull(5_000L) { fetchFromFirestore() } }
        freshResult.exceptionOrNull()?.let {
            Log.w(TAG, "Key pool read failed", it)
            AiDiagnostics.report("keyPoolRead", it)
        }
        val fresh = freshResult.getOrNull()
        if (fresh != null && fresh.isNotEmpty()) {
            AiDiagnostics.lastKeyCount = fresh.size
            cachedKeys = fresh
            loadedAtMs = now
            return fresh
        }
        // Firestore unreadable (signed-out user, rules, offline): keep serving the
        // last known pool, else the pool bundled into the APK at release time.
        if (!cached.isNullOrEmpty()) return cached
        val bundled = bundledKeys()
        if (bundled.isNotEmpty()) {
            AiDiagnostics.lastKeyCount = bundled.size
            cachedKeys = bundled
            loadedAtMs = now - CACHE_TTL_MS + BUNDLED_RETRY_MS
        }
        return bundled
    }

    @Volatile
    private var bundledCache: List<String>? = null

    /** Keys baked into assets/ by release-apk.yml (XOR + base64, never in git). */
    private fun bundledKeys(): List<String> {
        bundledCache?.let { return it }
        val ctx = appContext ?: return emptyList()
        val keys = runCatching {
            val encoded = ctx.assets.open(BUNDLED_ASSET).bufferedReader().use { it.readText() }.trim()
            BundledKeyCodec.decode(encoded)
        }.getOrElse { emptyList() }
        if (keys.isNotEmpty()) Log.i(TAG, "Using ${keys.size} bundled Gemini key(s)")
        bundledCache = keys
        return keys
    }

    private suspend fun fetchFromFirestore(): List<String>? {
        val ctx = appContext ?: return null
        val snap = FirebaseProviders.firestore(ctx)
            .collection("settings")
            .document(DOC_ID)
            .get()
            .await()
        if (!snap.exists()) {
            Log.i(TAG, "settings/$DOC_ID not present yet — key pool empty")
            return emptyList()
        }
        val raw = snap.get("keys")
        val keys = (raw as? List<*>).orEmpty()
            .filterIsInstance<String>()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        Log.i(TAG, "Loaded ${keys.size} Gemini key(s) from settings/$DOC_ID")
        return keys
    }

    private fun coolingMap(): Map<String, Long> {
        val p = prefs ?: return emptyMap()
        val out = HashMap<String, Long>()
        for ((k, v) in p.all) {
            if (v is Long) out[k] = v
        }
        return out
    }

    private fun hashOf(key: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val TAG = "GeminiKeyPool"
        const val DOC_ID = "aiKeyPool"
        private const val PREFS_NAME = "chatbox_gemini_key_cooldowns"
        private const val CACHE_TTL_MS = 5 * 60_000L
        private const val BUNDLED_RETRY_MS = 60_000L
        const val BUNDLED_ASSET = "saira_pool.dat"

        /** Quota (429 / daily-limit) errors: skip the key for a while. */
        const val QUOTA_COOLDOWN_MS = 10 * 60_000L

        /** Invalid / revoked keys: park for a day. */
        const val DEAD_KEY_COOLDOWN_MS = 24 * 60 * 60_000L

        /** 403 permission answers can be temporary (API being enabled, region hiccup): 1 hour. */
        const val PERMISSION_COOLDOWN_MS = 60 * 60_000L
    }
}

/**
 * Pure rotation logic (unit-testable, no Android deps): drop cooling keys and
 * rotate the remaining ones so load spreads across the whole pool.
 */
object KeyRotation {
    fun order(
        keys: List<String>,
        cooling: Map<String, Long>,
        now: Long,
        cursor: Int
    ): List<String> {
        val available = keys.filter { (cooling[it] ?: 0L) <= now }
        if (available.isEmpty()) return emptyList()
        val size = available.size
        val start = ((cursor % size) + size) % size
        return available.drop(start) + available.take(start)
    }
}

/** Light obfuscation for the APK-bundled pool (not encryption — deters casual grep). */
object BundledKeyCodec {
    private val MASK = "chatbox-saira-pool".toByteArray()

    fun decode(encoded: String): List<String> {
        if (encoded.isBlank()) return emptyList()
        val raw = java.util.Base64.getDecoder().decode(encoded.replace(Regex("\\s+"), ""))
        val plain = ByteArray(raw.size) { i -> (raw[i].toInt() xor MASK[i % MASK.size].toInt()).toByte() }
        return String(plain, Charsets.UTF_8).lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }.distinct()
    }

    fun encode(keys: List<String>): String {
        val plain = keys.joinToString("\n").toByteArray(Charsets.UTF_8)
        val out = ByteArray(plain.size) { i -> (plain[i].toInt() xor MASK[i % MASK.size].toInt()).toByte() }
        return java.util.Base64.getEncoder().encodeToString(out)
    }
}
