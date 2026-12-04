@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.example.BuildConfig
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.Surface
import com.example.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.flatMapLatest
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ai.SairaPrompts
import com.example.data.model.AppTab
import com.example.data.model.CoreAppTab
import com.example.data.model.OrderStatus
import com.example.data.model.ShopRules
import com.example.data.repository.ShopRepository
import com.example.util.ChatboxNotifier
import androidx.compose.ui.unit.sp
import com.example.ui.components.AppUpdateDetailsDialog
import com.example.ui.components.ChatboxLogoWithUpdateBadge
import com.example.ui.components.CustomMenuContentScreen
import com.example.ui.components.MessengerAvatar
import com.example.ui.components.ProfileModalDialog
import com.example.ui.components.customMenuIconVector
import com.example.ui.screens.ActiveCallTarget
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.CallsActiveCallDialog
import com.example.ui.screens.CallsIncomingCallDialog
import com.example.ui.screens.AuthLoginScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.ChatboxDmScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SairaAiScreen
import com.example.ui.screens.ShopScreen
import com.example.ui.theme.ChatboxPrimary
import com.example.ui.theme.ChatboxSoftLavender
import com.example.ui.theme.ChatboxTheme
import com.example.ui.theme.ChatboxUpdateGreen
import com.example.ui.theme.DmLavenderAccent
import com.example.ui.theme.LocalChatboxColors
import com.example.ui.viewmodel.ChatboxAppViewModel
import kotlinx.coroutines.delay
import java.io.File

private data class NavDestinationItem(
    val id: String,
    val tab: AppTab,
    val label: String,
    val icon: ImageVector
)

