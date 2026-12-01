package com.example.agent

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * In-app updater: downloads the newest signed release APK inside the app and hands
 * it to Android's own system installer.
 *
 * Play Protect's enhanced fraud protection hard-blocks sideloaded APKs that can
 * install other apps, so this class deliberately contains NO install capability:
 * no REQUEST_INSTALL_PACKAGES, no PackageInstaller. The APK is downloaded to the
 * app cache, verified, and opened in the system installer — the user taps Install
 * there (one tap, user-initiated).
 */
object AppSelfUpdater {
    private const val TAG = "AppSelfUpdater"
    private const val FILE_PROVIDER = "com.aistudio.chatbox.kxmpzq.fileprovider"
    private val watchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** idle | checking | downloading:<pct> | ready | uptodate | error:<msg> */
    private val _state = MutableStateFlow("idle")
    val state: StateFlow<String> = _state.asStateFlow()

    /** Human-readable (Bengali) rendering of a state value, for UI callers. */
    fun stateMessage(state: String): String = when {
        state == "idle" -> ""
        state == "checking" -> "নতুন ভার্সন খুঁজছি…"
        state == "uptodate" -> "সর্বশেষ ভার্সন"
        state == "ready" -> "ডাউনলোড হয়েছে — ইনস্টল বাটন চাপুন"
        state.startsWith("downloading:") ->
            "ডাউনলোড হচ্ছে… ${state.substringAfter(":").toIntOrNull() ?: 0}%"
        state == "error:installer" ->
            "ডাউনলোড হয়েছে, কিন্তু ইনস্টলার খুলতে পারিনি — ম্যানুয়ালি ইনস্টল করতে GitHub রিলিজ থেকে APK নিন"
        state == "error:install_not_done" ->
            "ইনস্টল হয়নি — সিস্টেম ইনস্টলারে Install চাপলেও বাধা হয়েছে। " +
                "চেষ্টা করুন: আগে Chatbox আনইনস্টল করুন → Settings → Security → Play Protect-এ 'Pause' → " +
                "আবার Update চাপুন (ইনস্টল হবে) → হয়ে গেলে Play Protect আবার চালু করুন"
        state.startsWith("error:") -> "ত্রুটি: ${state.substringAfter(":").take(80)}"
        else -> state
    }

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
     * Checks GitHub for a newer release, downloads it inside the app and opens the
     * system installer for the user to tap Install.
     * @return human-readable result (Bengali).
     */
    suspend fun updateToLatest(context: Context, force: Boolean = false): String {
        _state.value = "checking"
        val release = GitHubClient(null).latestRelease().getOrElse {
            _state.value = "error:${it.message}"
            return "নতুন ভার্সন খুঁজতে পারিনি — ইন্টারনেট চেক করে আবার চাপুন।"
        }
        if (buildNumberOf(release.tag) > 0) {
            _latest.value = release
            lastCheckAt = System.currentTimeMillis()
        }
        val latest = buildNumberOf(release.tag)
        val mine = installedBuildNumber()
        if (!force && latest <= mine) {
            _state.value = "uptodate"
            return "আপনি সর্বশেষ ভার্সনেই আছেন (v${BuildConfig.VERSION_NAME})।"
        }
        val url = updateDownloadUrl(context, release) ?: run {
            _state.value = "error:asset"
            return "রিলিজ ${release.tag}-এ APK ফাইল পাইনি।"
        }
        val apk = runCatching { download(context, url) }.getOrElse {
            _state.value = "error:${it.message}"
            return "ডাউনলোড ব্যর্থ: ${it.message}"
        }
        runCatching { verifyApk(context, apk) }.onFailure {
            return "ডাউনলোড করা ফাইলটা ঠিক APK নয় — নিরাপত্তার জন্য ইনস্টল করিনি।"
        }
        _state.value = "ready"
        val opened = openInstaller(context, apk)
        if (opened) {
            // Watch whether the install actually completes: a successful install replaces
            // the APK and kills this process (the watch dies with it). If we are still
            // alive after the window, the installer refused the APK — Play Protect blocking
            // the accessibility declaration or a signature mismatch. Tell the user exactly
            // what to do instead of letting them tap Update again into the same wall.
            watchInstallOutcome(context, latest)
            return "নতুন ভার্সন v${release.tag} ডাউনলোড হয়েছে — সিস্টেম ইনস্টলারে ইনস্টল বাটন চাপুন।"
        }
        _state.value = "error:installer"
        return "ডাউনলোড হয়েছে, কিন্তু ইনস্টলার খুলতে পারিনি। ম্যানুয়ালি ইনস্টল করতে: $url"
    }

