package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.example.ui.components.SairaRichText
import com.example.util.AiImagePrep
import com.example.util.ImageSaver
import com.example.util.PhotoFix
import com.example.util.PhotoFixer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.MarkChatUnread
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import com.example.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.ai.AiChatMessage
import com.example.saira.ContactMatch
import com.example.saira.PhoneAction
import com.example.saira.PhoneApp
import com.example.saira.PhoneCommand
import com.example.saira.PhoneOutcome
import com.example.saira.SairaAutomation
import com.example.saira.SairaPhoneActions
import com.example.saira.SairaPhoneCommandParser
import com.example.data.ai.AiFallbackProviderKind
import com.example.data.ai.SairaAiClient
import com.example.data.ai.SairaPrompts
import com.example.data.model.AiExchange
import com.example.data.model.ChatboxThread
import com.example.data.model.LocalSairaSessionData
import com.example.data.model.SAIRA_CHAT_RETENTION_MS
import com.example.data.model.SairaChatSession
import com.example.data.repository.SairaSessionRepository
import com.google.firebase.Timestamp
import com.example.saira.SairaAutoReplyLog
import com.example.saira.SairaLocationHelper
import com.example.saira.SairaNotificationListenerService
import com.example.saira.SairaNotificationMatcher
import com.example.saira.SairaNotificationRule
import com.example.saira.SairaPlatform
import com.example.saira.SairaTimeGreeting
import com.example.BuildConfig
import com.example.ui.components.ChatboxUpdateBadge
import com.example.ui.components.NoticeBanner
import com.example.ui.components.SairaMetaOrb
import com.example.ui.theme.ChatboxErrorInk
import com.example.ui.theme.ChatboxPrimary
import com.example.ui.theme.ChatboxSoftLavender
import com.example.ui.theme.ChatboxUpdateGreen
import com.example.ui.theme.LocalChatboxColors
import com.example.ui.theme.MetaOrbCyan
import com.example.ui.theme.MetaOrbIndigo
import com.example.ui.theme.MetaOrbPurple
import com.example.ui.viewmodel.SairaAutoReplyTestResult
import com.example.util.AppCheckRefreshResult
import com.example.util.applyManualDebugToken
import com.example.util.getAppSigningShaFingerprints
import com.example.util.getOrCreateLocalDebugToken
import com.example.util.refreshAppCheckToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

private const val SESSION_ROLLOVER_LIMIT = 20

/** A phone action Saira is waiting on in the chat (confirmation, a name/number, the text, or a contact pick). */
private data class ChatPhonePending(
    val exId: String,
    val cmd: PhoneCommand,
    val stage: String, // "confirm" | "target" | "text" | "pick"
    val number: String? = null,
    val who: String = "",
    val choices: List<ContactMatch> = emptyList()
)

private val starterPrompts = listOf(
    "বাংলায় একটি সুন্দর সময় অনুযায়ী সম্ভাষণ ও বার্তা লিখে দাও",
    "Explain quantum computing simply in 3 points",
    "Help me plan a productive daily routine",
    "Write a friendly reply when I am busy at work"
)

