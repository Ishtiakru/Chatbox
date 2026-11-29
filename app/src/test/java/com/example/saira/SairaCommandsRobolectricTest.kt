package com.example.saira

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.AppPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SairaCommandsRobolectricTest {

    private lateinit var application: Application

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
    }

    // -------------------------------------------------------------------------
    // Command 1: চ্যাটবক্সে ১ মিনিটের অপেক্ষা (1-Minute Chatbox Absence Greeting)
    // -------------------------------------------------------------------------
    @Test
    fun `command1 one minute absence greeting addresses sender by name and matches time of day`() {
        val morning = SairaTimeGreeting.buildOneMinuteAbsenceFallback("সজীব", "ইশতিয়াক", hourOfDay = 9)
        assertTrue(morning.startsWith("হ্যালো সজীব! সুপ্রভাত"))
        assertTrue(morning.contains("ইশতিয়াক"))

        val afternoon = SairaTimeGreeting.buildOneMinuteAbsenceFallback("Sajib", "Istiak", hourOfDay = 14)
        assertTrue(afternoon.startsWith("হ্যালো Sajib! শুভ দুপুর"))

        val evening = SairaTimeGreeting.buildOneMinuteAbsenceFallback("সজীব", "ইশতিয়াক", hourOfDay = 18)
        assertTrue(evening.startsWith("হ্যালো সজীব! শুভ সন্ধ্যা"))

        val night = SairaTimeGreeting.buildOneMinuteAbsenceFallback("সজীব", "ইশতিয়াক", hourOfDay = 23)
        assertTrue(night.startsWith("হ্যালো সজীব! শুভ রাত্রি"))
    }

    // -------------------------------------------------------------------------
    // Command 2: অনুমতিসাপেক্ষে WhatsApp ও Messenger রিপ্লাই
    // -------------------------------------------------------------------------
    @Test
    fun `command2 notification matcher enforces consent toggle platform and exact contact rule`() {
        val sajibWhatsAppRule = SairaNotificationRule(
            id = "r1",
            contactName = "Sajib",
            platform = SairaPlatform.WHATSAPP,
            taughtReplyGuidance = "আমি এখন কাজে ব্যস্ত আছি, ফ্রি হয়ে কল দেব।",
            enabled = true,
            allowLocationShare = false,
            useAiReply = false
        )
        val rahimaMessengerRule = SairaNotificationRule(
            id = "r2",
            contactName = "Rahima",
            platform = SairaPlatform.MESSENGER,
            taughtReplyGuidance = "একটু পর কথা বলছি।",
            enabled = true
        )
        val disabledRule = SairaNotificationRule(
            id = "r3",
            contactName = "Karim",
            platform = SairaPlatform.ANY,
            taughtReplyGuidance = "হ্যালো",
            enabled = false
        )
        val rules = listOf(sajibWhatsAppRule, rahimaMessengerRule, disabledRule)

        assertNull(
            SairaNotificationMatcher.match(
                notifAutoReplyEnabled = false,
                liveLocationEnabled = false,
                locationPermissionGranted = false,
                packageName = "com.whatsapp",
                senderTitle = "Sajib",
                incomingText = "Kemon acho?",
                isGroupSummary = false,
                rules = rules
            )
        )

        assertNull(
            SairaNotificationMatcher.match(
                notifAutoReplyEnabled = true,
                liveLocationEnabled = false,
                locationPermissionGranted = false,
                packageName = "com.whatsapp",
                senderTitle = "Unknown Stranger",
                incomingText = "Hi",
                isGroupSummary = false,
                rules = rules
            )
        )

        assertNull(
            SairaNotificationMatcher.match(
                notifAutoReplyEnabled = true,
                liveLocationEnabled = false,
                locationPermissionGranted = false,
                packageName = "com.whatsapp",
                senderTitle = "Karim",
                incomingText = "Hi",
                isGroupSummary = false,
                rules = rules
            )
        )

        assertNull(
            SairaNotificationMatcher.match(
                notifAutoReplyEnabled = true,
                liveLocationEnabled = false,
                locationPermissionGranted = false,
                packageName = "com.facebook.orca",
                senderTitle = "Sajib",
                incomingText = "Hello",
                isGroupSummary = false,
                rules = rules
            )
        )

        assertNull(
            SairaNotificationMatcher.match(
                notifAutoReplyEnabled = true,
                liveLocationEnabled = false,
                locationPermissionGranted = false,
                packageName = "com.whatsapp",
                senderTitle = "Sajib",
                incomingText = "2 new messages",
                isGroupSummary = true,
                rules = rules
            )
        )

        val waMatch = SairaNotificationMatcher.match(
            notifAutoReplyEnabled = true,
            liveLocationEnabled = false,
            locationPermissionGranted = false,
            packageName = "com.whatsapp",
            senderTitle = "Sajib (2 messages)",
            incomingText = "Tumi koi?",
            isGroupSummary = false,
            rules = rules
        )
        assertNotNull(waMatch)
        assertEquals(SairaPlatform.WHATSAPP, waMatch!!.platform)
        assertEquals("Sajib", waMatch.normalizedSender)

        val waReply = SairaNotificationMatcher.buildDeterministicReply(
            senderName = waMatch.normalizedSender,
            rule = waMatch.rule,
            locationSnapshot = null,
            hourOfDay = 10
        )
        assertTrue(waReply.contains("হ্যালো Sajib, সুপ্রভাত!"))
        assertTrue(waReply.contains("কাজে ব্যস্ত আছি"))

        val msgMatch = SairaNotificationMatcher.match(
            notifAutoReplyEnabled = true,
            liveLocationEnabled = false,
            locationPermissionGranted = false,
            packageName = "com.facebook.orca",
            senderTitle = "Rahima",
            incomingText = "Ki koro?",
            isGroupSummary = false,
            rules = rules
        )
        assertNotNull(msgMatch)
        assertEquals(SairaPlatform.MESSENGER, msgMatch!!.platform)

        // Expanded WhatsApp/Messenger unread counter formats & bidi marks
        val bowRule = SairaNotificationRule(
            id = "r_bow",
            contactName = "Bow Prodhan~🌸",
            platform = SairaPlatform.ANY,
            taughtReplyGuidance = "সজিব কাজে ব্যস্ত আছে কিছু বলার থাকলে আমাকে বলুন",
            enabled = true
        )
        listOf(
            "\u2068Bow Prodhan~🌸\u2069 (2 new messages)",
            "Bow Prodhan~🌸 (2)",
            "Bow Prodhan~🌸 · 3 messages",
            "Bow Prodhan~🌸 (২টি নতুন মেসেজ)"
        ).forEach { rawTitle ->
            val m = SairaNotificationMatcher.match(
                notifAutoReplyEnabled = true,
                liveLocationEnabled = false,
                locationPermissionGranted = false,
                packageName = "com.whatsapp",
                senderTitle = rawTitle,
                incomingText = "Kothay acho?",
                isGroupSummary = false,
                rules = listOf(bowRule)
            )
            assertNotNull("Expected match for title: $rawTitle", m)
            assertEquals("Bow Prodhan~🌸", m!!.normalizedSender)
        }
    }

    // -------------------------------------------------------------------------
    // End-to-End Auto-Reply Engine + DataStore Verification
    // -------------------------------------------------------------------------
    @Test
    fun `auto reply engine end to end dispatches reply and records log only for consented contact`() = runBlocking {
        val prefs = AppPreferencesRepository(application)
        prefs.clearAutoReplyLogs()
        prefs.setSairaNotifReplyEnabled(true)
        prefs.setSairaLiveLocationEnabled(true)
        prefs.setPeerLocationAllowed("peer_sajib", true)
        prefs.saveSairaNotificationRules(
            listOf(
                SairaNotificationRule(
                    id = "rule_sajib",
                    contactName = "সজীব",
                    platform = SairaPlatform.WHATSAPP,
                    taughtReplyGuidance = "আমি একটু বাইরে আছি।",
                    enabled = true,
                    allowLocationShare = true,
                    useAiReply = false
                )
            )
        )

        assertTrue(prefs.sairaNotifReplyEnabled.first())
        assertTrue(prefs.sairaLiveLocationEnabled.first())
        assertTrue("peer_sajib" in prefs.sairaLiveLocationAllowedPeers.first())

        // Grant coarse location permission & seed ShadowLocationManager
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        val locationManager = application.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val shadowLocationManager = Shadows.shadowOf(locationManager)
        shadowLocationManager.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        val mockLoc = Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = 23.78088
            longitude = 90.27923
            accuracy = 18f
            time = System.currentTimeMillis()
        }
        @Suppress("DEPRECATION")
        shadowLocationManager.setLastKnownLocation(LocationManager.NETWORK_PROVIDER, mockLoc)

        // Capture the dispatched reply via the engine's test dispatch hook
        var capturedReply: String? = null
        SairaAutoReplyEngine.replyDispatcher = { _, _, _, reply ->
            capturedReply = reply
            true
        }
        try {
            suspend fun process(sender: String, text: String) {
                SairaAutoReplyEngine.processNotification(
                    context = application,
                    packageName = "com.whatsapp",
                    senderTitle = sender,
                    incomingText = text,
                    messageTimeMs = System.currentTimeMillis()
                )
            }

            // 1) Unlisted sender -> MUST NOT reply
            process("Stranger", "কই আছো?")
            Shadows.shadowOf(application.mainLooper).idle()
            assertNull(capturedReply)
            assertTrue(prefs.sairaAutoReplyLogs.first().isEmpty())

            // 2) Approved sender asking location -> MUST reply with taught message + Maps link & log it
            process("সজীব", "তোমার লোকেশন দাও, কই আছো?")
            Shadows.shadowOf(application.mainLooper).idle()

            assertNotNull(capturedReply)
            assertTrue(capturedReply!!.contains("হ্যালো সজীব"))
            assertTrue(capturedReply!!.contains("আমি একটু বাইরে আছি।"))
            assertTrue(capturedReply!!.contains("https://maps.google.com/?q=23.78088,90.27923"))

            val logs = prefs.sairaAutoReplyLogs.first()
            assertEquals(1, logs.size)
            assertEquals("সজীব", logs.first().contactName)
            assertEquals("WhatsApp", logs.first().platformLabel)
            assertTrue(logs.first().includedLocation)

            // 3) Duplicate notification with exact same text within window -> MUST be deduplicated
            capturedReply = null
            process("সজীব", "তোমার লোকেশন দাও, কই আছো?")
            Shadows.shadowOf(application.mainLooper).idle()
            assertNull(capturedReply)

            // 4) Immediate follow-up message from same contact -> MUST NOT repeat 1st box reply and MUST answer the question
            capturedReply = null
            process("\u2068সজীব\u2069 (2 messages)", "কখন ফিরবে?")
            Shadows.shadowOf(application.mainLooper).idle()
            assertNotNull(capturedReply)
            assertFalse(capturedReply!!.startsWith("হ্যালো সজীব,"))
            assertFalse(capturedReply!!.contains("আমি একটু বাইরে আছি।"))
            assertTrue(capturedReply!!.contains("সজীব"))
            assertEquals(2, prefs.sairaAutoReplyLogs.first().size)

            // 5) Notification whose latest line is a self-echo -> MUST skip; then new incoming -> MUST reply
            capturedReply = null
            process(
                "সজীব",
                "সজীব: কখন ফিরবে?\nYou: " + prefs.sairaAutoReplyLogs.first().first().sentReply
            )
            Shadows.shadowOf(application.mainLooper).idle()
            assertNull(capturedReply)

            process(
                "সজীব",
                "সজীব: কখন ফিরবে?\nYou: " + prefs.sairaAutoReplyLogs.first().first().sentReply +
                    "\nসজীব: কেমন আছো?"
            )
            Shadows.shadowOf(application.mainLooper).idle()
            assertNotNull(capturedReply)
            assertFalse(capturedReply!!.contains("আমি একটু বাইরে আছি।"))
            assertTrue(capturedReply!!.contains("সায়রা"))
            assertEquals(3, prefs.sairaAutoReplyLogs.first().size)

            // 6) InboxStyle grouped notification text (system status line + real message) -> MUST reply to the real message
            capturedReply = null
            process("সজীব (2 messages)", "2 new messages\nসজীব: তুমি কি করছো?")
            Shadows.shadowOf(application.mainLooper).idle()
            assertNotNull(capturedReply)
            assertFalse(capturedReply!!.contains("আমি একটু বাইরে আছি।"))
            assertEquals(4, prefs.sairaAutoReplyLogs.first().size)
        } finally {
            SairaAutoReplyEngine.replyDispatcher = null
        }
    }

    // -------------------------------------------------------------------------
    // Group / system-only notifications never trigger a reply
    // -------------------------------------------------------------------------
    @Test
    fun `group conversation and system status only notifications skip without dispatching reply`() = runBlocking {
        val prefs = AppPreferencesRepository(application)
        prefs.clearAutoReplyLogs()
        prefs.setSairaNotifReplyEnabled(true)
        prefs.saveSairaNotificationRules(
            listOf(
                SairaNotificationRule(
                    id = "rule_group_test",
                    contactName = "সজীব",
                    platform = SairaPlatform.WHATSAPP,
                    taughtReplyGuidance = "হ্যালো",
                    enabled = true,
                    useAiReply = false
                )
            )
        )

        var dispatched = false
        SairaAutoReplyEngine.replyDispatcher = { _, _, _, _ ->
            dispatched = true
            true
        }
        try {
            // A notification carrying only a system status line (no real message) -> no reply
            SairaAutoReplyEngine.processNotification(
                context = application,
                packageName = "com.whatsapp",
                senderTitle = "সজীব",
                incomingText = "2 new messages",
                messageTimeMs = System.currentTimeMillis()
            )
            Shadows.shadowOf(application.mainLooper).idle()

            assertFalse(dispatched)
            assertTrue(prefs.sairaAutoReplyLogs.first().isEmpty())
        } finally {
            SairaAutoReplyEngine.replyDispatcher = null
        }
    }
}