    /**
     * Waits briefly for the install to finish. The running process is killed when the
     * system installer replaces the app, so this only fires when the install FAILED
     * while the app is still alive — then report the block and the fix.
     */
    private fun watchInstallOutcome(context: Context, expectedBuild: Int) {
        watchScope.launch {
            delay(75_000L)
            if (installedBuildNumber() >= expectedBuild) return@launch // installed — process is being replaced
            _state.value = "error:install_not_done"
            runCatching {
                com.example.util.ChatboxNotifier.notifyMessage(
                    context,
                    "update_install_failed",
                    "আপডেট ইনস্টল হয়নি",
                    "সিস্টেম ইনস্টলারে Install চাপলেও বাধা হয়েছে — Play Protect বা সাইন মেলানোর কারণ হতে পারে। " +
                        "চেষ্টা করুন: আগে Chatbox আনইনস্টল → Settings → Security → Play Protect 'Pause' → " +
                        "Update চাপুন → হয়ে গেলে Play Protect আবার চালু করুন।"
                )
            }
        }
    }

    private suspend fun download(context: Context, url: String): File = withContext(Dispatchers.IO) {
        val out = File(context.cacheDir, "update.apk")
        var current = url
        var conn: HttpURLConnection? = null
        var hops = 0
        while (conn == null) {
            if (hops++ > 5) throw IOException("too many redirects")
            // Updates only over HTTPS — a redirect may never downgrade to plain http.
            if (!current.startsWith("https://")) throw IOException("insecure update link")
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", "Chatbox-Updater")
            val code = c.responseCode
            if (code in 300..399) {
                current = c.getHeaderField("Location")?.let { URL(URL(current), it).toString() }
                    ?: throw IOException("bad redirect")
                c.disconnect()
            } else {
                if (code !in 200..299) {
                    c.disconnect()
                    throw IOException("HTTP $code")
                }
                conn = c
            }
        }
        val c: HttpURLConnection = conn ?: throw IOException("no connection")
        try {
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                _state.value = "downloading:$pct"
                            }
                        }
                    }
                    if (total > 0 && done != total) throw IOException("ফাইল অসম্পূর্ণ — আবার চেষ্টা করুন")
                }
            }
        } finally {
            c.disconnect()
        }
        if (out.length() < 1_000_000) throw IOException("ফাইল অসম্পূর্ণ")
        out
    }

    /**
     * The downloaded file must be Chatbox itself, signed with the same key as the
     * installed app. The system installer also refuses a differently signed update,
     * but checking first gives a clear message and never hands a foreign APK on.
     */
    private fun verifyApk(context: Context, apk: File) {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES
        val info = pm.getPackageArchiveInfo(apk.path, flags)
        if (info == null) {
            apk.delete()
            throw IOException("ডাউনলোড করা ফাইলটা ঠিক APK নয়")
        }
        if (info.packageName != context.packageName) {
            apk.delete()
            throw IOException("এটা Chatbox-এর APK নয়")
        }
        val theirs = signerSet(info)
        val mine = runCatching { signerSet(pm.getPackageInfo(context.packageName, flags)) }.getOrDefault(emptySet())
        // Some Android versions can't read an archive's signer — then the system installer decides.
        if (theirs.isNotEmpty() && mine.isNotEmpty() && theirs.intersect(mine).isEmpty()) {
            apk.delete()
            throw IOException("APK-র সাইন মেলেনি — নিরাপত্তার জন্য ইনস্টল করিনি")
        }
    }

    @Suppress("DEPRECATION")
    private fun signerSet(p: PackageInfo): Set<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = p.signingInfo ?: return emptySet()
            val certs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            certs?.map { it.toCharsString() }?.toSet().orEmpty()
        } else p.signatures?.map { it.toCharsString() }?.toSet().orEmpty()

    /** Opens the downloaded APK in Android's system installer (user taps Install). */
    private fun openInstaller(context: Context, apk: File): Boolean {
        val uri = runCatching {
            FileProvider.getUriForFile(context, "$FILE_PROVIDER/update_apks/${apk.name}", apk)
        }.getOrNull() ?: return false
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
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