@Composable
fun ChatboxRoot(viewModel: ChatboxAppViewModel = viewModel()) {
    val isOnline by viewModel.isOnline.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val loginLanguage by viewModel.loginLanguage.collectAsState()
    val appearance by viewModel.appearance.collectAsState()
    val dynamicConfig by viewModel.dynamicConfig.collectAsState()
    val publicWelcome by viewModel.publicWelcome.collectAsState()
    val openTimeCapsule by viewModel.openTimeCapsule.collectAsState()
    val appUpdate by viewModel.appUpdate.collectAsState()
    val adminAppUpdate by viewModel.adminAppUpdate.collectAsState()
    val isAdmin by viewModel.isAdmin.collectAsState()
    val ownProfile by viewModel.ownProfile.collectAsState()
    val localUserProfile by viewModel.localUserProfile.collectAsState()
    val userAvatarPath by viewModel.userAvatarPath.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val activeThreadId by viewModel.activeThreadId.collectAsState()
    val activeCall by viewModel.activeCall.collectAsState()
    val chatboxArchivedThreads by viewModel.chatboxArchivedThreads.collectAsState()
    val chatboxDeletedAt by viewModel.chatboxDeletedAt.collectAsState()
    val callEngine by viewModel.callEngine.collectAsState()
    val callPermContext = LocalContext.current
    var pendingCallAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val callPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // Proceed either way: without mic/camera the call still rings, just no media.
        pendingCallAction?.invoke()
        pendingCallAction = null
    }
    fun withCallPermissions(isVideo: Boolean, action: () -> Unit) {
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (isVideo) add(Manifest.permission.CAMERA)
        }.filter {
            ContextCompat.checkSelfPermission(callPermContext, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) {
            action()
        } else {
            pendingCallAction = action
            runCatching { callPermLauncher.launch(needed.toTypedArray()) }
                .onFailure { pendingCallAction = null; action() }
        }
    }
    val showProfileDialog by viewModel.showProfileDialog.collectAsState()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsState()
    val chatboxThreads by viewModel.chatboxThreads.collectAsState()
    val chatboxMessages by viewModel.chatboxMessages.collectAsState()
    val chatboxBackupPin by viewModel.chatboxBackupPin.collectAsState()
    val chatboxBlockedThreads by viewModel.chatboxBlockedThreads.collectAsState()
    val chatboxCallLogs by viewModel.chatboxCallLogs.collectAsState()
    val chatboxFavoriteThreads by viewModel.chatboxFavoriteThreads.collectAsState()
    val chatboxScheduledCalls by viewModel.chatboxScheduledCalls.collectAsState()
    val localSairaSessions by viewModel.localSairaSessions.collectAsState()
    val quickReaction by viewModel.quickReaction.collectAsState()
    val sairaOffThreads by viewModel.sairaOffThreads.collectAsState()
    val oneMinAutoReplyEnabled by viewModel.oneMinAutoReplyEnabled.collectAsState()
    val notifAutoReplyEnabled by viewModel.notifAutoReplyEnabled.collectAsState()
    val liveLocationEnabled by viewModel.liveLocationEnabled.collectAsState()
    val dmPeerNicknames by viewModel.dmPeerNicknames.collectAsState()
    val dmMutedPeers by viewModel.dmMutedPeers.collectAsState()
    val sairaRules by viewModel.sairaRules.collectAsState()
    val sairaAutoReplyLogs by viewModel.sairaAutoReplyLogs.collectAsState()
    val fallbackKindId by viewModel.aiFallbackProviderKind.collectAsState()
    val fallbackApiKey by viewModel.aiFallbackApiKey.collectAsState()
    val fallbackBaseUrl by viewModel.aiFallbackBaseUrl.collectAsState()
    val fallbackModel by viewModel.aiFallbackModel.collectAsState()
    val hasCompletedLogin by viewModel.hasCompletedLogin.collectAsState()
    val storedAccountIdentifier by viewModel.storedAccountIdentifier.collectAsState()

    // Survives rotation / theme changes: the intro plays once per app start.
    var splashDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    // Whole-app language: translate fixed UI texts into the language the user picked.
    val chosenLanguage by viewModel.chosenLanguage.collectAsState()
    val i18nContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(chosenLanguage) { com.example.ui.i18n.UiTranslator.setLanguage(i18nContext, chosenLanguage) }
    val uiDictionary by com.example.ui.i18n.UiTranslator.dictionary.collectAsState()
    // Contacts' profile photos by name — for screens (calls) that only know the peer's name.
    val avatarPhotos = remember(chatboxThreads) {
        chatboxThreads.filter { !it.isGroup && it.photoUrl.isNotBlank() }.associate { it.name.trim() to it.photoUrl }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        com.example.ui.components.LocalAvatarPhotos provides avatarPhotos,
        com.example.ui.i18n.LocalUiDictionary provides uiDictionary,
        androidx.compose.ui.platform.LocalLayoutDirection provides
            if (com.example.ui.i18n.UiTranslator.isRtl(chosenLanguage)) androidx.compose.ui.unit.LayoutDirection.Rtl
            else androidx.compose.ui.platform.LocalLayoutDirection.current
    ) {
        val i18nProgress by com.example.ui.i18n.UiTranslator.progress.collectAsState()
        if (i18nProgress >= 0) {
            androidx.compose.ui.window.Popup(alignment = Alignment.TopCenter) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF2A2340),
                    modifier = Modifier.padding(top = 48.dp)
                ) {
                    androidx.compose.material3.Text(
                        text = "🌐 ${com.example.data.model.WorldLanguages.displayLabel(chosenLanguage)} — $i18nProgress%",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
        ChatboxTheme(useLavenderTheme = appearance.theme == "lavender") {
        val colors = LocalChatboxColors.current
        if (!splashDone) {
            com.example.ui.components.ChatboxSplash(
                title = dynamicConfig.appTitle.ifBlank { stringResource(R.string.app_name) },
                tagline = com.example.ui.i18n.tr(stringResource(R.string.app_tagline)),
                onFinished = { splashDone = true }
            )
            return@ChatboxTheme
        }

        val authFlowActive by viewModel.authFlowActive.collectAsState()
        // Only a real Firebase session (number + its own password, Google, or a session
        // that already existed) opens the app. The local "skip" flag counts only in
        // debug/test builds.
        val mayEnterWithoutAccount = BuildConfig.DEBUG && hasCompletedLogin
        if (authFlowActive || (currentUser == null && !mayEnterWithoutAccount)) {
            LaunchedEffect(Unit) { com.example.util.prewarmAppCheck() }
            AuthLoginScreen(
                selectedLanguageCode = loginLanguage,
                initialIdentifier = storedAccountIdentifier,
                onLanguageSelected = viewModel::setLoginLanguage,
                onBackSkipLogin = if (BuildConfig.DEBUG) viewModel::enterAppWithoutLogin else null,
                onLoginWithCredentials = viewModel::loginWithCredentials,
                onCreateAccount = viewModel::createAccountWithCredentials,
                onResetPassword = viewModel::resetAccountPassword,
                onSendResetCode = viewModel::sendResetCodeToGmail,
                onResetWithCode = viewModel::resetPasswordWithGmailCode
            )
            return@ChatboxTheme
        }

        // After login: the Gmail popup blocks everything until a Gmail is linked.
        val gmailRequired by viewModel.gmailRequired.collectAsState()
        if (currentUser != null && gmailRequired) {
            com.example.ui.screens.GmailRequiredDialog(
                needsPassword = remember(currentUser) { viewModel.currentAccountNeedsPassword() },
                onLinkGmail = viewModel::linkGmail,
                onSaveTypedGmail = viewModel::saveTypedGmail,
                knownGmails = viewModel.knownGmails.collectAsState().value,
                useDeviceAccountChooser = true
            )
        }

        val uid = currentUser?.uid.orEmpty()
        // Pull-to-refresh bumps this so the Shop lists re-open their listeners.
        var shopRefreshTick by remember { mutableStateOf(0) }
        // Latest Shop posts for the stories strip on the Chatbox page (signed-in users only).
        val shopFeedContext = LocalContext.current
        val shopFeedRepo = remember { com.example.data.repository.ShopRepository(shopFeedContext.applicationContext) }
        val shopFeed by remember(uid) {
            if (uid.isBlank()) kotlinx.coroutines.flow.flowOf(emptyList<com.example.data.model.ShopProduct>())
            else androidx.compose.runtime.snapshotFlow { shopRefreshTick }.flatMapLatest { kotlinx.coroutines.flow.combine(
                shopFeedRepo.observeProducts(com.example.data.model.ShopKind.NEW),
                shopFeedRepo.observeProducts(com.example.data.model.ShopKind.USED)
            ) { a, b ->
                (a.getOrNull().orEmpty() + b.getOrNull().orEmpty())
                    .filter { it.isAvailable }
                    .sortedByDescending { it.createdAtMs }
                    .take(20)
            } }
        }.collectAsState(initial = emptyList())
        var shopDeepLink by remember { mutableStateOf<com.example.ui.screens.ShopDeepLink?>(null) }
        fun openShop(link: com.example.ui.screens.ShopDeepLink) {
            shopDeepLink = link
            viewModel.selectTab(AppTab.Core(CoreAppTab.SHOP))
        }
        // Show the linked Gmail, never the private "<number>@phone.chatbox.app" login address.
        val knownGmailsForHeader by viewModel.knownGmails.collectAsState()
        val visibleEmail = remember(currentUser, gmailRequired, knownGmailsForHeader) {
            currentUser?.let { u ->
                u.providerData.firstOrNull { it.providerId == "google.com" }?.email
                    ?: u.email?.takeUnless { it.endsWith("@phone.chatbox.app") }
                    ?: knownGmailsForHeader.firstOrNull()
            }
        }
        val effectiveDisplayName = ownProfile?.displayName
            ?: currentUser?.displayName
            ?: localUserProfile.displayName
        val sairaIsOwner = remember(uid, currentUser?.phoneNumber, localUserProfile.phoneNumber) {
            SairaPrompts.isOwnerAccount(uid, currentUser?.phoneNumber, localUserProfile.phoneNumber)
        }
        val sairaOwnerName = remember(ownProfile, localUserProfile, currentUser) {
            (ownProfile?.displayName?.ifBlank { null }
                ?: localUserProfile.displayName.takeIf { it.isNotBlank() && it != "Chatbox User" }
                ?: currentUser?.displayName).orEmpty()
        }

        val navItems = remember(isAdmin, dynamicConfig.customMenus) {
            buildList {
                add(NavDestinationItem("shop", AppTab.Core(CoreAppTab.SHOP), "Shop", Icons.Rounded.Storefront))
                add(NavDestinationItem("chatbox", AppTab.Core(CoreAppTab.CHATBOX), "Chatbox", Icons.Rounded.ChatBubbleOutline))
                add(NavDestinationItem("saira", AppTab.Core(CoreAppTab.SAIRA), "Saira", Icons.Rounded.AutoAwesome))
                add(NavDestinationItem("calls", AppTab.Core(CoreAppTab.CALLS), "Calls", Icons.Rounded.Phone))
                add(NavDestinationItem("profile", AppTab.Core(CoreAppTab.PROFILE), "Profile", Icons.Rounded.Person))
                if (isAdmin) {
                    add(NavDestinationItem("admin", AppTab.Core(CoreAppTab.ADMIN), "Admin", Icons.Rounded.Shield))
                }
                dynamicConfig.customMenus.forEach { menu ->
                    add(
                        NavDestinationItem(
                            id = "custom_${menu.id}",
                            tab = AppTab.Custom(menu),
                            label = menu.label,
                            icon = customMenuIconVector(menu.iconEnum)
                        )
                    )
                }
            }
        }

        // Shop: the admin gets a notification for every new order and a red count on the Shop tab;
        // a 2nd-hand seller gets the same for orders on their own items.
        val shopAlertRepo = remember { ShopRepository(callPermContext.applicationContext) }
        var shopPendingCount by remember { mutableStateOf(0) }
        LaunchedEffect(isAdmin, uid) {
            if (uid.isBlank()) {
                shopPendingCount = 0
                return@LaunchedEffect
            }
            val seen = HashSet<String>()
            var primed = false
            val source = if (isAdmin) shopAlertRepo.observeOrders() else shopAlertRepo.observeOrders(sellerUid = uid)
            source.collect { result ->
                val orders = result.getOrNull()
                    ?.let { all -> if (isAdmin) all else all.filter { it.kind == com.example.data.model.ShopKind.USED } }
                    ?: return@collect
                shopPendingCount = orders.count { it.status == OrderStatus.PENDING }
                if (primed) {
                    orders.filter { it.status == OrderStatus.PENDING && it.id !in seen }.forEach { o ->
                        ChatboxNotifier.notifyMessage(
                            callPermContext,
                            "shop_order_${o.id}",
                            "🛍️ নতুন অর্ডার · ${ShopRules.taka(o.total)}",
                            "${o.customerName} (${o.customerPhone})\n${o.productTitle} ×${o.quantity} · ${o.paymentMethod.label}\n${o.deliveryArea.label}"
                        )
                    }
                }
                orders.forEach { seen += it.id }
                primed = true
            }
        }

        val resolvedTab = remember(selectedTab, navItems) {
            when (val currentTab = selectedTab) {
                is AppTab.Core -> {
                    if (currentTab.tab == CoreAppTab.ADMIN && !isAdmin) {
                        AppTab.Core(CoreAppTab.CHATBOX)
                    } else currentTab
                }
                is AppTab.Custom -> {
                    val customId = currentTab.menu.id
                    navItems.firstOrNull { it.id == "custom_$customId" }?.tab
                        ?: AppTab.Core(CoreAppTab.CHATBOX)
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val useSideRail = maxWidth >= 720.dp

            val mainContent: @Composable (Modifier) -> Unit = { contentMod ->
                // Every page: pull down to refresh (re-opens chats, photos, presence and the Shop lists).
                com.example.ui.components.PullToRefreshPage(
                    onRefresh = {
                        shopRefreshTick++
                        viewModel.refreshLiveData()
                    },
                    modifier = contentMod
                ) {
                    when (resolvedTab) {
                        is AppTab.Core -> when (resolvedTab.tab) {
                            CoreAppTab.CHATBOX -> ChatboxDmScreen(
                                threads = chatboxThreads,
                                activeThreadId = activeThreadId,
                                messagesByThread = chatboxMessages,
                                peerNicknames = dmPeerNicknames,
                                mutedThreadIds = dmMutedPeers,
                                blockedThreadIds = chatboxBlockedThreads,
                                globalQuickReaction = quickReaction,
                                backupPinHint = chatboxBackupPin,
                                publicWelcomeBanner = publicWelcome,
                                timeCapsuleText = openTimeCapsule,
                                isOnline = isOnline,
                                appUpdateActive = appUpdate.active,
                                ownShortId = ownProfile?.shortId?.ifBlank { null } ?: localUserProfile.shortId,
                                onSelectThread = viewModel::selectThread,
                                onSendMessage = { threadId, body, timeStr ->
                                    viewModel.sendChatboxMessage(threadId, body, timeStr)
                                },
                                onSendImage = viewModel::sendChatboxImage,
                                onSendVoice = viewModel::sendChatboxVoice,
                                onCreateDirectThread = viewModel::openOrCreateDirectThread,
                                onCreateGroupWithContact = viewModel::createGroupWithContact,
                                onMarkThreadUnread = viewModel::markThreadUnread,
                                onToggleMute = viewModel::setDmPeerMuted,
                                onUpdateNickname = viewModel::setDmPeerNickname,
                                onThreadQuickReactionChange = viewModel::setThreadQuickReaction,
                                onToggleE2eeVerified = viewModel::setThreadE2eeVerified,
                                onDisappearingChange = viewModel::setThreadDisappearingTimer,
                                onToggleReadReceipts = viewModel::setThreadReadReceipts,
                                onUnlockHistoryWithPin = viewModel::unlockThreadHistoryWithPin,
                                onUpdateBackupPin = viewModel::updateBackupPin,
                                onToggleBlock = viewModel::toggleThreadBlocked,
                                onSubmitReport = viewModel::submitThreadReport,
                                onLogCall = viewModel::logChatboxCall,
                                onStartCallInThread = { tid, isVideo ->
                                    val t = chatboxThreads.firstOrNull { it.id == tid }
                                    if (t != null) {
                                        val name = dmPeerNicknames[t.id]?.takeIf { it.isNotBlank() } ?: t.name
                                        withCallPermissions(isVideo) { viewModel.startCall(t.id, name, isVideo) }
                                    }
                                },
                                onStartCall = { isVideo ->
                                    val t = chatboxThreads.firstOrNull { it.id == activeThreadId } ?: chatboxThreads.firstOrNull()
                                    if (t != null) {
                                        val name = dmPeerNicknames[t.id]?.takeIf { it.isNotBlank() } ?: t.name
                                        withCallPermissions(isVideo) { viewModel.startCall(t.id, name, isVideo) }
                                    }
                                },
                                onAppUpdateClick = { viewModel.openUpdateDialog(true) },
                                onSearchPeer = viewModel::searchPeer,
                                onOpenPeer = viewModel::openChatWithPeer,
                                onRequestLogin = viewModel::requestLogin,
                                sairaOffThreadIds = if (oneMinAutoReplyEnabled) sairaOffThreads else chatboxThreads.map { it.id }.toSet(),
                                onSetThreadSaira = viewModel::setThreadSairaEnabled,
                                onMarkThreadSeen = viewModel::markThreadSeen,
                                archivedThreadIds = chatboxArchivedThreads,
                                deletedChatAt = chatboxDeletedAt,
                                onSetThreadArchived = viewModel::setThreadArchived,
                                onDeleteChat = viewModel::deleteChat,
                                shopFeed = shopFeed,
                                onOpenShopProduct = { p -> openShop(com.example.ui.screens.ShopDeepLink.Product(p.id, p.kind)) },
                                onSellInShop = { openShop(com.example.ui.screens.ShopDeepLink.SellUsed) },
                                onOpenShop = { openShop(com.example.ui.screens.ShopDeepLink.Home) }
                            )
                            CoreAppTab.SAIRA -> SairaAiScreen(
                                currentUserId = uid,
                                isOwner = sairaIsOwner,
                                isAdminAgent = sairaIsOwner || isAdmin,
                                onApplyLiveConfig = viewModel::sairaApplyLiveConfig,
                                ownerName = sairaOwnerName,
                                isOnline = isOnline,
                                appUpdateActive = appUpdate.active,
                                onAppUpdateClick = { viewModel.openUpdateDialog(true) },
                                oneMinAutoReplyEnabled = oneMinAutoReplyEnabled,
                                onChangeOneMinAutoReply = viewModel::setOneMinAutoReplyEnabled,
                                notifAutoReplyEnabled = notifAutoReplyEnabled,
                                onChangeNotifAutoReply = viewModel::setNotifAutoReplyEnabled,
                                liveLocationEnabled = liveLocationEnabled,
                                onChangeLiveLocation = viewModel::setLiveLocationEnabled,
                                rules = sairaRules,
                                onSaveRules = viewModel::saveSairaRules,
                                autoReplyLogs = sairaAutoReplyLogs,
                                onClearAutoReplyLogs = viewModel::clearSairaAutoReplyLogs,
                                fallbackKindId = fallbackKindId,
                                fallbackApiKey = fallbackApiKey,
                                fallbackBaseUrl = fallbackBaseUrl,
                                fallbackModel = fallbackModel,
                                onSaveFallbackConfig = viewModel::saveAiFallbackConfig,
                                sessionRepo = viewModel.sairaSessionRepo,
                                localSessions = localSairaSessions,
                                onSaveLocalExchange = viewModel::saveLocalSairaExchange,
                                onDeleteLocalSession = viewModel::deleteLocalSairaSession,
                                dmThreads = chatboxThreads,
                                onTestAutoReply = { sender, platform, incoming ->
                                    viewModel.testAutoReply(sender, platform, incoming, recordLog = true)
                                },
                                onSimulateIncomingDm = { tid, body ->
                                    viewModel.simulateIncomingChatboxMessage(tid, body, triggerAutoReplyAfterWait = true)
                                }
                            )
                            CoreAppTab.SHOP -> ShopScreen(
                                currentUserId = uid,
                                displayName = effectiveDisplayName.orEmpty(),
                                defaultPhone = (currentUser?.phoneNumber?.ifBlank { null } ?: localUserProfile.phoneNumber).orEmpty(),
                                isAdmin = isAdmin,
                                isOnline = isOnline,
                                appUpdateActive = appUpdate.active,
                                onAppUpdateClick = { viewModel.openUpdateDialog(true) },
                                deepLink = shopDeepLink,
                                onDeepLinkHandled = { shopDeepLink = null },
                                refreshTick = shopRefreshTick
                            )
                            CoreAppTab.CALLS -> CallsScreen(
                                isOnline = isOnline,
                                appUpdateActive = appUpdate.active,
                                callLogs = chatboxCallLogs,
                                threads = chatboxThreads,
                                favoriteThreadIds = chatboxFavoriteThreads,
                                scheduledCalls = chatboxScheduledCalls,
                                onOpenThread = { threadId ->
                                    viewModel.selectThread(threadId)
                                    viewModel.selectTab(AppTab.Core(CoreAppTab.CHATBOX))
                                },
                                onAddOrFindContact = { query ->
                                    viewModel.openOrCreateDirectThread(query, "")
                                },
                                onLogCall = viewModel::logChatboxCall,
                                onStartCall = { tid, peer, video ->
                                    withCallPermissions(video) { viewModel.startCall(tid, peer, video) }
                                },
                                onToggleFavorite = viewModel::toggleFavoriteThread,
                                onScheduleCall = viewModel::scheduleCall,
                                onRemoveScheduledCall = viewModel::removeScheduledCall,
                                onClearCallLogs = viewModel::clearChatboxCallLogs,
                                onAppUpdateClick = { viewModel.openUpdateDialog(true) },
                                onBackToConversations = { viewModel.selectTab(AppTab.Core(CoreAppTab.CHATBOX)) }
                            )
                            CoreAppTab.PROFILE -> ProfileScreen(
                                currentUserId = uid,
                                userEmail = visibleEmail,
                                fallbackDisplayName = effectiveDisplayName,
                                ownProfile = ownProfile,
                                localProfile = localUserProfile,
                                blockedThreadIds = chatboxBlockedThreads,
                                chatboxThreads = chatboxThreads,
                                avatarPath = userAvatarPath,
                                isOnline = isOnline,
                                isAdmin = isAdmin,
                                loginLanguage = loginLanguage,
                                quickReaction = quickReaction,
                                oneMinAutoReplyEnabled = oneMinAutoReplyEnabled,
                                liveLocationEnabled = liveLocationEnabled,
                                appearance = appearance,
                                appUpdate = appUpdate,
                                liveChatRepo = viewModel.liveChatRepo,
                                onPickAvatarUri = viewModel::saveOwnAvatarFromUri,
                                onRemoveAvatar = viewModel::removeOwnAvatar,
                                onProfileUpdated = viewModel::updateOwnProfile,
                                onSaveLocalProfile = viewModel::saveLocalUserProfile,
                                onRetryEnsureProfile = viewModel::retryEnsureOwnProfile,
                                onUnblockThread = viewModel::unblockThread,
                                onQuickReactionChange = viewModel::setQuickReaction,
                                onChangeOneMinAutoReply = viewModel::setOneMinAutoReplyEnabled,
                                onChangeLiveLocation = viewModel::setLiveLocationEnabled,
                                onLanguageSelected = viewModel::setLoginLanguage,
                                onAppUpdateClick = { viewModel.openUpdateDialog(true) },
                                onNavigateTab = { target -> viewModel.selectTab(AppTab.Core(target)) }
                            )
                            CoreAppTab.ADMIN -> AdminScreen(
                                currentUserId = uid,
                                currentUserEmail = currentUser?.email,
                                isOnline = isOnline,
                                appearance = appearance,
                                welcomeBanner = publicWelcome,
                                appUpdate = adminAppUpdate,
                                dynamicConfig = dynamicConfig,
                                authRepo = viewModel.authRepo,
                                sparkAdminRepo = viewModel.sparkAdminRepo,
                                onAppUpdateClick = { viewModel.openUpdateDialog(true) }
                            )
                        }
                        is AppTab.Custom -> CustomMenuContentScreen(
                            menu = resolvedTab.menu,
                            appUpdateActive = appUpdate.active,
                            onAppUpdateClick = { viewModel.openUpdateDialog(true) }
                        )
                    }
                }
            }

            if (useSideRail) {
                Row(modifier = Modifier.fillMaxSize()) {
                    NavigationRail(
                        containerColor = colors.surface,
                        header = {
                            ChatboxLogoWithUpdateBadge(
                                appUpdateActive = appUpdate.active,
                                onUpdateClick = { viewModel.openUpdateDialog(true) },
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    ) {
                        Spacer(Modifier.height(8.dp))
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            navItems.forEach { item ->
                                val selected = isTabSelected(resolvedTab, item.tab)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        NavTabIcon(
                                            item = item,
                                            selected = selected,
                                            displayName = effectiveDisplayName,
                                            avatarPath = userAvatarPath,
                                            badge = if (item.id == "shop") shopPendingCount else 0,
                                            tint = if (selected) ChatboxPrimary else DmLavenderAccent.copy(alpha = 0.72f)
                                        )
                                    },
                                    label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = ChatboxPrimary,
                                        selectedTextColor = ChatboxPrimary,
                                        unselectedIconColor = DmLavenderAccent.copy(alpha = 0.72f),
                                        unselectedTextColor = colors.inkMuted,
                                        indicatorColor = ChatboxSoftLavender
                                    ),
                                    modifier = Modifier.testTag("nav_${item.id}")
                                )
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight(), color = colors.border)
                    mainContent(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                val navBar: @Composable () -> Unit = {
                    if (navItems.size <= 6) {
                        NavigationBar(containerColor = Color.White) {
                            navItems.forEach { item ->
                                val selected = isTabSelected(resolvedTab, item.tab)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        NavTabIcon(
                                            item = item,
                                            selected = selected,
                                            displayName = effectiveDisplayName,
                                            avatarPath = userAvatarPath,
                                            badge = if (item.id == "shop") shopPendingCount else 0,
                                            tint = if (selected) ChatboxPrimary else DmLavenderAccent.copy(alpha = 0.72f)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = ChatboxPrimary,
                                        selectedTextColor = ChatboxPrimary,
                                        unselectedIconColor = DmLavenderAccent.copy(alpha = 0.72f),
                                        unselectedTextColor = colors.inkMuted,
                                        indicatorColor = ChatboxSoftLavender
                                    ),
                                    modifier = Modifier.testTag("nav_${item.id}")
                                )
                            }
                        }
                    } else {
                        Surface(color = Color.White, shadowElevation = 2.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                navItems.forEach { item ->
                                    val selected = isTabSelected(resolvedTab, item.tab)
                                    Surface(
                                        onClick = { viewModel.selectTab(item.tab) },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected) ChatboxSoftLavender else Color.Transparent,
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 64.dp, minHeight = 52.dp)
                                            .testTag("nav_${item.id}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            NavTabIcon(
                                                item = item,
                                                selected = selected,
                                                displayName = effectiveDisplayName,
                                                avatarPath = userAvatarPath,
                                                badge = if (item.id == "shop") shopPendingCount else 0,
                                                tint = if (selected) ChatboxPrimary else DmLavenderAccent.copy(alpha = 0.72f)
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = item.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) ChatboxPrimary else colors.inkMuted,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (appearance.menu == "top") {
                    Scaffold(
                        containerColor = colors.background,
                        topBar = navBar
                    ) { innerPadding ->
                        mainContent(Modifier.fillMaxSize().rootContentInsets(innerPadding))
                    }
                } else {
                    Scaffold(
                        containerColor = colors.background,
                        bottomBar = navBar
                    ) { innerPadding ->
                        mainContent(Modifier.fillMaxSize().rootContentInsets(innerPadding))
                    }
                }
            }
        }

        // "Answer" on the incoming-call notification: answer once the app is open (mic/camera asked first).
        val answerRequest by viewModel.answerRequest.collectAsState()
        LaunchedEffect(answerRequest, activeCall?.callId, activeCall?.phase) {
            val req = answerRequest ?: return@LaunchedEffect
            val call = activeCall
            if (call == null || call.callId != req || !call.isIncoming || call.phase != "ringing") {
                if (call == null || call.callId != req) viewModel.consumeAnswerRequest()
                return@LaunchedEffect
            }
            viewModel.consumeAnswerRequest()
            withCallPermissions(call.isVideo) { viewModel.acceptCall() }
        }

        // Global call UI: rings on the callee, connected timer on both sides.
        activeCall?.let { call ->
            if (call.isIncoming && call.phase == "ringing") {
                CallsIncomingCallDialog(
                    peerName = call.peerName,
                    isVideo = call.isVideo,
                    onAccept = { withCallPermissions(call.isVideo) { viewModel.acceptCall() } },
                    onDecline = viewModel::declineCall,
                    photoUrl = chatboxThreads.firstOrNull { it.id == call.threadId }?.photoUrl?.ifBlank { null }
                )
            } else {
                CallsActiveCallDialog(
                    target = ActiveCallTarget(
                        threadId = call.threadId,
                        peerName = call.peerName,
                        isVideo = call.isVideo,
                        photoUrl = chatboxThreads.firstOrNull { it.id == call.threadId }?.photoUrl?.ifBlank { null }
                    ),
                    isConnected = call.phase == "connected",
                    connectedAtMs = call.connectedAtMs,
                    peerRinging = call.peerRinging,
                    engine = callEngine?.takeIf { it.callId == call.callId },
                    onMarkMissed = { viewModel.endCall(missed = true) },
                    onEndCall = { durationLabel -> viewModel.endCall(missed = false, durationLabel = durationLabel) },
                    onDismiss = { viewModel.endCall(missed = false, dismissed = true) },
                    onOpenChat = {
                        viewModel.selectThread(call.threadId)
                        viewModel.selectTab(AppTab.Core(CoreAppTab.CHATBOX))
                    }
                )
            }
        }

        if (showProfileDialog) {
            ProfileModalDialog(
                uid = uid,
                email = visibleEmail,
                fallbackDisplayName = effectiveDisplayName,
                localProfile = localUserProfile,
                isOnline = isOnline,
                liveChatRepo = viewModel.liveChatRepo,
                onDismiss = { viewModel.openProfileDialog(false) },
                onProfileUpdated = viewModel::updateOwnProfile,
                onSaveLocalProfile = viewModel::saveLocalUserProfile
            )
        }

        if (showUpdateDialog) {
            AppUpdateDetailsDialog(
                appUpdate = appUpdate,
                onDismiss = { viewModel.openUpdateDialog(false) }
            )
        }
    }
    }
}

private fun isTabSelected(current: AppTab, candidate: AppTab): Boolean = when {
    current is AppTab.Core && candidate is AppTab.Core -> current.tab == candidate.tab
    current is AppTab.Custom && candidate is AppTab.Custom -> current.menu.id == candidate.menu.id
    else -> false
}

@Composable
private fun NavTabIcon(
    item: NavDestinationItem,
    selected: Boolean,
    displayName: String,
    avatarPath: String?,
    tint: Color,
    badge: Int = 0
) {
    if (item.tab is AppTab.Core && item.tab.tab == CoreAppTab.PROFILE) {
        val colors = LocalChatboxColors.current
        val hasLocalAvatar = remember(avatarPath) {
            !avatarPath.isNullOrBlank() && File(avatarPath).exists()
        }
        val ringColor = if (selected) ChatboxPrimary else DmLavenderAccent.copy(alpha = 0.55f)
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .border(if (selected) 2.dp else 1.dp, ringColor, CircleShape)
                .padding(1.5.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (hasLocalAvatar) {
                AsyncImage(
                    model = File(avatarPath!!),
                    contentDescription = item.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            } else {
                MessengerAvatar(
                    label = displayName,
                    size = 23.dp,
                    photoUrl = ""
                )
            }
        }
    } else if (item.tab is AppTab.Core && item.tab.tab == CoreAppTab.CHATBOX) {
        val ringColor = if (selected) ChatboxPrimary else DmLavenderAccent.copy(alpha = 0.55f)
        Surface(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .border(if (selected) 2.dp else 1.dp, ringColor, CircleShape)
                .padding(1.dp)
                .clip(CircleShape),
            shape = CircleShape,
            color = Color.White
        ) {
            Image(
                painter = painterResource(R.drawable.saira_asset_5733705484_1),
                contentDescription = item.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else if (item.tab is AppTab.Core && item.tab.tab == CoreAppTab.SAIRA) {
        val ringColor = if (selected) ChatboxPrimary else DmLavenderAccent.copy(alpha = 0.55f)
        Image(
            painter = painterResource(R.drawable.saira_ai_icon),
            contentDescription = item.label,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .border(if (selected) 2.dp else 1.dp, ringColor, CircleShape)
        )
    } else {
        Box {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            if (badge > 0) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFE53935),
                    modifier = Modifier.align(Alignment.TopEnd).padding(start = 14.dp).testTag("nav_badge_${item.id}")
                ) {
                    androidx.compose.material3.Text(
                        text = if (badge > 99) "99+" else badge.toString(),
                        color = Color.White,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}

/** Scaffold padding that also counts as consumed, so `imePadding()` below doesn't add the nav bar twice. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun Modifier.rootContentInsets(padding: androidx.compose.foundation.layout.PaddingValues): Modifier =
    this.padding(padding).consumeWindowInsets(padding)
