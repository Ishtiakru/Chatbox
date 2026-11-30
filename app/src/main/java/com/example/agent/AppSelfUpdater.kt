package com.example.agent

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-app update CHECKER + browser handoff.
 *
 * Play Protect's enhanced fraud protection hard-blocks sideloaded APKs that can
 * install other apps (REQUEST_INSTALL_PACKAGES / in-app PackageInstaller), so this
 * class deliberately contains NO install capability. It checks GitHub for a newer
 * release and, when the user presses Update, opens the APK's download page in the
 * browser — Android's own installer then handles the install (user-initiated).
 */
object AppSelfUpdater {
    private const val TAG = "AppSelfUpdater"

    /** idle | checking | uptodate | opened | error:<msg> */
    private val _state = MutableStateFlow("idle")
    val state: StateFlow<String> = _state.asStateFlow()

    /** Newest GitHub release seen by [refreshLatest] — drives the green update button for every user. */
    private val _latest = MutableStateFlow<GitHubRelease?>(null)
    val latest: StateFlow<GitHubRelease?> = _latest.asStateFlow()
    @Volatile private var lastCheckAt = 0L

    /**
     * Asks GitHub (public, no token) for the newest release. Cached for 10 minutes
     * unless [force]. Never throws; returns the last known release on failure.
     */
    suspend fun refreshLatest(force: Boolean = false): GitHubRelease? {
        val now = System.currentTimeMillis()
        if (!force && _latest.value != null && now - lastCheckAt < 10 * 60_000L) return _latest.value
        GitHubClient(null).latestRelease()
            .onSuccess { rel ->
                lastCheckAt = now
                if (buildNumberOf(rel.tag) > 0) _latest.value = rel
            }
            .onFailure { Log.w(TAG, "latest release check failed: ${it.message}") }
        return _latest.value
    }

    /** True when GitHub has a build newer than the one installed. */
    fun hasNewerRelease(release: GitHubRelease? = _latest.value): Boolean =
        release != null && buildNumberOf(release.tag) > installedBuildNumber()

    fun installedBuildNumber(): Int =
        BuildConfig.VERSION_NAME.substringAfterLast('.').toIntOrNull() ?: 0

    fun buildNumberOf(tag: String): Int = tag.substringAfterLast('.').toIntOrNull() ?: 0

    /** Full edition = the build that declares Saira's keep-alive service. */
    fun isFullEdition(context: Context): Boolean = runCatching {
        context.packageManager.getServiceInfo(
            ComponentName(context, "com.example.saira.SairaKeepAliveService"), 0
        )
        true
    }.getOrDefault(false)

    /** Picks the right APK for this edition from a release's assets. */
    fun pickAsset(context: Context, release: GitHubRelease): String? {
        val full = isFullEdition(context)
        return if (full) {
            release.assets["chatbox-full.apk"]
                ?: release.assets.entries.firstOrNull { it.key.endsWith("-full.apk") }?.value
        } else {
            release.assets.entries.firstOrNull {
                it.key.startsWith("chatbox-v") && it.key.endsWith(".apk") && !it.key.endsWith("-full.apk")
            }?.value
        }
    }

    /**
     * Direct download URL for this edition's APK in a release. Falls back to the
     * stable GitHub download address when the asset map carries no URL.
     */
    fun updateDownloadUrl(context: Context, release: GitHubRelease): String? {
        pickAsset(context, release)?.takeIf { it.isNotBlank() }?.let { return it }
        val tag = release.tag.trim().removePrefix("v")
        return if (isFullEdition(context)) {
            "https://github.com/Ishtiakru/Chatbox/releases/latest/download/chatbox-full.apk"
        } else {
            "https://github.com/Ishtiakru/Chatbox/releases/download/v$tag/chatbox-v$tag.apk"
        }
    }

    /**
     * Opens the APK download page for [release] in the browser so Android's own
     * installer handles the update (user-initiated — never an in-app install).
     * @return human-readable result (Bengali).
     */
    fun openUpdateInBrowser(context: Context, release: GitHubRelease): String {
        _state.value = "checking"
        val latest = buildNumberOf(release.tag)
        val mine = installedBuildNumber()
        if (!hasNewerRelease(release)) {
            _state.value = "uptodate"
            return "আপনি সর্বশেষ ভার্সনেই আছেন (v${BuildConfig.VERSION_NAME})।"
        }
        val url = updateDownloadUrl(context, release) ?: run {
            _state.value = "error:asset"
            return "রিলিজ ${release.tag}-এ APK ফাইল পাইনি।"
        }
        _latest.value = release
        lastCheckAt = System.currentTimeMillis()
        val opened = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
        _state.value = if (opened) "opened" else "error:browser"
        return if (opened) {
            "নতুন ভার্সন v${release.tag} ডাউনলোড পেজে খুলছি — সেখানে ইনস্টল করুন।"
        } else {
            "ডাউনলোড পেজ খুলতে পারিনি: $url"
        }
    }

    /** Convenience wrapper using the cached newest release (refreshes once if unknown). */
    suspend fun openLatestInBrowser(context: Context): String {
        val release = _latest.value ?: refreshLatest(force = true) ?: run {
            _state.value = "error:check"
            return "নতুন ভার্সন খুঁজতে পারিনি — ইন্টারনেট চেক করে আবার চাপুন।"
        }
        return openUpdateInBrowser(context, release)
    }
}

/** After an update finishes (installed by the system installer), tell the user the new version is ready. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runCatching {
            com.example.util.ChatboxNotifier.notifyMessage(
                context,
                "app_updated",
                "Chatbox আপডেট হয়েছে",
                "নতুন ভার্সন v${BuildConfig.VERSION_NAME} তৈরি — খুলতে ট্যাপ করুন"
            )
        }
    }
}