@Composable
fun SairaAiScreen(
    currentUserId: String,
    isOwner: Boolean = false,
    ownerName: String = "",
    isOnline: Boolean,
    appUpdateActive: Boolean,
    onAppUpdateClick: () -> Unit,
    oneMinAutoReplyEnabled: Boolean,
    onChangeOneMinAutoReply: (Boolean) -> Unit,
    notifAutoReplyEnabled: Boolean,
    onChangeNotifAutoReply: (Boolean) -> Unit,
    liveLocationEnabled: Boolean,
    onChangeLiveLocation: (Boolean) -> Unit,
    rules: List<SairaNotificationRule>,
    onSaveRules: (List<SairaNotificationRule>) -> Unit,
    autoReplyLogs: List<SairaAutoReplyLog>,
    onClearAutoReplyLogs: () -> Unit,
    fallbackKindId: String,
    fallbackApiKey: String,
    fallbackBaseUrl: String,
    fallbackModel: String,
    onSaveFallbackConfig: (kindId: String, apiKey: String, baseUrl: String, model: String) -> Unit,
    sessionRepo: SairaSessionRepository,
    localSessions: List<LocalSairaSessionData> = emptyList(),
    onSaveLocalExchange: (sessionId: String, title: String, question: String, answer: String) -> Unit = { _, _, _, _ -> },
    onDeleteLocalSession: (sessionId: String) -> Unit = {},
    dmThreads: List<ChatboxThread> = emptyList(),
    onTestAutoReply: (suspend (senderName: String, platform: SairaPlatform, incomingText: String) -> SairaAutoReplyTestResult)? = null,
    onSimulateIncomingDm: ((threadId: String, messageText: String) -> Unit)? = null,
    /** Admin/owner only: Saira's agent tab (GitHub/Firebase/Drive/Gallery). */
    isAdminAgent: Boolean = false,
    onApplyLiveConfig: suspend (String) -> Result<String> = { Result.failure(IllegalStateException("unavailable")) }
) {
    val colors = LocalChatboxColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedSubTab by remember { mutableStateOf("chat") } // "chat" | "autoReply" | "agent"
    var draft by remember { mutableStateOf("") }
    var exchanges by remember { mutableStateOf<List<AiExchange>>(emptyList()) }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var copiedId by remember { mutableStateOf<String?>(null) }
    // Photos attached to the next message (Saira looks at them with Gemini vision).
    var pendingImages by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val sairaImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) pendingImages = (pendingImages + uris).distinct().take(SAIRA_MAX_IMAGES)
    }

    var sessionId by remember {
        mutableStateOf("saira_${System.currentTimeMillis()}_${Random.nextInt(1000, 9999)}")
    }
    var sessionIsNew by remember { mutableStateOf(true) }
    var rolloverCount by remember { mutableIntStateOf(0) }
    var rolloverContextNote by remember { mutableStateOf("") }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showBackupKeyDialog by remember { mutableStateOf(false) }
    var showDebugTokenDialog by remember { mutableStateOf(false) }
    var isRefreshingToken by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    // Resume the last Saira chat (kept for 12 hours) when the user comes back
    // to this tab or reopens the app.
    var restoreDone by remember { mutableStateOf(false) }
    // Owner mode unlocks when the owner chats from his account OR types his number.
    var ownerUnlocked by remember { mutableStateOf(false) }
    LaunchedEffect(localSessions) {
        if (restoreDone) return@LaunchedEffect
        if (exchanges.isNotEmpty() || isBusy) {
            restoreDone = true
            return@LaunchedEffect
        }
        val cutoff = System.currentTimeMillis() - SAIRA_CHAT_RETENTION_MS
        val latest = localSessions
            .filter { it.updatedAtMs >= cutoff && it.exchanges.isNotEmpty() }
            .maxByOrNull { it.updatedAtMs }
            ?: return@LaunchedEffect
        sessionId = latest.id
        sessionIsNew = false
        exchanges = latest.exchanges.map {
            AiExchange(id = it.id, question = it.question, answer = it.answer, isStreaming = false)
        }
        restoreDone = true
    }

    val cloudSessions by remember(currentUserId) {
        if (currentUserId.isNotBlank()) sessionRepo.observeSessions(currentUserId)
        else flowOf(emptyList())
    }.collectAsState(initial = emptyList())

    val savedSessions = remember(currentUserId, cloudSessions, localSessions) {
        val cutoff = System.currentTimeMillis() - SAIRA_CHAT_RETENTION_MS
        if (currentUserId.isNotBlank()) {
            cloudSessions.filter { (it.updatedAt?.toDate()?.time ?: System.currentTimeMillis()) >= cutoff }
        } else {
            localSessions.map { s ->
                SairaChatSession(
                    id = s.id,
                    title = s.title,
                    lastPreview = s.lastPreview,
                    exchangeCount = s.exchanges.size,
                    updatedAt = Timestamp(Date(s.updatedAtMs))
                )
            }
        }
    }

    val currentTimeInfo = remember(exchanges.size) { SairaTimeGreeting.infoForHour() }

    LaunchedEffect(Unit) {
        SairaAiClient.warmUp()
    }

    if (showHistoryDialog) {
        BackHandler { showHistoryDialog = false }
    }

    fun startNewThread(carryContext: String = "") {
        restoreDone = true
        activeJob?.cancel()
        activeJob = null
        sessionId = "saira_${System.currentTimeMillis()}_${Random.nextInt(1000, 9999)}"
        sessionIsNew = true
        exchanges = emptyList()
        errorMessage = null
        isBusy = false
        rolloverContextNote = carryContext
    }

    fun openSavedSession(session: SairaChatSession) {
        restoreDone = true
        activeJob?.cancel()
        showHistoryDialog = false
        isBusy = false
        errorMessage = null
        sessionId = session.id
        sessionIsNew = false
        rolloverContextNote = ""
        if (currentUserId.isNotBlank()) {
            scope.launch {
                sessionRepo.loadExchanges(currentUserId, session.id)
                    .onSuccess { loaded -> exchanges = loaded }
                    .onFailure { err -> errorMessage = err.message ?: "Unable to load saved thread." }
            }
        } else {
            val found = localSessions.firstOrNull { it.id == session.id }
            exchanges = found?.exchanges.orEmpty().map {
                AiExchange(id = it.id, question = it.question, answer = it.answer, isStreaming = false)
            }
        }
    }

    // ---- Saira phone assistant (calls, messages, answering calls, apps, screen) ----
    var phonePending by remember { mutableStateOf<ChatPhonePending?>(null) }
    var phoneHints by remember { mutableStateOf<Map<String, PhoneOutcome>>(emptyMap()) }
    var permissionContinuation by remember { mutableStateOf<(() -> Unit)?>(null) }
    val phonePermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val next = permissionContinuation
        permissionContinuation = null
        next?.invoke()
    }
    val automationResult by SairaAutomation.results.collectAsState()
    LaunchedEffect(automationResult) {
        val r = automationResult ?: return@LaunchedEffect
        if (exchanges.any { it.id == r.tag }) {
            exchanges = exchanges.map { if (it.id == r.tag) it.copy(answer = it.answer + "\n" + r.message) else it }
        }
    }
    var askAiAgain: (String) -> Unit = {}

    fun setPhoneAnswer(exId: String, text: String, streaming: Boolean = false) {
        exchanges = exchanges.map { if (it.id == exId) it.copy(answer = text, isStreaming = streaming) else it }
    }

    fun newPhoneExchange(question: String): String {
        val id = "phone_${System.currentTimeMillis()}_${Random.nextInt(100, 999)}"
        draft = ""
        errorMessage = null
        exchanges = exchanges + AiExchange(id = id, question = question, answer = "…", isStreaming = true)
        return id
    }

    fun withPhonePermissions(perms: List<String>, then: () -> Unit) {
        if (perms.isEmpty()) then() else {
            permissionContinuation = then
            phonePermLauncher.launch(perms.toTypedArray())
        }
    }

    fun runPhone(exId: String, cmd: PhoneCommand, number: String?, who: String) {
        phonePending = null
        val perms = SairaPhoneActions.permissionsFor(context, cmd).filter { it != Manifest.permission.READ_CONTACTS }
        withPhonePermissions(perms) {
            val out = SairaPhoneActions.execute(context, cmd, number, who, tag = exId)
            setPhoneAnswer(exId, out.message)
            if (out.needsAutomation || out.needsNotificationAccess) phoneHints = phoneHints + (exId to out)
        }
    }

    fun askPhoneConfirm(exId: String, cmd: PhoneCommand, number: String?, who: String) {
        if (!cmd.needsConfirmation) {
            runPhone(exId, cmd, number, who)
            return
        }
        phonePending = ChatPhonePending(exId, cmd, "confirm", number, who)
        val label = if (number != null && who != number) "$who ($number)" else who
        setPhoneAnswer(exId, SairaPhoneCommandParser.describe(cmd, label) + "\nনিচের বাটনে চাপুন বা \"হ্যাঁ\" / \"না\" লিখুন।")
    }

    fun resolvePhone(exId: String, cmd: PhoneCommand) {
        if (cmd.needsTarget) {
            phonePending = ChatPhonePending(exId, cmd, "target")
            setPhoneAnswer(
                exId,
                when (cmd.action) {
                    PhoneAction.MESSAGE -> "কাকে মেসেজ পাঠাব? নাম বা নম্বর লিখুন।"
                    PhoneAction.OPEN_APP -> "কোন অ্যাপ খুলব?"
                    else -> "কাকে কল দেব? নাম বা নম্বর লিখুন।"
                }
            )
            return
        }
        if (cmd.needsText) {
            phonePending = ChatPhonePending(exId, cmd, "text")
            setPhoneAnswer(exId, "${cmd.target}-কে কী লিখব?")
            return
        }
        val usesNumber = cmd.action in setOf(PhoneAction.CALL, PhoneAction.VIDEO_CALL, PhoneAction.MESSAGE) &&
            cmd.app !in setOf(PhoneApp.MESSENGER, PhoneApp.IMO)
        if (!usesNumber) { askPhoneConfirm(exId, cmd, null, cmd.target); return }
        if (cmd.targetIsNumber) { askPhoneConfirm(exId, cmd, cmd.target, cmd.target); return }
        val askContacts = SairaPhoneActions.isDeclared(context, Manifest.permission.READ_CONTACTS) &&
            !SairaPhoneActions.granted(context, Manifest.permission.READ_CONTACTS)
        withPhonePermissions(if (askContacts) listOf(Manifest.permission.READ_CONTACTS) else emptyList()) {
            val matches = SairaPhoneActions.findContacts(context, cmd.target)
            when {
                matches.isEmpty() && cmd.app in setOf(PhoneApp.TELEGRAM, PhoneApp.VIBER) ->
                    askPhoneConfirm(exId, cmd, null, cmd.target)
                matches.isEmpty() -> {
                    phonePending = ChatPhonePending(exId, cmd.copy(target = ""), "target")
                    setPhoneAnswer(
                        exId,
                        if (!SairaPhoneActions.granted(context, Manifest.permission.READ_CONTACTS)) {
                            "Contacts-এর অনুমতি ছাড়া নাম দিয়ে খুঁজতে পারি না — নম্বরটা লিখুন।"
                        } else "\"${cmd.target}\" নামে কোনো কন্টাক্ট পাইনি — নম্বরটা লিখুন।"
                    )
                }
                matches.size == 1 || matches[0].name.equals(cmd.target, ignoreCase = true) ->
                    askPhoneConfirm(exId, cmd, matches[0].number, matches[0].name)
                else -> {
                    phonePending = ChatPhonePending(exId, cmd, "pick", choices = matches)
                    setPhoneAnswer(exId, "কোন ${cmd.target}? নিচে থেকে বেছে নিন:")
                }
            }
        }
    }

    /** Handles phone requests typed in the chat; returns false when it's a normal question. */
    fun handlePhoneMessage(question: String): Boolean {
        val pend = phonePending
        if (pend != null) {
            when (pend.stage) {
                "confirm" -> {
                    if (SairaPhoneCommandParser.isYes(question)) {
                        runPhone(newPhoneExchange(question), pend.cmd, pend.number, pend.who); return true
                    }
                    if (SairaPhoneCommandParser.isNo(question)) {
                        phonePending = null
                        setPhoneAnswer(newPhoneExchange(question), "ঠিক আছে, বাতিল করলাম।"); return true
                    }
                    phonePending = null
                }
                "text" -> {
                    phonePending = null
                    if (SairaPhoneCommandParser.isNo(question)) {
                        setPhoneAnswer(newPhoneExchange(question), "ঠিক আছে, বাতিল করলাম।"); return true
                    }
                    resolvePhone(newPhoneExchange(question), pend.cmd.copy(text = question)); return true
                }
                "target" -> {
                    phonePending = null
                    if (SairaPhoneCommandParser.isNo(question)) {
                        setPhoneAnswer(newPhoneExchange(question), "ঠিক আছে, বাতিল করলাম।"); return true
                    }
                    if (SairaPhoneCommandParser.parse(question) == null) {
                        val n = SairaPhoneCommandParser.extractNumber(SairaPhoneCommandParser.normalize(question))
                        resolvePhone(newPhoneExchange(question), pend.cmd.copy(target = n ?: question.trim()))
                        return true
                    }
                }
                "pick" -> {
                    val idx = SairaPhoneCommandParser.digitsOf(SairaPhoneCommandParser.normalize(question)).toIntOrNull()
                    val choice = idx?.let { pend.choices.getOrNull(it - 1) }
                        ?: pend.choices.firstOrNull { it.name.equals(question.trim(), ignoreCase = true) }
                    if (choice != null) {
                        askPhoneConfirm(newPhoneExchange(question), pend.cmd, choice.number, choice.name); return true
                    }
                    phonePending = null
                    if (SairaPhoneCommandParser.isNo(question)) {
                        setPhoneAnswer(newPhoneExchange(question), "ঠিক আছে, বাতিল করলাম।"); return true
                    }
                }
            }
        }
        val local = SairaPhoneCommandParser.parse(question)
        if (local != null) {
            val id = newPhoneExchange(question)
            if (local.needsText && isOnline) {
                scope.launch {
                    val ai = SairaPhoneActions.extractWithAi(question)
                    resolvePhone(id, if (ai != null && ai.text.isNotBlank()) local.copy(text = ai.text) else local)
                }
            } else resolvePhone(id, local)
            return true
        }
        if (isOnline && SairaPhoneCommandParser.mightBeCommand(question)) {
            val id = newPhoneExchange(question)
            isBusy = true
            scope.launch {
                val ai = SairaPhoneActions.extractWithAi(question)
                isBusy = false
                if (ai == null) {
                    exchanges = exchanges.filterNot { it.id == id }
                    askAiAgain(question)
                } else resolvePhone(id, ai)
            }
            return true
        }
        return false
    }

    fun sendPrompt(rawQuestion: String, skipPhone: Boolean = false, images: List<Uri> = emptyList()) {
        // The owner can simply message Saira his API keys — she cuts them out (never shown,
        // never saved, never sent to an AI), tests them and installs them herself.
        if (isOwner && !isBusy && images.isEmpty()) {
            val intake = com.example.agent.KeyIntake.extract(rawQuestion.trim())
            if (intake.keys.isNotEmpty()) {
                val keyExId = "keys_${System.currentTimeMillis()}"
                draft = ""
                isBusy = true
                errorMessage = null
                exchanges = exchanges + AiExchange(
                    id = keyExId,
                    question = "🔑 ${intake.keys.size}টা key (লুকানো)" + intake.redacted.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty(),
                    answer = "পরীক্ষা করে বসাচ্ছি…",
                    isStreaming = true
                )
                scope.launch {
                    val report = runCatching { com.example.agent.KeyIntake.install(context, intake.keys) }
                        .getOrElse { "key বসাতে সমস্যা হয়েছে: ${it.message}" }
                    exchanges = exchanges.map { if (it.id == keyExId) it.copy(answer = report, isStreaming = false) else it }
                    isBusy = false
                }
                return
            }
        }
        val question = rawQuestion.trim().ifEmpty { if (images.isNotEmpty()) "এই ছবিটা দেখে বলো" else "" }
        if (isBusy || question.isEmpty() || question.length > 2000) return
        restoreDone = true
        if (!skipPhone && images.isEmpty() && handlePhoneMessage(question)) return

        if (!isOnline) {
            errorMessage = "অফলাইন · Saira AI-এর সাথে চ্যাট করতে ইন্টারনেট সংযোগ চালু করুন।"
            return
        }

        var activeSessionId = sessionId
        var activeIsNew = sessionIsNew
        var prevExchanges = exchanges
        var activeContextNote = rolloverContextNote

        // Unlimited seamless session rollover if thread hits 20 exchanges
        if (prevExchanges.size >= SESSION_ROLLOVER_LIMIT) {
            val recentSummary = prevExchanges.takeLast(3).joinToString("\n") { ex ->
                "User: ${ex.question.take(120)} | Saira: ${ex.answer.take(160)}"
            }
            activeSessionId = "saira_${System.currentTimeMillis()}_${Random.nextInt(1000, 9999)}"
            activeIsNew = true
            activeContextNote = recentSummary
            sessionId = activeSessionId
            sessionIsNew = true
            rolloverContextNote = recentSummary
            rolloverCount += 1
            prevExchanges = emptyList()
            exchanges = emptyList()
        }

        val exId = "ex_${System.currentTimeMillis()}_${Random.nextInt(100, 999)}"
        val isFirstTurn = prevExchanges.isEmpty() && activeContextNote.isEmpty()
        val historyForModel = buildList {
            if (activeContextNote.isNotEmpty()) {
                add(AiChatMessage("user", "Earlier conversation summary"))
                add(AiChatMessage("model", activeContextNote))
            }
            prevExchanges.takeLast(16).forEach { ex ->
                add(AiChatMessage("user", ex.question))
                add(AiChatMessage("model", ex.answer))
            }
        }

        if (isOwner || SairaPrompts.messageNamesOwner(question)) ownerUnlocked = true
        val ownerActive = isOwner || ownerUnlocked
        val turnPrompt = SairaPrompts.buildTurnPrompt(
            question = question,
            isFirstTurn = isFirstTurn,
            isContinuation = activeContextNote.isNotEmpty(),
            ownerLabel = if (ownerActive) ownerName.ifBlank { "owner" } else ""
        )

        draft = ""
        if (images.isNotEmpty()) pendingImages = emptyList()
        isBusy = true
        errorMessage = null
        exchanges = prevExchanges + AiExchange(
            id = exId, question = question, answer = "", isStreaming = true,
            images = images.map { it.toString() }
        )
        val savedQuestion = if (images.isNotEmpty()) "📷 ${images.size}টি ছবি · $question" else question

        activeJob = scope.launch {
            val accumulated = StringBuilder()
            var imageFailure: String? = null
            try {
                withTimeout(if (images.isNotEmpty()) 120_000L else 70_000L) {
                    if (images.isNotEmpty() && PhotoFix.wantsStraighten(question)) {
                        // "Straighten / scan / enhance this picture": Saira finds the page or the
                        // tilt, flattens it accurately and improves the quality.
                        val fixed = images.take(4).mapNotNull { uri ->
                            PhotoFixer.fix(context, uri) { img ->
                                SairaAiClient.completeWithImages(
                                    systemInstruction = "You locate documents and horizons in photos. Reply with JSON only.",
                                    history = emptyList(),
                                    prompt = PhotoFix.VISION_PROMPT,
                                    images = listOf(img)
                                )
                            }
                        }
                        if (fixed.isNotEmpty()) {
                            val reply = buildString {
                                append(if (fixed.size == 1) "✅ ছবিটা সোজা ও পরিষ্কার করে দিয়েছি!\n" else "✅ ${fixed.size}টা ছবি সোজা ও পরিষ্কার করে দিয়েছি!\n")
                                fixed.forEach { f -> append("• ${f.how} → ${f.width}×${f.height}px, কনট্রাস্ট + শার্পনেস বাড়ানো\n") }
                                if (fixed.size < images.take(4).size) append("• ${images.take(4).size - fixed.size}টা ছবি খোলা যায়নি\n")
                                append("📁 গ্যালারির Pictures/Chatbox-এ সেভ হয়েছে। ছবিতে চাপ দিলে খুলবে, নিচে শেয়ারও করতে পারবেন।")
                            }
                            accumulated.append(reply)
                            exchanges = exchanges.map { item ->
                                if (item.id == exId) item.copy(answer = reply, isStreaming = true, answerImages = fixed.map { it.uri.toString() }) else item
                            }
                        } else {
                            imageFailure = "ছবিটা সোজা করা যায়নি — আরেকবার ছবিটা বেছে নিন।"
                        }
                    } else if (images.isNotEmpty()) {
                        // Saira really LOOKS at the photo(s) (Gemini vision via the key pool).
                        val prepared = images.mapNotNull { AiImagePrep.fromUri(context, it) }
                        val reply = if (prepared.isEmpty()) "" else SairaAiClient.completeWithImages(
                            systemInstruction = SairaPrompts.chatSystemInstructionFor(ownerActive),
                            history = historyForModel,
                            prompt = turnPrompt + "\n" + SairaPrompts.visionGuidance,
                            images = prepared
                        )
                        if (reply.isNotBlank()) {
                            accumulated.append(reply)
                            exchanges = exchanges.map { item ->
                                if (item.id == exId) item.copy(answer = reply, isStreaming = true) else item
                            }
                        } else {
                            imageFailure = if (prepared.isEmpty()) "ছবিটা খোলা যায়নি — আরেকবার ছবিটা বেছে নিন।"
                            else "Saira এই মুহূর্তে ছবিটা দেখতে পারছে না। একটু পরে আবার পাঠান।"
                        }
                    } else SairaAiClient.stream(
                        systemInstruction = SairaPrompts.chatSystemInstructionFor(ownerActive),
                        history = historyForModel,
                        prompt = turnPrompt
                    ).collect { chunk ->
                        if (chunk.isNotEmpty()) {
                            accumulated.append(chunk)
                            val currentText = accumulated.toString()
                            exchanges = exchanges.map { item ->
                                if (item.id == exId) item.copy(answer = currentText, isStreaming = true)
                                else item
                            }
                        }
                    }
                }
                val finalAnswer = accumulated.toString().trim()
                if (finalAnswer.isNotEmpty()) {
                    exchanges = exchanges.map { item ->
                        if (item.id == exId) item.copy(answer = finalAnswer, isStreaming = false)
                        else item
                    }
                    val title = (prevExchanges.firstOrNull()?.question ?: question).take(90).ifEmpty { "Saira Chat" }
                    sessionIsNew = false
                    if (currentUserId.isNotBlank()) {
                        sessionRepo.persistExchange(
                            uid = currentUserId,
                            sessionId = activeSessionId,
                            isNewSession = activeIsNew,
                            title = title,
                            question = savedQuestion,
                            answer = finalAnswer,
                            sequence = prevExchanges.size
                        )
                    }
                    // Always keep a local copy so the chat survives leaving the
                    // Saira tab / closing the app (visible for 12 hours).
                    onSaveLocalExchange(activeSessionId, title, savedQuestion, finalAnswer)
                } else {
                    exchanges = exchanges.filterNot { it.id == exId }
                    if (images.isNotEmpty()) {
                        // Give the photos back so one tap re-sends them.
                        if (pendingImages.isEmpty()) pendingImages = images
                        if (draft.isEmpty() && rawQuestion.isNotBlank()) draft = rawQuestion.trim()
                    } else if (draft.isEmpty()) draft = question
                    errorMessage = imageFailure ?: "Saira এই মুহূর্তে উত্তর দিতে পারছে না। একটু পরে আবার চেষ্টা করুন।"
                }
            } catch (e: TimeoutCancellationException) {
                exchanges = exchanges
                    .filter { it.id != exId || it.answer.isNotEmpty() }
                    .map { it.copy(isStreaming = false) }
                if (accumulated.isEmpty() && draft.isEmpty()) draft = question
                if (accumulated.isEmpty() && images.isNotEmpty() && pendingImages.isEmpty()) pendingImages = images
                errorMessage = "Saira এই মুহূর্তে একটু ধীরগতির। অল্পক্ষণ পর আবার লিখুন।"
            } catch (_: CancellationException) {
                exchanges = exchanges
                    .filter { it.id != exId || it.answer.isNotEmpty() }
                    .map { it.copy(isStreaming = false) }
            } catch (e: Exception) {
                exchanges = exchanges
                    .filter { it.id != exId || it.answer.isNotEmpty() }
                    .map { it.copy(isStreaming = false) }
                if (accumulated.isEmpty() && draft.isEmpty()) draft = question
                if (accumulated.isEmpty() && images.isNotEmpty() && pendingImages.isEmpty()) pendingImages = images
                errorMessage = "Saira এখন অনলাইন নেই মনে হচ্ছে। অল্পক্ষণ পর আবার চেষ্টা করুন।"
            } finally {
                isBusy = false
                activeJob = null
            }
        }
    }

    askAiAgain = { q -> sendPrompt(q, skipPhone = true) }


    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding()
    ) {
        val activeRuleCount = rules.count { it.enabled }
        // Meta-AI Styled Top Header
        Surface(color = colors.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    SairaMetaOrb(size = 30.dp, animate = isBusy)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Saira AI",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                            maxLines = 1
                        )
                        Text(
                            text = when {
                                selectedSubTab == "autoReply" ->
                                    if (activeRuleCount > 0) "Auto-Reply · $activeRuleCount টা নিয়ম চালু" else "Auto-Reply"
                                selectedSubTab == "agent" -> "Agent · Admin"
                                rolloverCount > 0 -> "${currentTimeInfo.bengaliGreeting} · Thread ${rolloverCount + 1}"
                                else -> "${currentTimeInfo.bengaliGreeting} · Always on Free AI"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChatboxUpdateBadge(
                        appUpdateActive = appUpdateActive,
                        onUpdateClick = onAppUpdateClick
                    )
                    if (selectedSubTab == "chat") {
                        IconButton(
                            onClick = { showHistoryDialog = true },
                            modifier = Modifier.testTag("saira_history_button")
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = "Saved threads", tint = ChatboxPrimary)
                        }
                    }
                    // Chat / Auto-Reply / Agent live in one menu instead of a crowded tab strip.
                    Box {
                        var sectionMenuOpen by remember { mutableStateOf(false) }
                        IconButton(
                            onClick = { sectionMenuOpen = true },
                            modifier = Modifier.testTag("saira_menu_button")
                        ) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Saira menu", tint = ChatboxPrimary)
                        }
                        DropdownMenu(
                            expanded = sectionMenuOpen,
                            onDismissRequest = { sectionMenuOpen = false },
                            shape = RoundedCornerShape(18.dp),
                            containerColor = colors.surface,
                            modifier = Modifier.testTag("saira_section_menu")
                        ) {
                            SairaSectionItem(
                                icon = Icons.Rounded.ChatBubbleOutline,
                                title = "Chat",
                                subtitle = "Saira-র সাথে কথা বলুন",
                                selected = selectedSubTab == "chat",
                                tag = "saira_subtab_chat"
                            ) { selectedSubTab = "chat"; sectionMenuOpen = false }
                            SairaSectionItem(
                                icon = Icons.Rounded.MarkChatUnread,
                                title = if (activeRuleCount > 0) "Auto-Reply ($activeRuleCount)" else "Auto-Reply",
                                subtitle = "আপনার হয়ে মেসেজের উত্তর",
                                selected = selectedSubTab == "autoReply",
                                tag = "saira_subtab_rules"
                            ) { selectedSubTab = "autoReply"; sectionMenuOpen = false }
                            if (isAdminAgent) {
                                SairaSectionItem(
                                    icon = Icons.Rounded.AutoAwesome,
                                    title = "Agent",
                                    subtitle = "অ্যাপ বদলানো ও আপডেট (Admin)",
                                    selected = selectedSubTab == "agent",
                                    tag = "saira_subtab_agent"
                                ) { selectedSubTab = "agent"; sectionMenuOpen = false }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = colors.border)

        if (selectedSubTab == "chat") {
            val listState = rememberLazyListState()
            LaunchedEffect(exchanges.size, exchanges.lastOrNull()?.answer?.length) {
                if (exchanges.isNotEmpty()) {
                    listState.animateScrollToItem(exchanges.size - 1)
                }
            }

            if (!isOnline) {
                NoticeBanner(
                    text = "অফলাইন · ফ্রি AI চ্যাট ও উত্তর পেতে ইন্টারনেট সংযোগ চালু করুন।",
                    isError = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            errorMessage?.let { err ->
                NoticeBanner(
                    text = err,
                    isError = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                if (
                    err.contains("app check", ignoreCase = true) ||
                    err.contains("appcheck", ignoreCase = true) ||
                    err.contains("attestation", ignoreCase = true) ||
                    err.contains("sha-1", ignoreCase = true) ||
                    err.contains("backup ai", ignoreCase = true) ||
                    err.contains("quota", ignoreCase = true)
                ) {
                    var copiedSha by remember(err) { mutableStateOf(false) }
                    val releaseSha = remember(err) {
                        if (!BuildConfig.DEBUG) getAppSigningShaFingerprints(context) else null
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { showBackupKeyDialog = true },
                            modifier = Modifier.testTag("saira_appcheck_backup_button")
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Backup AI সেট করুন")
                        }
                        if (BuildConfig.DEBUG) {
                            OutlinedButton(
                                onClick = { showDebugTokenDialog = true },
                                modifier = Modifier.testTag("saira_appcheck_debug_token_button")
                            ) {
                                Text("Debug Token")
                            }
                        } else if (releaseSha != null) {
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(
                                        ClipData.newPlainText(
                                            "Chatbox Signing SHA",
                                            "SHA-1: ${releaseSha.sha1}\nSHA-256: ${releaseSha.sha256}"
                                        )
                                    )
                                    copiedSha = true
                                },
                                modifier = Modifier.testTag("saira_appcheck_copy_sha_button")
                            ) {
                                Icon(
                                    imageVector = if (copiedSha) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (copiedSha) "SHA কপি হয়েছে" else "SHA-1 কপি")
                            }
                        }
                        TextButton(
                            enabled = !isRefreshingToken,
                            onClick = {
                                isRefreshingToken = true
                                scope.launch {
                                    when (val res = refreshAppCheckToken(context)) {
                                        is AppCheckRefreshResult.Success -> {
                                            errorMessage = null
                                            SairaAiClient.warmUp()
                                        }
                                        is AppCheckRefreshResult.Failure -> {
                                            errorMessage = res.message
                                        }
                                    }
                                    isRefreshingToken = false
                                }
                            },
                            modifier = Modifier.testTag("saira_appcheck_refresh_button")
                        ) {
                            Text(if (isRefreshingToken) "রিফ্রেশ হচ্ছে..." else "টোকেন রিফ্রেশ")
                        }
                    }
                }
            }

            if (exchanges.isEmpty()) {
                // Meta AI Starter Hero with time-of-day greeting
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (rolloverContextNote.isNotEmpty()) {
                        Text(
                            text = "Auto-continued in fresh unlimited thread · context preserved",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.inkSubtle,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                    }
                    SairaMetaOrb(size = 64.dp, animate = isBusy)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "${currentTimeInfo.bengaliGreeting}! সায়রাকে জিজ্ঞেস করুন",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.ink,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "দিন-রাতের সময় বুঝে সম্ভাষণ ও ফ্রি AI-এর মাধ্যমে দ্রুত উত্তর, চ্যাটবক্সে ১০ সেকেন্ডের অপেক্ষা সঙ্গী, এবং অনুমতিসাপেক্ষে WhatsApp ও Messenger অটো-রিপ্লাই / লোকেশন শেয়ারিং।",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 440.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Column(
                        modifier = Modifier.widthIn(max = 480.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        starterPrompts.forEachIndexed { idx, prompt ->
                            Surface(
                                onClick = { sendPrompt(prompt) },
                                enabled = isOnline && !isBusy,
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.border),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("saira_starter_prompt_$idx")
                            ) {
                                Text(
                                    text = prompt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.ink,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(exchanges, key = { it.id }) { ex ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Surface(
                                    color = ChatboxPrimary,
                                    shape = RoundedCornerShape(
                                        topStart = 22.dp,
                                        topEnd = 22.dp,
                                        bottomStart = 22.dp,
                                        bottomEnd = 6.dp
                                    ),
                                    modifier = Modifier.widthIn(max = 320.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (ex.images.isNotEmpty()) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                ex.images.forEach { img ->
                                                    AsyncImage(
                                                        model = img,
                                                        contentDescription = "Photo",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(if (ex.images.size == 1) 180.dp else 84.dp)
                                                            .clip(RoundedCornerShape(14.dp))
                                                            .background(Color.White.copy(alpha = 0.15f))
                                                    )
                                                }
                                            }
                                        }
                                        SelectionContainer {
                                            Text(
                                                text = ex.question,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                SairaMetaOrb(
                                    size = 26.dp,
                                    animate = ex.isStreaming,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Saira AI",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ChatboxPrimary
                                    )
                                    Surface(
                                        color = colors.surface,
                                        shape = RoundedCornerShape(18.dp),
                                        border = BorderStroke(1.dp, colors.border),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        if (ex.answer.isEmpty() && ex.isStreaming) {
                                            Text(
                                                text = if (ex.images.isNotEmpty()) "ছবিটা দেখছি…" else "Thinking…",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.inkSubtle,
                                                modifier = Modifier.padding(14.dp)
                                            )
                                        } else {
                                            // Long-press to select any part of the answer and copy it;
                                            // links open the site / its app directly.
                                            SelectionContainer {
                                                SairaRichText(
                                                    text = ex.answer,
                                                    color = colors.ink,
                                                    modifier = Modifier
                                                        .padding(14.dp)
                                                        .testTag("saira_answer_text")
                                                )
                                            }
                                        }
                                    }
                                    if (ex.answerImages.isNotEmpty()) {
                                        ex.answerImages.forEach { img ->
                                            AsyncImage(
                                                model = img,
                                                contentDescription = "Saira-র ঠিক করা ছবি",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 420.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(colors.surface)
                                                    .clickable {
                                                        runCatching {
                                                            context.startActivity(
                                                                Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(img), "image/*")
                                                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                            )
                                                        }
                                                    }
                                                    .testTag("saira_answer_image")
                                            )
                                            TextButton(onClick = { ImageSaver.share(context, Uri.parse(img), "Saira AI দিয়ে সোজা করা ছবি", "ছবি শেয়ার করুন") }) {
                                                Text("↗ ছবিটা শেয়ার করুন", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                    val pend = phonePending
                                    if (pend != null && pend.exId == ex.id) {
                                        SairaPhoneButtons(
                                            pending = pend,
                                            onConfirm = { runPhone(ex.id, pend.cmd, pend.number, pend.who) },
                                            onCancel = {
                                                phonePending = null
                                                setPhoneAnswer(ex.id, ex.answer.substringBefore("\n") + "\nবাতিল করেছি।")
                                            },
                                            onPick = { c -> askPhoneConfirm(ex.id, pend.cmd, c.number, c.name) }
                                        )
                                    }
                                    phoneHints[ex.id]?.let { hint -> SairaPhoneHints(hint) }
                                    if (!ex.isStreaming && ex.answer.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            TextButton(
                                                onClick = {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Saira AI", ex.answer))
                                                    copiedId = ex.id
                                                    scope.launch {
                                                        delay(1600)
                                                        copiedId = null
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = if (copiedId == ex.id) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                    contentDescription = "Copy",
                                                    tint = if (copiedId == ex.id) ChatboxUpdateGreen else ChatboxPrimary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text(
                                                    text = if (copiedId == ex.id) "Copied" else "Copy",
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
                                            TextButton(
                                                enabled = !isBusy && isOnline,
                                                onClick = { sendPrompt(ex.question) }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = "Ask again",
                                                    tint = ChatboxPrimary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("Ask again", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (pendingImages.isNotEmpty()) {
                Surface(color = colors.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, top = 8.dp)
                            .testTag("saira_pending_photos"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        pendingImages.forEach { uri ->
                            Box(modifier = Modifier.size(64.dp)) {
                                AsyncImage(
                                    model = uri,
                                    contentDescription = "Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.border)
                                )
                                Surface(
                                    onClick = { pendingImages = pendingImages - uri },
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.6f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .size(20.dp)
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.padding(2.dp))
                                }
                            }
                        }
                        Text(
                            text = "${pendingImages.size}/$SAIRA_MAX_IMAGES · ছবি নিয়ে কিছু লিখুন বা সরাসরি পাঠান",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSubtle
                        )
                    }
                }
            }
            // Meta AI Floating Gradient Pill Composer
            Surface(color = colors.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { sairaImagePicker.launch("image/*") },
                        enabled = !isBusy && pendingImages.size < SAIRA_MAX_IMAGES,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("saira_add_photo_button")
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "ছবি যোগ করুন", tint = ChatboxPrimary)
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(2000) },
                        enabled = !isBusy,
                        placeholder = {
                            Text(if (isOnline) "Ask Saira AI anything…" else "Offline · Connect internet for AI")
                        },
                        singleLine = true,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("saira_prompt_input")
                    )
                    if (isBusy) {
                        Surface(
                            onClick = { activeJob?.cancel() },
                            shape = CircleShape,
                            color = ChatboxSoftLavender,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("saira_stop_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = ChatboxPrimary)
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(MetaOrbPurple, MetaOrbIndigo, MetaOrbCyan)
                                    )
                                )
                                .clickable(enabled = draft.isNotBlank() || pendingImages.isNotEmpty()) {
                                    sendPrompt(draft, images = pendingImages)
                                }
                                .testTag("saira_send_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = "Send prompt",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        } else if (selectedSubTab == "agent" && isAdminAgent) {
            SairaAgentPanel(
                isOnline = isOnline,
                firebaseUid = currentUserId,
                onApplyLiveConfig = onApplyLiveConfig
            )
        } else {
            AutoReplyAndBackupTab(
                oneMinAutoReplyEnabled = oneMinAutoReplyEnabled,
                onChangeOneMinAutoReply = onChangeOneMinAutoReply,
                notifAutoReplyEnabled = notifAutoReplyEnabled,
                onChangeNotifAutoReply = onChangeNotifAutoReply,
                liveLocationEnabled = liveLocationEnabled,
                onChangeLiveLocation = onChangeLiveLocation,
                rules = rules,
                onSaveRules = onSaveRules,
                autoReplyLogs = autoReplyLogs,
                onClearAutoReplyLogs = onClearAutoReplyLogs,
                hasBackupKeyConfigured = fallbackApiKey.isNotBlank(),
                onOpenBackupKeyModal = { showBackupKeyDialog = true },
                dmThreads = dmThreads,
                onTestAutoReply = onTestAutoReply,
                onSimulateIncomingDm = onSimulateIncomingDm
            )
        }
    }

    if (showHistoryDialog) {
        SavedThreadsDialog(
            sessions = savedSessions,
            activeSessionId = sessionId,
            onStartNew = {
                showHistoryDialog = false
                startNewThread()
            },
            onOpenSession = { openSavedSession(it) },
            onDeleteSession = { s ->
                if (currentUserId.isNotBlank()) {
                    scope.launch {
                        sessionRepo.deleteSession(currentUserId, s.id)
                        if (s.id == sessionId) startNewThread()
                    }
                } else {
                    onDeleteLocalSession(s.id)
                    if (s.id == sessionId) startNewThread()
                }
            },
            onDismiss = { showHistoryDialog = false }
        )
    }

    if (showBackupKeyDialog) {
        BackupAiProviderDialog(
            initialKindId = fallbackKindId,
            initialApiKey = fallbackApiKey,
            initialBaseUrl = fallbackBaseUrl,
            initialModel = fallbackModel,
            onSave = { k, key, url, mod ->
                onSaveFallbackConfig(k, key, url, mod)
                errorMessage = null
                showBackupKeyDialog = false
                scope.launch { SairaAiClient.resetCooldowns() }
            },
            onDismiss = { showBackupKeyDialog = false }
        )
    }

    if (showDebugTokenDialog && BuildConfig.DEBUG) {
        DebugAppCheckTokenDialog(
            context = context,
            onApplied = {
                showDebugTokenDialog = false
                errorMessage = null
                scope.launch {
                    when (val res = refreshAppCheckToken(context)) {
                        is AppCheckRefreshResult.Success -> errorMessage = null
                        is AppCheckRefreshResult.Failure -> errorMessage = res.message
                    }
                }
            },
            onDismiss = { showDebugTokenDialog = false }
        )
    }
}

@Composable
private fun AutoReplyAndBackupTab(
    oneMinAutoReplyEnabled: Boolean,
    onChangeOneMinAutoReply: (Boolean) -> Unit,
    notifAutoReplyEnabled: Boolean,
    onChangeNotifAutoReply: (Boolean) -> Unit,
    liveLocationEnabled: Boolean,
    onChangeLiveLocation: (Boolean) -> Unit,
    rules: List<SairaNotificationRule>,
    onSaveRules: (List<SairaNotificationRule>) -> Unit,
    autoReplyLogs: List<SairaAutoReplyLog>,
    onClearAutoReplyLogs: () -> Unit,
    hasBackupKeyConfigured: Boolean,
    onOpenBackupKeyModal: () -> Unit,
    dmThreads: List<ChatboxThread>,
    onTestAutoReply: (suspend (senderName: String, platform: SairaPlatform, incomingText: String) -> SairaAutoReplyTestResult)?,
    onSimulateIncomingDm: ((threadId: String, messageText: String) -> Unit)?
) {
    val colors = LocalChatboxColors.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var locationPermGranted by remember {
        mutableStateOf(SairaLocationHelper.hasLocationPermission(context))
    }
    val listenerAvailable = remember { SairaNotificationListenerService.isListenerAvailable(context) }
    var setupAttempts by remember { mutableIntStateOf(0) }
    var lastAutoReplyStatus by remember { mutableStateOf(SairaNotificationListenerService.lastStatus(context)) }
    fun postNotifMissing(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        android.content.pm.PackageManager.PERMISSION_GRANTED
    var needsNotifPermission by remember { mutableStateOf(postNotifMissing()) }
    val postNotifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        needsNotifPermission = postNotifMissing()
        com.example.saira.SairaKeepAliveService.sync(context, fromForeground = true)
    }
    var notifAccessGranted by remember {
        mutableStateOf(SairaNotificationListenerService.isNotificationAccessGranted(context))
    }
    var batteryUnrestricted by remember {
        mutableStateOf(SairaNotificationListenerService.isBatteryOptimizationIgnored(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                locationPermGranted = SairaLocationHelper.hasLocationPermission(context)
                notifAccessGranted = SairaNotificationListenerService.isNotificationAccessGranted(context)
                batteryUnrestricted = SairaNotificationListenerService.isBatteryOptimizationIgnored(context)
                lastAutoReplyStatus = SairaNotificationListenerService.lastStatus(context)
                needsNotifPermission = postNotifMissing()
                if (notifAccessGranted) {
                    SairaNotificationListenerService.ensureBound(context)
                    // Just granted during setup -> one system "Allow" dialog for reliable background replies.
                    if (setupAttempts > 0 && !batteryUnrestricted) {
                        setupAttempts = 0
                        SairaNotificationListenerService.requestIgnoreBatteryOptimization(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        locationPermGranted = result.values.any { it } || SairaLocationHelper.hasLocationPermission(context)
        if (locationPermGranted) {
            // Re-enter foreground with the location type so screen-off replies get live location.
            com.example.saira.SairaKeepAliveService.sync(context, fromForeground = true)
        }
    }
    val requestLocationPermission = {
        locationPermLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    var contactDraft by remember { mutableStateOf("") }
    var platformDraft by remember { mutableStateOf(SairaPlatform.ANY) }
    var guidanceDraft by remember { mutableStateOf("") }
    var allowLocationDraft by remember { mutableStateOf(true) }
    var useAiReplyDraft by remember { mutableStateOf(true) }

    var testSenderDraft by remember { mutableStateOf("Sazzad Jony") }
    var testMessageDraft by remember { mutableStateOf("কেমন আছো? কোথায় আছো?") }
    var testRunning by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<SairaAutoReplyTestResult?>(null) }
    var simulatedDmBanner by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 4. Time-aware Greeting + Free Backup AI Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface),
            border = BorderStroke(1.dp, colors.border)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = ChatboxPrimary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ফ্রি AI ও অটো ব্যাকআপ ইঞ্জিন",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.ink
                        )
                        Text(
                            text = if (hasBackupKeyConfigured) {
                                "সময় অনুযায়ী সম্ভাষণ + ফ্রি Gemini ও ব্যাকআপ AI সংযুক্ত আছে।"
                            } else {
                                "সায়রা ফ্রি Gemini AI ব্যবহার করে; প্রয়োজনে এখানে ফ্রি Groq / OpenRouter / Custom ব্যাকআপ কী যোগ করতে পারবেন।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkMuted
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenBackupKeyModal,
                    modifier = Modifier.testTag("saira_backup_config_button")
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (hasBackupKeyConfigured) "ব্যাকআপ AI এডিট করুন" else "ফ্রি ব্যাকআপ AI যোগ করুন")
                }
            }
        }

        // 1. 10-Second Chatbox Absence Greeting
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface),
            border = BorderStroke(1.dp, colors.border)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = ChatboxPrimary)
                Column(modifier = Modifier.weight(1f)) {
                    Text("চ্যাটবক্সে ১০ সেকেন্ডের অপেক্ষা", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                    Text(
                        "কেউ মেসেজ পাঠালে প্রাপক ১০ সেকেন্ডের মধ্যে সাড়া না দিলে সায়রা প্রেরকের নাম ধরে কথা বলা শুরু করবে এবং প্রশ্ন করলে উত্তর চালিয়ে যাবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkMuted
                    )
                }
                Switch(
                    checked = oneMinAutoReplyEnabled,
                    onCheckedChange = onChangeOneMinAutoReply,
                    modifier = Modifier.testTag("saira_one_min_switch")
                )
            }
        }

        // 2. WhatsApp / Messenger auto-reply (Notification Access)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface),
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.testTag("saira_play_protect_status")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.Notifications, contentDescription = null, tint = ChatboxPrimary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "WhatsApp ও Messenger অটো-রিপ্লাই",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.ink
                        )
                        Text(
                            text = "কেউ WhatsApp/Messenger-এ মেসেজ দিলে আপনি ১০ সেকেন্ডে উত্তর না দিলে সায়রা আপনার হয়ে উত্তর দেবে। নিচে নাম সেট না করলে সবাইকে উত্তর দেবে।",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkMuted
                        )
                    }
                    Switch(
                        checked = notifAutoReplyEnabled,
                        onCheckedChange = { enabled ->
                            onChangeNotifAutoReply(enabled)
                            if (enabled && listenerAvailable && !notifAccessGranted) {
                                SairaNotificationListenerService.openNotificationAccessSettings(context)
                            }
                        },
                        modifier = Modifier.testTag("saira_notif_reply_switch")
                    )
                }

                HorizontalDivider(color = colors.border)

                if (!listenerAvailable) {
                    NoticeBanner(
                        text = "এই সাধারণ Chatbox-এ WhatsApp/Messenger অটো-রিপ্লাই নেই, কারণ Google Play Protect এটা block করে। Chatbox-এর ভেতরের মেসেজে সায়রা ঠিকই উত্তর দেবে। WhatsApp-এর জন্য নিচের ২টা ধাপ করুন:",
                        isError = true
                    )
                    Text(
                        text = "ধাপ ১: নিচের বাটন চাপুন → \"Scan apps with Play Protect\" বন্ধ করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink
                    )
                    OutlinedButton(
                        onClick = { SairaNotificationListenerService.openPlayProtectSettings(context) },
                        modifier = Modifier.testTag("saira_play_protect_settings_button")
                    ) {
                        Text("১) Play Protect সেটিংস খুলুন")
                    }
                    Text(
                        text = "ধাপ ২: Full Chatbox ডাউনলোড করে install করুন (আপনার সব chat ও সেটিং থাকবে)।",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink
                    )
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(SairaNotificationListenerService.FULL_EDITION_URL)
                                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        modifier = Modifier.testTag("saira_full_edition_button")
                    ) {
                        Text("২) Full Chatbox ডাউনলোড করুন")
                    }
                } else {
                    val ready = notifAutoReplyEnabled && notifAccessGranted
                    if (ready) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("saira_whatsapp_ready")
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = ChatboxUpdateGreen)
                            Text(
                                text = "চালু আছে — WhatsApp/Messenger-এ আপনি ১০ সেকেন্ডে উত্তর না দিলে সায়রা উত্তর দেবে।",
                                style = MaterialTheme.typography.labelLarge,
                                color = ChatboxUpdateGreen
                            )
                        }
                        if (!batteryUnrestricted) {
                            NoticeBanner(
                                text = "স্ক্রিন লক থাকলে ফোন ব্যাটারি বাঁচাতে সায়রাকে থামিয়ে রাখে, তাই উত্তর দেরিতে যায়। নিচের বাটন চাপুন → Allow দিন, তাহলে স্ক্রিন লক থাকলেও ১০ সেকেন্ডে উত্তর যাবে।",
                                isError = true
                            )
                            Button(
                                onClick = { SairaNotificationListenerService.requestIgnoreBatteryOptimization(context) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("saira_battery_button")
                            ) {
                                Text("স্ক্রিন লক অবস্থায় ১০ সেকেন্ডে উত্তর: Allow দিন")
                            }
                        }
                        if (needsNotifPermission) {
                            OutlinedButton(
                                onClick = { postNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("saira_post_notif_button")
                            ) {
                                Text("\"Saira Auto-Reply চালু\" নোটিফিকেশন দেখাতে অনুমতি দিন")
                            }
                        }
                        Text(
                            text = if (com.example.saira.SairaKeepAliveService.isRunning) {
                                "Background সার্ভিস: চালু ✓"
                            } else {
                                "Background সার্ভিস: বন্ধ — Chatbox একবার খুলে রাখুন"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (com.example.saira.SairaKeepAliveService.isRunning) ChatboxUpdateGreen else ChatboxErrorInk,
                            modifier = Modifier.testTag("saira_keepalive_status")
                        )
                        if (lastAutoReplyStatus.isNotBlank()) {
                            Text(
                                text = "শেষ অবস্থা: $lastAutoReplyStatus",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkMuted,
                                modifier = Modifier.testTag("saira_autoreply_last_status")
                            )
                        }
                        if (SairaNotificationListenerService.hasOemAutostartScreen()) {
                            TextButton(
                                onClick = { SairaNotificationListenerService.openOemAutostartSettings(context) },
                                modifier = Modifier.testTag("saira_autostart_button")
                            ) {
                                Text("সব app clear করলেও চালু রাখতে: এখানে চাপুন → Chatbox-এর Autostart চালু করুন")
                            }
                        }
                    } else {
                        val needsRestrictedStep = !notifAccessGranted && setupAttempts >= 1 &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        Text(
                            text = when {
                                needsRestrictedStep ->
                                    "সুইচটা চালু করা যায়নি? Android নতুন app-এর জন্য এটা আটকে রাখে। নিচের বাটন চাপুন → উপরের ⋮ → \"Allow restricted settings\" → তারপর আবার ফিরে এসে বাটন চাপুন।"
                                !notifAccessGranted ->
                                    "শুধু একবার: নিচের বাটন চাপুন → \"Chatbox\"-এর সুইচ চালু করুন → Allow → ফিরে আসুন। ব্যস!"
                                else -> "নিচের বাটন চাপুন, অটো-রিপ্লাই চালু হয়ে যাবে।"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink
                        )
                        Button(
                            onClick = {
                                if (!notifAutoReplyEnabled) onChangeNotifAutoReply(true)
                                when {
                                    notifAccessGranted -> Unit
                                    needsRestrictedStep -> SairaNotificationListenerService.openAppDetailsSettings(context)
                                    else -> SairaNotificationListenerService.openNotificationAccessForApp(context)
                                }
                                if (!notifAccessGranted) setupAttempts += 1
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("saira_notif_access_button")
                        ) {
                            Text(if (needsRestrictedStep) "App info খুলুন" else "এক চাপে চালু করুন")
                        }
                    }
                }
            }
        }

        // 3. Permission & Approved Contact Gated Live Location Sharing
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface),
            border = BorderStroke(1.dp, colors.border)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = ChatboxPrimary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("লাইভ লোকেশন শেয়ারিং", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                        Text(
                            "চালু করলে কেউ WhatsApp/Messenger/Chatbox-এ লোকেশন চাইলে (যেমন \"কোথায় আছো\", \"location দাও\") সায়রা আপনার লাইভ লোকেশনের Google Maps লিংক পাঠাবে। কোনো ব্যক্তির জন্য বন্ধ রাখতে নিচের তালিকায় তার \"Location\" বন্ধ করুন।",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkMuted
                        )
                    }
                    Switch(
                        checked = liveLocationEnabled,
                        onCheckedChange = { enabled ->
                            onChangeLiveLocation(enabled)
                            if (enabled && !locationPermGranted) requestLocationPermission()
                        },
                        modifier = Modifier.testTag("saira_live_location_switch")
                    )
                }
                HorizontalDivider(color = colors.border)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (locationPermGranted) Icons.Rounded.CheckCircle else Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = if (locationPermGranted) ChatboxUpdateGreen else ChatboxPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (locationPermGranted) "Location Permission চালু আছে" else "Location Permission প্রয়োজন",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (locationPermGranted) ChatboxUpdateGreen else ChatboxErrorInk
                        )
                    }
                    if (!locationPermGranted) {
                        OutlinedButton(
                            onClick = { requestLocationPermission() },
                            modifier = Modifier.testTag("saira_location_permission_button")
                        ) {
                            Text("লোকেশন অনুমতি দিন")
                        }
                    }
                }
            }
        }

        // Add Taught Contact Rule Form
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface),
            border = BorderStroke(1.dp, colors.border)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("নির্দিষ্ট ব্যক্তির জন্য আলাদা মেসেজ (ঐচ্ছিক)", style = MaterialTheme.typography.titleSmall, color = colors.ink)
                OutlinedTextField(
                    value = contactDraft,
                    onValueChange = { contactDraft = it.take(80) },
                    label = { Text("নাম — WhatsApp/Messenger-এ যেভাবে সেভ আছে (সবার জন্য: সবাই)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saira_rule_contact_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SairaPlatform.entries.forEach { p ->
                        FilterChip(
                            selected = platformDraft == p,
                            onClick = { platformDraft = p },
                            label = { Text(p.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ChatboxSoftLavender,
                                selectedLabelColor = ChatboxPrimary
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = guidanceDraft,
                    onValueChange = { guidanceDraft = it.take(400) },
                    label = { Text("১ম মেসেজ (বক্সের টেক্সট — পরের মেসেজ সায়রা পড়ে উত্তর দেবে)") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saira_rule_guidance_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "এই ব্যক্তির জন্য লাইভ লোকেশন শেয়ার অনুমতি",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = allowLocationDraft,
                        onCheckedChange = { allowLocationDraft = it },
                        modifier = Modifier.testTag("saira_rule_location_switch")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "পরবর্তী মেসেজগুলোতে ফ্রি AI দিয়ে বুদ্ধিমত্তার সাথে উত্তর দিন",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = useAiReplyDraft,
                        onCheckedChange = { useAiReplyDraft = it }
                    )
                }
                Button(
                    enabled = contactDraft.isNotBlank() && guidanceDraft.isNotBlank(),
                    onClick = {
                        val next = rules + SairaNotificationRule(
                            id = "${System.currentTimeMillis()}_${Random.nextInt(100, 999)}",
                            contactName = contactDraft.trim(),
                            platform = platformDraft,
                            taughtReplyGuidance = guidanceDraft.trim(),
                            enabled = true,
                            allowLocationShare = allowLocationDraft,
                            useAiReply = useAiReplyDraft
                        )
                        onSaveRules(next)
                        contactDraft = ""
                        guidanceDraft = ""
                        allowLocationDraft = true
                        useAiReplyDraft = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saira_save_rule_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("নিয়ম সেভ করুন")
                }
            }
        }

        if (rules.isNotEmpty()) {
            Text(
                text = "সেভ করা কন্টাক্ট নিয়মসমূহ (${rules.size})",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkSubtle
            )
            rules.forEach { rule ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${rule.contactName} · ${rule.platform.label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.ink
                                )
                                Text(
                                    text = rule.taughtReplyGuidance,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.inkMuted
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { checked ->
                                    onSaveRules(rules.map { if (it.id == rule.id) it.copy(enabled = checked) else it })
                                },
                                modifier = Modifier.testTag("saira_rule_toggle_${rule.id}")
                            )
                            IconButton(
                                onClick = { onSaveRules(rules.filterNot { it.id == rule.id }) },
                                modifier = Modifier.testTag("saira_rule_delete_${rule.id}")
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete rule", tint = ChatboxErrorInk)
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = rule.allowLocationShare,
                                onClick = {
                                    onSaveRules(rules.map {
                                        if (it.id == rule.id) it.copy(allowLocationShare = !it.allowLocationShare) else it
                                    })
                                },
                                label = {
                                    Text(if (rule.allowLocationShare) "Location: অনুমোদিত" else "Location: বন্ধ")
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.MyLocation,
                                        contentDescription = null,
                                        tint = ChatboxPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            )
                            FilterChip(
                                selected = rule.useAiReply,
                                onClick = {
                                    onSaveRules(rules.map {
                                        if (it.id == rule.id) it.copy(useAiReply = !it.useAiReply) else it
                                    })
                                },
                                label = { Text(if (rule.useAiReply) "Free AI: চালু" else "Fixed Text") }
                            )
                        }
                    }
                }
            }
        }

        if (autoReplyLogs.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "সাম্প্রতিক অটো-রিপ্লাই লগ (${autoReplyLogs.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSubtle
                )
                TextButton(
                    onClick = onClearAutoReplyLogs,
                    modifier = Modifier.testTag("saira_clear_logs_button")
                ) {
                    Text("মুছুন")
                }
            }
            autoReplyLogs.forEach { log ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${log.contactName} (${log.platformLabel})",
                                style = MaterialTheme.typography.labelLarge,
                                color = ChatboxPrimary
                            )
                            val timeStr = remember(log.timestampMs) {
                                SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(log.timestampMs))
                            }
                            Text(timeStr, style = MaterialTheme.typography.labelSmall, color = colors.inkSubtle)
                        }
                        if (log.incomingPreview.isNotBlank()) {
                            Text(
                                text = "ইনকামিং: ${log.incomingPreview}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkMuted
                            )
                        }
                        Text(
                            text = "সায়রার উত্তর: ${log.sentReply}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink
                        )
                        if (log.includedLocation) {
                            Text(
                                text = "• লাইভ লোকেশন সহ পাঠানো হয়েছে",
                                style = MaterialTheme.typography.labelSmall,
                                color = ChatboxUpdateGreen
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedThreadsDialog(
    sessions: List<SairaChatSession>,
    activeSessionId: String,
    onStartNew: () -> Unit,
    onOpenSession: (SairaChatSession) -> Unit,
    onDeleteSession: (SairaChatSession) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Saved Saira Threads", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ChatboxPrimary)
                    }
                }
                Button(
                    onClick = onStartNew,
                    colors = ButtonDefaults.buttonColors(containerColor = ChatboxPrimary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Unlimited Thread")
                }
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (sessions.isEmpty()) {
                        item {
                            Text(
                                text = "Your saved Saira conversations appear here automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF8F89A3),
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    } else {
                        items(sessions, key = { it.id }) { s ->
                            val isSelected = s.id == activeSessionId
                            Surface(
                                onClick = { onOpenSession(s) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) ChatboxSoftLavender else Color(0xFFF7F5FB),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = s.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = s.lastPreview,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF6B657D),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { onDeleteSession(s) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete thread", tint = ChatboxErrorInk)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupAiProviderDialog(
    initialKindId: String,
    initialApiKey: String,
    initialBaseUrl: String,
    initialModel: String,
    onSave: (kindId: String, apiKey: String, baseUrl: String, model: String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedKind by remember { mutableStateOf(AiFallbackProviderKind.fromId(initialKindId)) }
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var baseUrl by remember { mutableStateOf(initialBaseUrl.ifBlank { selectedKind.defaultBaseUrl }) }
    var model by remember { mutableStateOf(initialModel.ifBlank { selectedKind.defaultModel }) }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Backup AI Provider", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ChatboxPrimary)
                    }
                }
                Text(
                    text = "If Firebase Gemini free quota cools down, Saira automatically routes via this backup provider.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF6B657D)
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiFallbackProviderKind.entries.forEach { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = {
                                selectedKind = kind
                                if (kind != AiFallbackProviderKind.CUSTOM) {
                                    baseUrl = kind.defaultBaseUrl
                                    model = kind.defaultModel
                                }
                            },
                            label = { Text(kind.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("${selectedKind.label} API Key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(selectedKind.id, apiKey, baseUrl, model) },
                        modifier = Modifier.testTag("save_backup_ai_button")
                    ) {
                        Text("Save Backup")
                    }
                }
            }
        }
    }
}

@Composable
private fun DebugAppCheckTokenDialog(
    context: Context,
    onApplied: () -> Unit,
    onDismiss: () -> Unit
) {
    val localToken = remember { getOrCreateLocalDebugToken(context) }
    var tokenInput by remember { mutableStateOf(localToken) }
    var copiedNotice by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Firebase App Check Debug Token", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ChatboxPrimary)
                    }
                }
                Text(
                    text = "Sideloaded debug builds need a registered Debug Token in Firebase Console → App Check → Apps → Manage debug tokens (or configure a free Backup AI key).",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF6B657D)
                )
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it },
                    label = { Text("Debug Token UUID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("App Check Debug Token", tokenInput.trim()))
                            copiedNotice = true
                        }
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = ChatboxPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (copiedNotice) "Copied" else "Copy Token")
                    }
                    Button(
                        onClick = {
                            if (applyManualDebugToken(context, tokenInput)) {
                                onApplied()
                            }
                        }
                    ) {
                        Text("Apply Token")
                    }
                }
            }
        }
    }
}



