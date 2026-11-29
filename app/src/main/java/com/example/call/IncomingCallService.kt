package com.example.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.example.MainActivity
import com.example.R
import com.google.firebase.auth.FirebaseAuth

/**
 * Keeps Chatbox listening for incoming calls after the user leaves / closes the app.
 *
 * Chatbox has no push server (FCM): a call arrives over the Firestore conversation
 * stream, which only the app process can hear. When the process was gone the callee's
 * phone never rang while the caller heard "tut… tut…". This small foreground service
 * keeps the process (and the process-wide ViewModel with its live listeners) alive, so
 * the ringtone plays and the full-screen call screen pops up like a normal call.
 *
 * The full edition already has [com.example.saira.SairaKeepAliveService] doing the same
 * job, so there this service never starts (one ongoing notification, not two).
 */
class IncomingCallService : Service() {

    private var inForeground = false
    private val authListener = FirebaseAuth.AuthStateListener { auth ->
        if (auth.currentUser == null) stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        goForeground()
        if (!inForeground) return
        runCatching { com.example.util.configureAppCheck(this, null) }
        // The ViewModel owns the conversation listeners that receive call signals.
        runCatching { com.example.util.AppViewModels.chatbox(application) }
            .onFailure { Log.w(TAG, "view model start failed", it) }
        runCatching { FirebaseAuth.getInstance().addAuthStateListener(authListener) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every startForegroundService() must be followed by startForeground().
        goForeground()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Recents swipe: restart ourselves so the call listener (and ringtone) survive.
        super.onTaskRemoved(rootIntent)
        if (loggedIn()) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(Intent(this, IncomingCallService::class.java))
                } else {
                    startService(Intent(this, IncomingCallService::class.java))
                }
            }.onFailure { Log.w(TAG, "task-removed restart failed", it) }
        }
    }

    override fun onDestroy() {
        runCatching { FirebaseAuth.getInstance().removeAuthStateListener(authListener) }
        super.onDestroy()
    }

    private fun goForeground() {
        val notification = buildNotification(this)
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.onFailure { Log.w(TAG, "startForeground failed", it) }.isSuccess
        inForeground = ok
        if (!ok) stopSelf()
    }

    companion object {
        private const val TAG = "IncomingCallService"
        private const val CHANNEL_ID = "chatbox_call_listener"
        private const val NOTIFICATION_ID = 4111

        private fun keepAliveAvailable(context: Context): Boolean =
            runCatching { com.example.saira.SairaKeepAliveService.isAvailable(context) }.getOrDefault(false)

        private fun loggedIn(): Boolean =
            runCatching { FirebaseAuth.getInstance().currentUser != null }.getOrDefault(false)

        /** Starts the listener while someone is signed in (standard edition); stops it otherwise. */
        fun sync(context: Context) {
            val app = context.applicationContext
            if (keepAliveAvailable(app)) {
                // full edition: the keep-alive service keeps the process (and calls) alive
                runCatching { com.example.saira.SairaKeepAliveService.sync(app) }
                return
            }
            val intent = Intent(app, IncomingCallService::class.java)
            if (loggedIn()) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.startForegroundService(intent)
                    else app.startService(intent)
                }.onFailure { Log.w(TAG, "start failed", it) }
            } else {
                runCatching { app.stopService(intent) }
            }
        }

        fun stop(context: Context) {
            runCatching { context.applicationContext.stopService(Intent(context.applicationContext, IncomingCallService::class.java)) }
        }

        private fun buildNotification(context: Context): Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Call listener", NotificationManager.IMPORTANCE_MIN).apply {
                        description = "Keeps Chatbox ready so incoming calls ring even when the app is closed"
                        setShowBadge(false)
                        setSound(null, null)
                    }
                )
            }
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            return builder
                .setSmallIcon(R.drawable.ic_stat_saira)
                .setContentTitle("Chatbox চালু আছে")
                .setContentText("অ্যাপ বন্ধ থাকলেও কল এলে রিং হবে")
                .setOngoing(true)
                .setContentIntent(open)
                .build()
        }
    }
}

/** Starts the call listener again after a reboot / app update. */
class IncomingCallBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON" -> IncomingCallService.sync(context)
        }
    }
}

/** "Decline" button on the incoming-call notification. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_DECLINE) return
        val callId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
        val app = context.applicationContext as? android.app.Application ?: return
        com.example.call.IncomingRinger.stop()
        runCatching { com.example.util.ChatboxNotifier.cancelIncomingCall(app, callId) }
        runCatching { com.example.util.AppViewModels.chatbox(app).declineCallFromNotification(callId) }
    }

    companion object {
        const val ACTION_DECLINE = "com.example.call.DECLINE"
        const val EXTRA_CALL_ID = "call_id"
    }
}
