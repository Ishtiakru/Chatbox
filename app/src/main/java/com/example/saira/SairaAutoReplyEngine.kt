package com.example.saira

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.example.data.ai.AiChatMessage
import com.example.data.ai.AiSafeResponses
import com.example.data.ai.SairaAiClient
import com.example.data.ai.SairaPrompts
import com.example.data.repository.AppPreferencesRepository
import com.example.util.NetworkMonitor
import com.example.util.configureAppCheck
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * WhatsApp/Messenger auto-reply engine.
 *
 * Detection moved from a NotificationListenerService to the accessibility service
 * (SairaAutomationService): Play Protect's enhanced fraud protection hard-blocks
 * sideloaded APKs that declare BIND_NOTIFICATION_LISTENER_SERVICE, while an
 * accessibility service receiving TYPE_NOTIFICATION_STATE_CHANGED events is allowed.
 *
 * The engine keeps the full reply pipeline (taught-contact rules, time-of-day greeting,
 * 10-second absence wait, location gating, AI reply with deterministic fallback,
 * conversation history and logs) and dispatches the reply by opening the target app,
 * searching the sender, typing the reply and tapping Send through Saira Automation.
 */
object SairaAutoReplyEngine {

    private const val TAG = "SairaAutoReply"

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val contactMutexes = ConcurrentHashMap<String, Mutex>()
    private val lastContactStates = ConcurrentHashMap<String, ContactReplyState>()
    private val conversationHistory = ConcurrentHashMap<String, ArrayDeque<AiChatMessage>>()
    private val pendingReplyJobs = ConcurrentHashMap<String, PendingReplyEntry>()
    private val recentlyRemoved = ConcurrentHashMap<String, RemovedEntry>()

    /**
     * Entry point from the accessibility service: a WhatsApp/Messenger notification
     * state changed event. Waits up to 10 seconds (so the owner can answer first),
     * then runs the reply pipeline.
     */
    fun handleNotificationEvent(
        context: Context,
        packageName: String,
        senderTitle: String,
        messageText: String,
        messageTimeMs: Long,
        imageUris: List<Uri> = emptyList()
    ) {
        val platform = SairaNotificationMatcher.platformForPackage(packageName) ?: return
        val nowMs = System.currentTimeMillis()
        val sbnKey = "$packageName:$messageTimeMs"
        val previousPending = pendingReplyJobs.remove(sbnKey)
        previousPending?.job?.cancel()
        releaseWakeLock(previousPending?.wakeLock)

        val postedAtMs = messageTimeMs.takeIf { it in 1..nowMs } ?: nowMs
        val firstSeenMs = previousPending?.firstSeenMs
            ?: recentlyRemoved.remove(sbnKey)?.takeIf { nowMs - it.removedAtMs < REPOST_GRACE_MS }?.firstSeenMs
            ?: postedAtMs

        val wakeLock = acquirePartialWakeLock(PENDING_WAKE_LOCK_TIMEOUT_MS)
        val job = engineScope.launch {
            try {
                val prevState = lastContactStates["${platform.name}::${senderTitle.trim().lowercase()}"]
                val isActiveConversation = prevState != null &&
                    (System.currentTimeMillis() - prevState.repliedAtMs) <= ACTIVE_CONVERSATION_WINDOW_MS
                val targetDelayMs = if (isActiveConversation) {
                    CONTINUATION_DEBOUNCE_MS
                } else {
                    val elapsedMs = (System.currentTimeMillis() - firstSeenMs).coerceAtLeast(0L)
                    (INITIAL_ABSENCE_WAIT_MS - elapsedMs).coerceAtLeast(CONTINUATION_DEBOUNCE_MS)
                }
                delay(targetDelayMs)
                pendingReplyJobs.remove(sbnKey)
                // Owner opened the target app during the wait -> assume they will answer.
                val appForeground = SairaAutomation.service?.rootInActiveWindow?.packageName?.toString()
                if (appForeground != null && SairaNotificationMatcher.platformForPackage(appForeground) != null) {
                    recordStatus(context, "$senderTitle: আপনি অ্যাপ খুলেছেন — সায়রা উত্তর দেয়নি")
                    return@launch
                }
                val finished = withTimeoutOrNull(PROCESS_TIMEOUT_MS) {
                    processNotification(
                        context = context,
                        packageName = packageName,
                        senderTitle = senderTitle,
                        incomingText = messageText,
                        messageTimeMs = messageTimeMs,
                        imageUris = imageUris
                    )
                    true
                }
                if (finished == null) {
                    recordStatus(context, "$senderTitle: উত্তর দিতে বেশি সময় লাগছিল — বাতিল, পরের মেসেজে আবার চেষ্টা করবে")
                }
            } finally {
                releaseWakeLock(wakeLock)
            }
        }
        pendingReplyJobs[sbnKey] = PendingReplyEntry(
            firstSeenMs = firstSeenMs,
            job = job,
            wakeLock = wakeLock
        )
    }

