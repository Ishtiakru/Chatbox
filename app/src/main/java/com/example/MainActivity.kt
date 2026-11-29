package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.example.ui.ChatboxRoot
import com.example.util.configureAppCheck

class MainActivity : ComponentActivity() {

    private companion object {
        const val NOTIF_PERMISSION_CODE = 4401
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI, ViewModel, or Firebase call
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        // Pictures saved in the Firestore media store (https://media.chatbox.app/…) load through Coil.
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(applicationContext)
                .components { add(com.example.util.FirestoreMedia.CoilFetcher.Factory()) }
                .crossfade(true)
                .build()
        )

        // Android 13+: message/call notifications need the runtime POST_NOTIFICATIONS grant.
        // Platform requestPermissions() instead of registerForActivityResult(): the latter
        // trips lint's InvalidFragmentVersionForActivityResult (fatal for lintVitalRelease)
        // because this app has no androidx.fragment >= 1.3.0 dependency.
        // Asked after the launch intro, so the system popup doesn't cover the animation.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            lifecycleScope.launch {
                kotlinx.coroutines.delay(3_000)
                if (!isFinishing && !isDestroyed) {
                    @Suppress("DEPRECATION")
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIF_PERMISSION_CODE)
                }
            }
        }

        val appViewModel = com.example.util.AppViewModels.chatbox(application)
        handleCallIntent(intent)
        // A ringing / running call shows over the lock screen and wakes the display.
        lifecycleScope.launch {
            appViewModel.activeCall
                .map { it != null && (it.isIncoming || it.phase == "connected") }
                .distinctUntilChanged()
                .collect { showOverLock(it) }
        }
        setContent {
            ChatboxRoot(appViewModel)
        }
    }

    /** Incoming-call notification tapped (or its full-screen intent fired). */
    private fun handleCallIntent(intent: Intent?) {
        intent ?: return
        val incoming = intent.getStringExtra(com.example.util.ChatboxNotifier.EXTRA_INCOMING_CALL_ID)
        if (!incoming.isNullOrBlank()) showOverLock(true)
        val answer = intent.getStringExtra(com.example.util.ChatboxNotifier.EXTRA_ANSWER_CALL_ID)
        if (!answer.isNullOrBlank()) {
            com.example.util.AppViewModels.chatbox(application).requestAnswerFromNotification(answer)
        }
        intent.removeExtra(com.example.util.ChatboxNotifier.EXTRA_INCOMING_CALL_ID)
        intent.removeExtra(com.example.util.ChatboxNotifier.EXTRA_ANSWER_CALL_ID)
    }

    private fun showOverLock(on: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(on)
                setTurnScreenOn(on)
            } else {
                @Suppress("DEPRECATION")
                val flags = android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                if (on) window.addFlags(flags) else window.clearFlags(flags)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
        handleCallIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        com.example.util.AppPresence.onAppVisible()
        // Full edition: (re)start the auto-reply keep-alive while we're in the foreground
        // (always allowed), so it survives recents-clear + screen off afterwards.
        com.example.saira.SairaKeepAliveService.sync(this, fromForeground = true)
        // Standard edition: keep listening for incoming calls after the app is closed.
        com.example.call.IncomingCallService.sync(this)
        // Keep a recent location fix cached for screen-off auto-replies.
        lifecycleScope.launch { com.example.saira.SairaLocationHelper.refreshCache(applicationContext) }
    }

    override fun onPause() {
        com.example.util.AppPresence.onAppHidden()
        super.onPause()
    }
}
