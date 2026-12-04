package com.example.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import com.example.MainActivity
import com.example.R

/**
 * Heads-up notifications WITH SOUND for new Chatbox messages and incoming
 * calls. IMPORTANCE_HIGH makes them pop over the home screen; the channel
 * sound/vibration make them audible while the screen is off.
 */
object ChatboxNotifier {
    /** An unanswered call stops ringing after this long (both sides log "Missed"). */
    const val RING_TIMEOUT_MS = 60_000L

    private fun msgChannel(context: Context) = ChatboxSounds.channelId(context, ChatboxSounds.Kind.MESSAGE)
    /**
     * Incoming-call notifications are a SILENT heads-up: the ringtone itself is played by
     * [com.example.call.IncomingRinger] (many phones muted the channel sound, so calls came in
     * without ringing). The user's chosen call tone / vibration is still honoured by the ringer.
     */
    private const val CALL_CHANNEL = "chatbox_incoming_call_v2"
    @Suppress("UNUSED_PARAMETER")
    private fun callChannel(context: Context) = CALL_CHANNEL

    /** Creates the channels with the user's chosen tones (Profile → Notifications). */
    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val msgId = msgChannel(context)
        if (nm.getNotificationChannel(msgId) == null) {
            val tone = ChatboxSounds.tone(context, ChatboxSounds.Kind.MESSAGE)
            val vibrate = ChatboxSounds.vibrate(context, ChatboxSounds.Kind.MESSAGE)
            nm.createNotificationChannel(
                NotificationChannel(msgId, "Messages", NotificationManager.IMPORTANCE_HIGH)
                    .apply {
                        description = "New Chatbox messages"
                        setSound(
                            tone,
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        enableVibration(vibrate)
                        vibrationPattern = if (vibrate) longArrayOf(0, 250, 250, 250) else null
                    }
            )
        }
        val callId = callChannel(context)
        if (nm.getNotificationChannel(callId) == null) {
            nm.createNotificationChannel(
                NotificationChannel(callId, "Incoming calls", NotificationManager.IMPORTANCE_HIGH)
                    .apply {
                        description = "Incoming Chatbox calls (the app plays the ringtone)"
                        setSound(null, null)
                        enableVibration(false)
                        setBypassDnd(true)
                    }
            )
        }
        // Old sound-carrying call channels ("chatbox_calls_vN") would ring a second time.
        runCatching {
            nm.notificationChannels
                .filter { it.id.startsWith(ChatboxSounds.Kind.CALL.channelBase) }
                .forEach { nm.deleteNotificationChannel(it.id) }
        }
    }

    private fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    /** One notification per thread; re-notifies update the same entry. */
    fun notifyMessage(context: Context, threadId: String, title: String, body: String) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val id = ("msg::$threadId").hashCode()
        val notification = Notification.Builder(context, msgChannel(context))
            .setSmallIcon(R.drawable.ic_stat_saira)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        nm.notify(id, notification)
    }

    fun notifyIncomingCall(context: Context, callKey: String, title: String, body: String) {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val id = ("call::$callKey").hashCode()
        val notification = Notification.Builder(context, callChannel(context))
            .setSmallIcon(R.drawable.ic_stat_saira)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setAutoCancel(false)
            .setCategory(Notification.CATEGORY_CALL)
            .setTimeoutAfter(RING_TIMEOUT_MS)
            .setContentIntent(callScreenIntent(context, callKey, answer = false))
            // Locked / screen off: open the call screen right away, like a phone call.
            .setFullScreenIntent(callScreenIntent(context, callKey, answer = false), true)
            .addAction(
                Notification.Action.Builder(null as android.graphics.drawable.Icon?, "কেটে দিন", declineIntent(context, callKey)).build()
            )
            .addAction(
                Notification.Action.Builder(null as android.graphics.drawable.Icon?, "ধরুন", callScreenIntent(context, callKey, answer = true)).build()
            )
            .build()
        nm.notify(id, notification)
    }

    /** Intent extras MainActivity reads: show the ringing call / answer it straight away. */
    const val EXTRA_INCOMING_CALL_ID = "chatbox_incoming_call_id"
    const val EXTRA_ANSWER_CALL_ID = "chatbox_answer_call_id"

    private fun callScreenIntent(context: Context, callKey: String, answer: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_INCOMING_CALL_ID, callKey)
        if (answer) intent.putExtra(EXTRA_ANSWER_CALL_ID, callKey)
        return PendingIntent.getActivity(
            context,
            ("call::$callKey::" + if (answer) "answer" else "show").hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun declineIntent(context: Context, callKey: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            ("call::$callKey::decline").hashCode(),
            Intent(context, com.example.call.CallActionReceiver::class.java)
                .setAction(com.example.call.CallActionReceiver.ACTION_DECLINE)
                .putExtra(com.example.call.CallActionReceiver.EXTRA_CALL_ID, callKey),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun cancelIncomingCall(context: Context, callKey: String) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(("call::$callKey").hashCode())
    }
}