    /** Called when the notification is removed (owner opened/answered the chat). */
    fun onNotificationRemoved(packageName: String, messageTimeMs: Long) {
        val sbnKey = "$packageName:$messageTimeMs"
        pendingReplyJobs[sbnKey]?.let { entry ->
            recentlyRemoved[sbnKey] = RemovedEntry(entry.firstSeenMs, System.currentTimeMillis())
        }
    }

    internal suspend fun processNotification(
        context: Context,
        packageName: String,
        senderTitle: String,
        incomingText: String,
        messageTimeMs: Long,
        imageUris: List<Uri> = emptyList()
    ): Boolean {
        val prefs = AppPreferencesRepository(context)
        val notifEnabled = prefs.sairaNotifReplyEnabled.first()
        val locationEnabled = prefs.sairaLiveLocationEnabled.first()
        val savedRules = prefs.sairaNotificationRules.first()
        // No contacts configured -> reply to everyone with a polite default,
        // so auto-reply works right after the one-time setup.
        val rules = if (savedRules.none { it.enabled && it.contactName.isNotBlank() && it.taughtReplyGuidance.isNotBlank() }) {
            listOf(SairaNotificationMatcher.defaultEveryoneRule())
        } else {
            savedRules
        }
        val chatboxUsers = prefs.sairaUserDirectory.first()
        val hasLocPerm = SairaLocationHelper.hasLocationPermission(context)

        val preliminaryPlatform = SairaNotificationMatcher.platformForPackage(packageName) ?: return false
        val preliminarySender = SairaNotificationMatcher.cleanContactTitle(senderTitle)
        val preliminaryKey = "${preliminaryPlatform.name}::${preliminarySender.lowercase()}"
        val prevStateHint = lastContactStates[preliminaryKey]

        val payload = extractIncomingPayload(
            senderTitle = senderTitle,
            textLines = incomingText,
            messageTimeMs = messageTimeMs,
            lastSentReply = prevStateHint?.lastSentReply,
            senderNameHint = preliminarySender
        ) ?: run {
            recordStatus(context, "$preliminarySender: নতুন মেসেজ নেই (শেষটা আপনার) — বাদ")
            return false
        }
        if (isIgnoredSystemStatusText(payload.text)) return false
        if (!notifEnabled) {
            recordStatus(context, "$preliminarySender: অটো-রিপ্লাই সুইচ বন্ধ — বাদ")
            return false
        }

        val match = SairaNotificationMatcher.match(
            notifAutoReplyEnabled = notifEnabled,
            liveLocationEnabled = locationEnabled,
            locationPermissionGranted = hasLocPerm,
            packageName = packageName,
            senderTitle = senderTitle,
            incomingText = payload.text,
            isGroupSummary = false,
            rules = rules
        ) ?: run {
            recordStatus(context, "$preliminarySender: আপনার সেট করা নামের সাথে মেলেনি — বাদ")
            return false
        }

        val contactKey = "${match.platform.name}::${match.normalizedSender.lowercase()}"
        val mutex = contactMutexes.getOrPut(contactKey) { Mutex() }

        val sentOk = mutex.withLock {
            val nowMs = System.currentTimeMillis()
            val prevState = lastContactStates[contactKey]
            val normalizedIncoming = payload.text.trim()
            val fingerprint = "${normalizedIncoming.lowercase()}::${payload.messageTimeMs}"

            if (prevState != null) {
                // Skip self-reply echoes or duplicate notification updates for the exact same message
                if (normalizedIncoming.equals(prevState.lastSentReply.trim(), ignoreCase = true) &&
                    nowMs - prevState.repliedAtMs < ECHO_SUPPRESS_WINDOW_MS
                ) {
                    return false
                }
                if (fingerprint == prevState.lastFingerprint) {
                    return false
                }
                if (normalizedIncoming.equals(prevState.lastIncomingText, ignoreCase = true) &&
                    nowMs - prevState.repliedAtMs < DUPLICATE_TEXT_WINDOW_MS
                ) {
                    return false
                }
                val sinceLastReply = nowMs - prevState.repliedAtMs
                if (sinceLastReply in 0 until MIN_REPLY_GAP_MS) {
                    delay(MIN_REPLY_GAP_MS - sinceLastReply)
                }
            }

            val historyDeque = conversationHistory.getOrPut(contactKey) { ArrayDeque() }
            if (historyDeque.isEmpty()) {
                val recentLogs = runCatching { prefs.sairaAutoReplyLogs.first() }.getOrDefault(emptyList())
                val cutoffMs = nowMs - ACTIVE_CONVERSATION_WINDOW_MS
                recentLogs
                    .asSequence()
                    .filter {
                        it.contactName.equals(match.normalizedSender, ignoreCase = true) &&
                            it.platformLabel == match.platform.label &&
                            it.timestampMs >= cutoffMs &&
                            it.incomingPreview.isNotBlank() &&
                            it.sentReply.isNotBlank()
                    }
                    .take(MAX_HISTORY_TURNS)
                    .toList()
                    .asReversed()
                    .forEach { entry ->
                        historyDeque.addLast(AiChatMessage("user", entry.incomingPreview))
                        historyDeque.addLast(AiChatMessage("model", entry.sentReply))
                    }
            } else if (prevState != null && nowMs - prevState.repliedAtMs > ACTIVE_CONVERSATION_WINDOW_MS) {
                // Start a fresh conversation turn after prolonged inactivity so the box SMS greets them again
                historyDeque.clear()
            }

            val historySnapshot = historyDeque.toList()
            val isContinuation = historySnapshot.isNotEmpty()

            val locationSnapshot = if (match.shouldAttachLocation) {
                SairaLocationHelper.getFreshLocation(context)
            } else {
                null
            }

            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            // Photos: accessibility events cannot carry the picture, so Saira says she
            // could not open it instead of pretending she saw it.
            val photoSent = imageUris.isNotEmpty() ||
                SairaPrompts.looksLikePhotoMessage(normalizedIncoming)
            val photoReply = if (imageUris.isNotEmpty() && match.rule.useAiReply &&
                NetworkMonitor.isCurrentlyConnected(context)
            ) {
                configureAppCheck(context, null)
                val prompt = SairaPrompts.buildNotificationAutoReplyPrompt(
                    senderName = match.normalizedSender,
                    platformLabel = match.platform.label,
                    incomingMessage = normalizedIncoming,
                    taughtGuidance = match.rule.taughtReplyGuidance,
                    locationText = locationSnapshot?.toShareText(),
                    chatboxUsers = chatboxUsers,
                    hourOfDay = hour,
                    isContinuation = true
                ) + SairaPrompts.visionGuidance
                SairaAiClient.completeWithImages(SairaPrompts.autoReplySystemInstruction, historySnapshot, prompt, emptyList())
                    .takeUnless { AiSafeResponses.isSafetyMessage(it) }.orEmpty()
            } else ""
            val finalReply = if (photoReply.isNotEmpty()) {
                if (!isContinuation) {
                    SairaNotificationMatcher.buildFirstBoxReply(
                        senderName = match.normalizedSender,
                        rule = match.rule,
                        locationSnapshot = locationSnapshot,
                        hourOfDay = hour
                    ) + "\n\n" + photoReply
                } else photoReply
            } else if (!isContinuation) {
                // Turn 1: Always send the owner's designated box message as the first reply
                SairaNotificationMatcher.buildFirstBoxReply(
                    senderName = match.normalizedSender,
                    rule = match.rule,
                    locationSnapshot = locationSnapshot,
                    hourOfDay = hour
                )
            } else if (match.rule.useAiReply) {
                // Turn 2+: Read the user's new message and respond intelligently
                var connected = NetworkMonitor.isCurrentlyConnected(context)
                if (!connected) {
                    delay(RADIO_WAKE_RETRY_MS)
                    connected = NetworkMonitor.isCurrentlyConnected(context)
                }
                val aiAttempt = if (connected) {
                    configureAppCheck(context, null)
                    val prompt = SairaPrompts.buildNotificationAutoReplyPrompt(
                        senderName = match.normalizedSender,
                        platformLabel = match.platform.label,
                        incomingMessage = normalizedIncoming,
                        taughtGuidance = match.rule.taughtReplyGuidance,
                        locationText = locationSnapshot?.toShareText(),
                        chatboxUsers = chatboxUsers,
                        hourOfDay = hour,
                        isContinuation = true
                    ) + (if (photoSent) SairaPrompts.photoUnavailableNote else "")
                    // Hard cap: a slow/blocked AI call must never hold this contact's lock.
                    withTimeoutOrNull(AI_REPLY_TIMEOUT_MS) {
                        requestAiAutoReplyWithRetry(historySnapshot, prompt)
                    }.orEmpty()
                } else {
                    ""
                }
                aiAttempt.ifEmpty {
                    SairaNotificationMatcher.buildDeterministicReply(
                        senderName = match.normalizedSender,
                        rule = match.rule,
                        locationSnapshot = locationSnapshot,
                        hourOfDay = hour,
                        isContinuation = true,
                        incomingText = normalizedIncoming
                    )
                }
            } else {
                SairaNotificationMatcher.buildDeterministicReply(
                    senderName = match.normalizedSender,
                    rule = match.rule,
                    locationSnapshot = locationSnapshot,
                    hourOfDay = hour,
                    isContinuation = true,
                    incomingText = normalizedIncoming
                )
            }

            val replyToSend = if (locationSnapshot != null && !finalReply.contains("maps.google.com")) {
                "$finalReply\n${locationSnapshot.toShareText()}"
            } else {
                finalReply
            }
            val locationNote = when {
                !SairaTimeGreeting.isLocationRequest(normalizedIncoming) -> ""
                !locationEnabled -> " (লোকেশন চেয়েছিল, কিন্তু লাইভ লোকেশন সুইচ বন্ধ)"
                !hasLocPerm -> " (লোকেশন চেয়েছিল, কিন্তু Location অনুমতি নেই)"
                !match.rule.allowLocationShare -> " (লোকেশন চেয়েছিল, কিন্তু এই ব্যক্তির জন্য Location বন্ধ)"
                locationSnapshot == null -> " (লোকেশন চেয়েছিল, ফোনের Location/GPS বন্ধ থাকায় পাওয়া যায়নি)"
                else -> " + লোকেশন ✓"
            }
            val sentOk = dispatchReply(context, match.platform, match.normalizedSender, replyToSend)
            recordStatus(
                context,
                if (sentOk) "${match.platform.label} · ${match.normalizedSender}: সায়রা উত্তর পাঠিয়েছে ✓$locationNote"
                else "${match.platform.label} · ${match.normalizedSender}: উত্তর পাঠানো যায়নি (Saira Automation বন্ধ বা অ্যাপ খুলতে পারিনি)"
            )
            if (sentOk) {
                val sentAtMs = System.currentTimeMillis()
                lastContactStates[contactKey] = ContactReplyState(
                    lastFingerprint = fingerprint,
                    lastIncomingText = normalizedIncoming,
                    lastSentReply = replyToSend,
                    repliedAtMs = sentAtMs
                )

                historyDeque.addLast(AiChatMessage("user", normalizedIncoming.take(300)))
                historyDeque.addLast(AiChatMessage("model", replyToSend.take(400)))
                while (historyDeque.size > MAX_HISTORY_MESSAGES) {
                    historyDeque.removeFirst()
                }

                prefs.appendAutoReplyLog(
                    SairaAutoReplyLog(
                        id = "log_${sentAtMs}_${Random.nextInt(100, 999)}",
                        contactName = match.normalizedSender,
                        platformLabel = match.platform.label,
                        incomingPreview = normalizedIncoming.take(120),
                        sentReply = replyToSend.take(280),
                        includedLocation = locationSnapshot != null,
                        timestampMs = sentAtMs
                    )
                )
            }
            return@withLock sentOk
        }
        return sentOk
    }

