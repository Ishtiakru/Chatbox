package com.example.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import com.example.util.ChatboxSounds

/**
 * Plays the call ringtone on the CALLEE's phone while a Chatbox call is ringing.
 *
 * The ringtone used to come only from the notification channel's sound — which many
 * phones silence (notification permission off, the OEM muting app notification sounds,
 * a frozen channel, an unreadable custom tone…), so the call arrived without a ring.
 * Now the app plays the ringtone itself on the ring stream: it follows the ring volume
 * and stays quiet in silent mode, vibrates in vibrate mode, and stops the moment the call
 * is answered, declined, cancelled or times out.
 */
object IncomingRinger {
    private const val TAG = "IncomingRinger"
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var focus: android.media.AudioFocusRequest? = null
    private var focusManager: AudioManager? = null

    private val ringAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext
        // Restart if a previous player died but the reference is still around (focus
        // steal, OEM audio nag) — otherwise the watchdog could never bring it back.
        player?.let { p ->
            if (!runCatching { p.isPlaying }.getOrDefault(false)) {
                runCatching { p.stop(); p.release() }
                player = null
            }
        }
        if (player != null || vibrator != null) return
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val mode = am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            val chosen = ChatboxSounds.tone(app, ChatboxSounds.Kind.CALL) // null = user picked "Silent"
            if (chosen != null) {
                player = play(app, chosen)
                    ?: play(app, Settings.System.DEFAULT_RINGTONE_URI)
                    ?: RingtoneManager.getActualDefaultRingtoneUri(app, RingtoneManager.TYPE_RINGTONE)?.let { play(app, it) }
                if (player == null) Log.w(TAG, "no playable ringtone")
                else requestFocus(am)
            }
        }
        if (mode != AudioManager.RINGER_MODE_SILENT && ChatboxSounds.vibrate(app, ChatboxSounds.Kind.CALL)) {
            vibrator = startVibration(app)
        }
    }

    @Synchronized
    fun stop() {
        player?.let { p ->
            runCatching { if (p.isPlaying) p.stop() }
            runCatching { p.release() }
        }
        player = null
        focus?.let { f -> runCatching { focusManager?.abandonAudioFocusRequest(f) } }
        focus = null
        focusManager = null
        vibrator?.let { v -> runCatching { v.cancel() } }
        vibrator = null
    }

    val isRinging: Boolean
        @Synchronized get() = player != null || vibrator != null

    /** Pause music / videos while the phone rings (resumed when the ringing stops). */
    private fun requestFocus(am: AudioManager?) {
        am ?: return
        runCatching {
            val req = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(ringAttributes)
                .setOnAudioFocusChangeListener { }
                .build()
            am.requestAudioFocus(req)
            focus = req
            focusManager = am
        }.onFailure { Log.w(TAG, "audio focus failed", it) }
    }

    private fun play(context: Context, uri: Uri): MediaPlayer? {
        val mp = MediaPlayer()
        return runCatching {
            mp.setAudioAttributes(ringAttributes)
            mp.setDataSource(context, uri)
            mp.isLooping = true
            mp.prepare()
            mp.start()
            mp
        }.onFailure {
            Log.w(TAG, "ringtone $uri failed", it)
            runCatching { mp.release() }
        }.getOrNull()
    }

    private fun startVibration(context: Context): Vibrator? = runCatching {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (v == null || !v.hasVibrator()) return@runCatching null
        val pattern = longArrayOf(0, 1000, 800)
        @Suppress("DEPRECATION")
        v.vibrate(VibrationEffect.createWaveform(pattern, 0), ringAttributes)
        v
    }.onFailure { Log.w(TAG, "vibrate failed", it) }.getOrNull()
}