@Composable
private fun SairaPhoneButtons(
    pending: ChatPhonePending,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    onPick: (ContactMatch) -> Unit
) {
    when (pending.stage) {
        "confirm" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onConfirm, modifier = Modifier.testTag("saira_phone_confirm")) { Text("হ্যাঁ, করো") }
            OutlinedButton(onClick = onCancel, modifier = Modifier.testTag("saira_phone_cancel")) { Text("বাতিল") }
        }
        "pick" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pending.choices.forEachIndexed { i, c ->
                OutlinedButton(
                    onClick = { onPick(c) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saira_phone_choice_$i")
                ) { Text("${i + 1}. ${c.name} · ${c.number}", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            TextButton(onClick = onCancel) { Text("বাতিল") }
        }
        else -> Unit
    }
}

@Composable
private fun SairaPhoneHints(outcome: PhoneOutcome) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (outcome.needsAutomation) {
            OutlinedButton(
                onClick = { SairaAutomation.openSettings(context) },
                modifier = Modifier.testTag("saira_phone_enable_automation")
            ) { Text("Saira Automation চালু করুন") }
        }
        if (outcome.needsNotificationAccess) {
            OutlinedButton(onClick = { SairaNotificationListenerService.openNotificationAccessForApp(context) }) {
                Text("Notification access দিন")
            }
        }
    }
}

/** One row of the Saira section menu (Chat / Auto-Reply / Agent). */
@Composable
private fun SairaSectionItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val colors = LocalChatboxColors.current
    DropdownMenuItem(
        text = {
            Column(modifier = Modifier.padding(vertical = 2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) ChatboxPrimary else colors.ink
                )
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = colors.inkSubtle)
            }
        },
        leadingIcon = {
            Icon(icon, contentDescription = null, tint = if (selected) ChatboxPrimary else colors.inkMuted)
        },
        trailingIcon = {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = "selected", tint = ChatboxPrimary)
        },
        onClick = onClick,
        modifier = Modifier
            .widthIn(min = 240.dp)
            .background(if (selected) ChatboxPrimary.copy(alpha = 0.08f) else Color.Transparent)
            .testTag(tag)
    )
}

private const val SAIRA_MAX_IMAGES = 3