    /**
     * Sends the reply inside the target app: launches WhatsApp/Messenger, searches the
     * sender, opens the chat, types the reply and taps Send through Saira Automation.
     */
    private fun dispatchReply(
        context: Context,
        platform: SairaPlatform,
        senderName: String,
        replyText: String
    ): Boolean {
        replyDispatcher?.invoke(context, platform, senderName, replyText)?.let { return it }
        val pkg = SairaNotificationMatcher.packagesForPlatform(platform).firstOrNull { p ->
            runCatching { context.packageManager.getPackageInfo(p, 0); true }.getOrDefault(false)
        } ?: return false
        if (!SairaAutomation.isReady(context)) {
            return false
        }
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(launch) }
        }
        SairaAutomation.start(
            AutoTask(
                tag = "autoreply",
                label = "অটো-রিপ্লাই → $senderName",
                packages = setOf(pkg),
                timeoutMs = 35_000,
                steps = listOf(
                    AutoStep.Click(descs = SairaPhoneActions.SEARCH_LABELS, texts = SairaPhoneActions.SEARCH_LABELS, optional = true),
                    AutoStep.TypeText(senderName),
                    AutoStep.PickResult(senderName),
                    AutoStep.TypeText(replyText),
                    AutoStep.Click(
                        descs = SairaPhoneActions.SEND_LABELS,
                        texts = SairaPhoneActions.SEND_LABELS,
                        ids = listOf("$pkg:id/send")
                    )
                )
            )
        )
        return true
    }

    /** Test hook: overrides reply dispatch (captures the reply instead of sending it). */
    @Volatile
    internal var replyDispatcher: ((Context, SairaPlatform, String, String) -> Boolean)? = null

    private suspend fun requestAiAutoReplyWithRetry(
        history: List<AiChatMessage>,
        prompt: String
    ): String {
        for (attempt in 0..1) {
            try {
                val response = SairaAiClient.complete(
                    systemInstruction = SairaPrompts.autoReplySystemInstruction,
                    history = history,
                    prompt = prompt
                ).trim()
                if (response.isNotEmpty() && !AiSafeResponses.isSafetyMessage(response)) return response
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Saira AI auto-reply attempt ${attempt + 1} failed", e)
                if (attempt == 0) {
                    runCatching {
                        withTimeoutOrNull(6_000L) {
                            FirebaseAppCheck.getInstance().getAppCheckToken(true).await()
                        }
                    }
                    runCatching { SairaAiClient.warmUp() }
                    delay(600L)
                }
            }
        }
        return ""
    }

    private fun extractIncomingPayload(
        senderTitle: String,
        textLines: String,
        messageTimeMs: Long,
        lastSentReply: String?,
        senderNameHint: String
    ): IncomingPayload? {
        val rawLines = textLines.split("\n").mapNotNull { line ->
            val text = line.trim()
            if (text.isEmpty() || isIgnoredSystemStatusText(text)) return@mapNotNull null
            val isSelfLine = text.startsWith("You:", ignoreCase = true) ||
                text.startsWith("Me:", ignoreCase = true) ||
                text.startsWith("আপনি:") ||
                (!lastSentReply.isNullOrBlank() && text.equals(lastSentReply.trim(), ignoreCase = true))
            text to isSelfLine
        }
        if (rawLines.isNotEmpty()) {
            if (rawLines.last().second) return null
            val trailing = mutableListOf<String>()
            for ((lineText, isSelfLine) in rawLines.asReversed()) {
                if (isSelfLine) break
                trailing.add(stripSenderPrefix(lineText, senderNameHint))
            }
            if (trailing.isNotEmpty()) {
                return IncomingPayload(
                    text = trailing.asReversed().joinToString("\n").take(450),
                    messageTimeMs = messageTimeMs
                )
            }
        }

        val resolvedText = textLines.trim()
        if (resolvedText.isEmpty() || isIgnoredSystemStatusText(resolvedText)) return null
        return IncomingPayload(
            text = stripSenderPrefix(resolvedText, senderNameHint),
            messageTimeMs = messageTimeMs
        )
    }

    private fun stripSenderPrefix(text: String, senderNameHint: String): String {
        val clean = text.trim()
        if (senderNameHint.isNotBlank() && clean.startsWith("$senderNameHint:", ignoreCase = true)) {
            return clean.substring(senderNameHint.length + 1).trim().ifEmpty { clean }
        }
        return clean
    }

    private fun isIgnoredSystemStatusText(text: String): Boolean {
        val clean = text.trim().lowercase()
        if (clean.isEmpty()) return true
        if (clean in SYSTEM_STATUS_TEXTS) return true
        return NEW_MESSAGES_SUMMARY_REGEX.matches(clean)
    }

    private fun acquirePartialWakeLock(timeoutMs: Long): PowerManager.WakeLock? {
        val app = appContext ?: return null
        return runCatching {
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return null
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
                acquire(timeoutMs)
            }
        }.getOrNull()
    }

    @Volatile
    private var appContext: Context? = null

    /** Called by the accessibility service on connect so wake locks can be taken. */
    fun bindAppContext(context: Context) {
        appContext = context.applicationContext
    }

    private fun releaseWakeLock(wakeLock: PowerManager.WakeLock?) {
        if (wakeLock == null) return
        runCatching {
            if (wakeLock.isHeld) {
                wakeLock.release()
            }
        }
    }

    private data class PendingReplyEntry(
        val firstSeenMs: Long,
        val job: Job,
        val wakeLock: PowerManager.WakeLock?
    )

    private data class IncomingPayload(
        val text: String,
        val messageTimeMs: Long
    )

    private data class ContactReplyState(
        val lastFingerprint: String,
        val lastIncomingText: String,
        val lastSentReply: String,
        val repliedAtMs: Long
    )

    private data class RemovedEntry(val firstSeenMs: Long, val removedAtMs: Long)

    private const val MAX_PHOTOS = 3
        private const val WAKE_LOCK_TAG = "Chatbox:SairaAutoReplyWakeLock"
        private const val PENDING_WAKE_LOCK_TIMEOUT_MS = 75_000L
        private const val RADIO_WAKE_RETRY_MS = 1_200L
        private const val INITIAL_ABSENCE_WAIT_MS = 10_000L
        private const val CONTINUATION_DEBOUNCE_MS = 1_500L
        private const val ACTIVE_CONVERSATION_WINDOW_MS = 15 * 60_000L
        private const val MIN_REPLY_GAP_MS = 1_000L
        private const val AI_REPLY_TIMEOUT_MS = 7_000L
        private const val REPOST_GRACE_MS = 5_000L
        private const val PROCESS_TIMEOUT_MS = 40_000L
        private const val STATUS_PREFS = "saira_autoreply_status"
        private const val STATUS_KEY = "last"
        private const val DUPLICATE_TEXT_WINDOW_MS = 6_000L
        private const val ECHO_SUPPRESS_WINDOW_MS = 30_000L
        private const val MAX_HISTORY_TURNS = 7
        private const val MAX_HISTORY_MESSAGES = MAX_HISTORY_TURNS * 2

        private val NEW_MESSAGES_SUMMARY_REGEX = Regex("""^\d+\s+new\s+messages?$""")
        private val SYSTEM_STATUS_TEXTS = setOf(
            "checking for new messages",
            "new message",
            "new messages",
            "calling…",
            "calling...",
            "ringing…",
            "ringing...",
            "ongoing voice call",
            "ongoing video call",
            "incoming voice call",
            "incoming video call",
            "missed voice call",
            "missed video call"
        )

        /** Last auto-reply event, shown on the Auto-Reply card for quick diagnosis. */
        fun recordStatus(context: Context, text: String) {
            runCatching {
                val time = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.US).format(java.util.Date())
                context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE)
                    .edit().putString(STATUS_KEY, "$time — $text").apply()
            }
        }

        fun lastStatus(context: Context): String = runCatching {
            context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE).getString(STATUS_KEY, null)
        }.getOrNull().orEmpty()

        const val FULL_EDITION_URL = "https://github.com/Ishtiakru/Chatbox/releases/latest/download/chatbox-full.apk"

        /** True only in the "full" APK, where Saira Automation (accessibility) is declared. */
        fun isFullEdition(context: Context): Boolean = SairaAutomation.isAvailable(context)

        /** One system "Allow" dialog so replies keep working with the screen off. */
        @android.annotation.SuppressLint("BatteryLife")
        fun requestIgnoreBatteryOptimization(context: Context) {
            if (isBatteryOptimizationIgnored(context)) return
            val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(request) }.isSuccess) return
            openBatteryOptimizationSettings(context)
        }

        /** OEMs (Xiaomi, Oppo, Vivo, Realme, Huawei…) kill cleared apps unless "Autostart" is allowed. */
        fun hasOemAutostartScreen(): Boolean = oemAutostartComponents().isNotEmpty()

        fun openOemAutostartSettings(context: Context) {
            for (component in oemAutostartComponents()) {
                val intent = Intent().apply {
                    this.component = component
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (runCatching { context.startActivity(intent) }.isSuccess) return
            }
            openAppDetailsSettings(context)
        }

        private fun oemAutostartComponents(): List<ComponentName> {
            val brand = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
            return when {
                listOf("xiaomi", "redmi", "poco").any { it in brand } -> listOf(
                    ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
                )
                listOf("oppo", "realme", "oneplus").any { it in brand } -> listOf(
                    ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                    ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                    ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                    ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity")
                )
                "vivo" in brand || "iqoo" in brand -> listOf(
                    ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                    ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")
                )
                "huawei" in brand || "honor" in brand -> listOf(
                    ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.optimize.process.ProtectActivity"),
                    ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")
                )
                "infinix" in brand || "tecno" in brand || "itel" in brand -> listOf(
                    ComponentName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity")
                )
                else -> emptyList()
            }
        }

        /** App info page — where "Allow restricted settings" lives on Android 13+. */
        fun openAppDetailsSettings(context: Context) {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }

        fun isBatteryOptimizationIgnored(context: Context): Boolean {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
            return pm.isIgnoringBatteryOptimizations(context.packageName)
        }

        fun openBatteryOptimizationSettings(context: Context) {
            val settingsIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(settingsIntent) }
                .onFailure {
                    val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(appDetails) }
                }
        }

        internal fun packageManagerOf(context: Context): PackageManager = context.packageManager
}
