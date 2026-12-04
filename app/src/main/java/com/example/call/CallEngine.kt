package com.example.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule

/**
 * One real-time audio/video call (WebRTC peer connection).
 *
 * Signaling is non-trickle: each side waits briefly for ICE candidates and sends
 * ONE complete SDP (offer / answer) through the existing hidden Firestore
 * call-signal messages, so a call costs only a few Firestore writes. The caller
 * sends its offer while the other phone is still ringing, so answering only
 * needs one SDP hop. STUN finds direct routes; an admin-configured TURN relay
 * ([CallIceConfig]) carries media when both phones sit behind strict NATs.
 */
class CallEngine(
    context: Context,
    val callId: String,
    val isVideo: Boolean,
    /** Called (on a background thread) with ("offer"|"answer", sdp) to send to the peer. */
    private val onLocalSdp: (kind: String, sdp: String) -> Unit
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadScheduledExecutor()

    val eglBase: EglBase = EglBase.create()

    private val _remoteVideo = MutableStateFlow<VideoTrack?>(null)
    val remoteVideo: StateFlow<VideoTrack?> = _remoteVideo.asStateFlow()
    private val _localVideo = MutableStateFlow<VideoTrack?>(null)
    val localVideo: StateFlow<VideoTrack?> = _localVideo.asStateFlow()

    /** "connecting" | "connected" | "reconnecting" | "failed" */
    private val _mediaState = MutableStateFlow("connecting")
    val mediaState: StateFlow<String> = _mediaState.asStateFlow()

    private val _micMuted = MutableStateFlow(false)
    val micMuted: StateFlow<Boolean> = _micMuted.asStateFlow()
    /** Audio calls start on the earpiece (hold the phone to the ear); video calls on the loudspeaker. */
    private val _speakerOn = MutableStateFlow(isVideo)
    val speakerOn: StateFlow<Boolean> = _speakerOn.asStateFlow()
    private val _cameraOff = MutableStateFlow(false)
    val cameraOff: StateFlow<Boolean> = _cameraOff.asStateFlow()

    private var adm: JavaAudioDeviceModule? = null
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var textureHelper: SurfaceTextureHelper? = null
    @Volatile private var closed = false
    private var remoteDescriptionSet = false
    private var offerMade = false
    @Volatile private var haveSrflx = false
    @Volatile private var haveRelay = false
    private val turn: TurnServer? = CallIceConfig.effective()

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var previousAudioMode = AudioManager.MODE_NORMAL
    private var previousSpeaker = false

    private fun post(block: () -> Unit) {
        if (executor.isShutdown) return
        runCatching { executor.execute(block) }
    }

    private fun hasPermission(p: String) =
        ContextCompat.checkSelfPermission(appContext, p) == PackageManager.PERMISSION_GRANTED

    private fun setUp() {
        ensureInitialized(appContext)
        if (turn == null) {
            reportDiag("call_no_turn", "no TURN relay configured at call start — strict NAT networks cannot connect")
        }
        val audioModule = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        adm = audioModule
        val f = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
        factory = f

        val config = PeerConnection.RTCConfiguration(iceServers(turn)).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val peer = f.createPeerConnection(config, observer)
            ?: throw IllegalStateException("PeerConnection could not be created")
        pc = peer

        if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
            val src = f.createAudioSource(MediaConstraints())
            audioSource = src
            val track = f.createAudioTrack("chatbox_a0", src)
            audioTrack = track
            peer.addTrack(track, listOf(STREAM_ID))
        } else {
            reportDiag(
                "call_no_mic",
                "mic permission missing at call start — no audio track, caller cannot speak or hear"
            )
        }
        if (isVideo && hasPermission(Manifest.permission.CAMERA)) {
            runCatching { startCamera(f, peer) }.onFailure { Log.w(TAG, "camera start failed", it) }
        }
        configureAudio()
    }

    private fun startCamera(f: PeerConnectionFactory, peer: PeerConnection) {
        val enumerator: CameraEnumerator =
            if (Camera2Enumerator.isSupported(appContext)) Camera2Enumerator(appContext)
            else Camera1Enumerator(true)
        val names = enumerator.deviceNames
        val name = names.firstOrNull { enumerator.isFrontFacing(it) } ?: names.firstOrNull() ?: return
        val cap = enumerator.createCapturer(name, null) ?: return
        val helper = SurfaceTextureHelper.create("ChatboxCapture", eglBase.eglBaseContext)
        val src = f.createVideoSource(false)
        cap.initialize(helper, appContext, src.capturerObserver)
        cap.startCapture(640, 480, 24)
        val track = f.createVideoTrack("chatbox_v0", src)
        peer.addTrack(track, listOf(STREAM_ID))
        capturer = cap
        textureHelper = helper
        videoSource = src
        videoTrack = track
        _localVideo.value = track
    }

    private var modeListener: Any? = null
    private var deviceListener: Any? = null
    @Volatile private var routeFixes = 0

    @Suppress("DEPRECATION")
    private fun configureAudio() {
        val am = audioManager ?: return
        runCatching {
            previousAudioMode = am.mode
            previousSpeaker = am.isSpeakerphoneOn
            am.mode = AudioManager.MODE_IN_COMMUNICATION
        }
        applyRoute(_speakerOn.value)
        watchAudioRoute(am)
    }

    /**
     * Android 12+ silently puts the audio mode back to NORMAL when the app that set
     * IN_COMMUNICATION has no call audio running for ~6 s — exactly what happens while the
     * other phone rings. Call audio then starts in NORMAL mode, which plays on the
     * LOUDSPEAKER. Watch the mode / device and put the earpiece back (a few times at most).
     */
    private fun watchAudioRoute(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) watchAudioRouteApi31(am)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun watchAudioRouteApi31(am: AudioManager) {
        runCatching {
            val ml = AudioManager.OnModeChangedListener { mode ->
                // Always re-apply while the call is live: OEM ROMs silently flip the mode
                // back to NORMAL (which routes to the loudspeaker) without any usable signal.
                if (!closed && mode != AudioManager.MODE_IN_COMMUNICATION) {
                    post { if (!closed) applyRoute(_speakerOn.value) }
                }
            }
            am.addOnModeChangedListener(executor, ml)
            modeListener = ml
            val dl = AudioManager.OnCommunicationDeviceChangedListener { device ->
                val wantSpeaker = _speakerOn.value
                val isSpeaker = device?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                if (!closed && isSpeaker != wantSpeaker) {
                    post { if (!closed) applyRoute(_speakerOn.value) }
                }
            }
            am.addOnCommunicationDeviceChangedListener(executor, dl)
            deviceListener = dl
        }.onFailure { Log.w(TAG, "route watch failed", it) }
    }

    private fun stopWatchingAudioRoute() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) stopWatchingAudioRouteApi31()
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
    private fun stopWatchingAudioRouteApi31() {
        val am = audioManager ?: return
        runCatching { (modeListener as? AudioManager.OnModeChangedListener)?.let { am.removeOnModeChangedListener(it) } }
        runCatching { (deviceListener as? AudioManager.OnCommunicationDeviceChangedListener)?.let { am.removeOnCommunicationDeviceChangedListener(it) } }
        modeListener = null
        deviceListener = null
    }

    /**
     * Re-applies the route right after call audio starts (phones change it then) and
     * keeps re-applying it periodically while the call is live. Some OEM ROMs silently
     * move audio to the loudspeaker seconds after connecting without firing the
     * mode/device listeners, so a one-shot fix is not enough.
     */
    private fun reapplyRouteSoon() {
        if (executor.isShutdown) return
        routeFixes = 0
        for (ms in longArrayOf(0L, 600L, 1_500L, 3_000L, 6_000L)) {
            runCatching {
                executor.schedule(Runnable { if (!closed) applyRoute(_speakerOn.value) }, ms, TimeUnit.MILLISECONDS)
            }
        }
        // Periodic watchdog while connected: catches ROMs that switch to speaker silently.
        runCatching {
            executor.scheduleWithFixedDelay(
                Runnable { if (!closed) applyRoute(_speakerOn.value) },
                10_000L, 10_000L, TimeUnit.MILLISECONDS
            )
        }.onFailure { Log.w(TAG, "route watchdog failed", it) }
    }

    /**
     * Loudspeaker or earpiece (a connected headset / Bluetooth wins over the earpiece).
     * Android 12+ ignores the old isSpeakerphoneOn on many phones — that's why calls were always loud —
     * so pick the communication device explicitly there.
     */
    @Suppress("DEPRECATION")
    private fun applyRoute(speaker: Boolean) {
        val am = audioManager ?: return
        runCatching {
            // the mode may have been reset to NORMAL (see watchAudioRoute) — calls need IN_COMMUNICATION
            if (am.mode != AudioManager.MODE_IN_COMMUNICATION) am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val target = if (speaker) {
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    devices.firstOrNull { it.type in HEADSET_TYPES } ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                }
                val current = am.communicationDevice
                if (target != null) {
                    if (current?.id != target.id) am.setCommunicationDevice(target)
                } else {
                    // No earpiece/headset listed (some ROMs hide it): clearing the device can
                    // leave audio on the loudspeaker, so explicitly turn the speaker off too.
                    am.clearCommunicationDevice()
                }
                // Belt and braces: keep isSpeakerphoneOn in sync on every apply so ROMs that
                // still honor it (or ignore setCommunicationDevice) route to the earpiece.
                if (am.isSpeakerphoneOn != speaker) am.isSpeakerphoneOn = speaker
            } else {
                am.isSpeakerphoneOn = speaker
            }
        }.onFailure { Log.w(TAG, "audio route failed", it) }
    }

    // ---------------- signaling ----------------

    /** Caller: build the offer (sent while the callee's phone rings). Only once per call. */
    fun makeOffer() = post {
        val peer = pc ?: return@post
        if (offerMade) return@post
        offerMade = true
        peer.createOffer(object : SimpleSdpObserver("createOffer") {
            override fun onCreateSuccess(desc: SessionDescription) {
                peer.setLocalDescription(object : SimpleSdpObserver("setLocal(offer)") {
                    override fun onSetSuccess() = sendWhenGathered("offer")
                }, desc)
            }
        }, offerConstraints())
    }

    /** Callee: apply the caller's offer and answer it. */
    fun acceptOffer(sdp: String) = post {
        val peer = pc ?: return@post
        if (remoteDescriptionSet) return@post
        remoteDescriptionSet = true
        peer.setRemoteDescription(object : SimpleSdpObserver("setRemote(offer)") {
            override fun onSetSuccess() {
                post {
                    peer.createAnswer(object : SimpleSdpObserver("createAnswer") {
                        override fun onCreateSuccess(desc: SessionDescription) {
                            peer.setLocalDescription(object : SimpleSdpObserver("setLocal(answer)") {
                                override fun onSetSuccess() = sendWhenGathered("answer")
                            }, desc)
                        }
                    }, offerConstraints())
                }
            }
        }, SessionDescription(SessionDescription.Type.OFFER, sdp))
    }

    /** Caller: apply the callee's answer → media starts flowing. */
    fun acceptAnswer(sdp: String) = post {
        val peer = pc ?: return@post
        if (remoteDescriptionSet) return@post
        remoteDescriptionSet = true
        peer.setRemoteDescription(
            SimpleSdpObserver("setRemote(answer)"),
            SessionDescription(SessionDescription.Type.ANSWER, sdp)
        )
    }

    private fun sendWhenGathered(kind: String) {
        post {
            val peer = pc ?: return@post
            val start = System.currentTimeMillis()
            while (!closed && peer.iceGatheringState() != PeerConnection.IceGatheringState.COMPLETE) {
                val waited = System.currentTimeMillis() - start
                if (!CallSignals.shouldKeepGathering(waited, haveSrflx, haveRelay, turn != null)) break
                Thread.sleep(50)
            }
            if (closed) return@post
            val sdp = peer.localDescription?.description ?: return@post
            runCatching { onLocalSdp(kind, sdp) }.onFailure { Log.w(TAG, "send sdp failed", it) }
        }
    }

    private fun offerConstraints() = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideo) "true" else "false"))
    }

    // ---------------- controls ----------------

    fun toggleMic() = post {
        val muted = !_micMuted.value
        audioTrack?.setEnabled(!muted)
        _micMuted.value = muted
    }

    fun toggleSpeaker() = post {
        val on = !_speakerOn.value
        _speakerOn.value = on
        applyRoute(on)
    }

    fun toggleCamera() = post {
        val off = !_cameraOff.value
        videoTrack?.setEnabled(!off)
        _cameraOff.value = off
    }

    fun switchCamera() = post {
        runCatching { capturer?.switchCamera(null) }
    }

    /** Releases camera, mic and the connection. Safe to call more than once. */
    @Suppress("DEPRECATION")
    fun close() {
        if (closed) return
        closed = true
        stopWatchingAudioRoute()
        _remoteVideo.value = null
        _localVideo.value = null
        // Small delay so on-screen renderers detach before the GL context goes away.
        if (executor.isShutdown) return
        executor.schedule(Runnable {
            runCatching { capturer?.stopCapture() }
            runCatching { capturer?.dispose() }
            runCatching { videoSource?.dispose() }
            runCatching { textureHelper?.dispose() }
            runCatching { pc?.dispose() }
            runCatching { audioSource?.dispose() }
            runCatching { factory?.dispose() }
            runCatching { adm?.release() }
            runCatching { eglBase.release() }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audioManager?.clearCommunicationDevice()
                // Never leave the phone in call mode (it made the next ringtone silent / earpiece-only).
                audioManager?.mode = if (previousAudioMode == AudioManager.MODE_IN_COMMUNICATION) {
                    AudioManager.MODE_NORMAL
                } else previousAudioMode
                audioManager?.isSpeakerphoneOn = previousSpeaker
            }
            capturer = null; videoSource = null; textureHelper = null; pc = null
            audioSource = null; audioTrack = null; videoTrack = null; factory = null; adm = null
            executor.shutdown()
        }, 400, TimeUnit.MILLISECONDS)
    }

    /** Fire-and-forget diagnostic so a failed call's cause is visible from CI (aiDiagnostics). */
    private fun reportDiag(stage: String, detail: String, err: Throwable? = null) {
        runCatching {
            com.example.data.ai.AiDiagnostics.report(
                stage,
                err ?: IllegalStateException(detail)
            )
        }
    }

    private fun fail(where: String, t: Throwable) {
        Log.e(TAG, "call engine $where failed", t)
        _mediaState.value = "failed"
        reportDiag(
            "call_failed",
            "where=$where turnConfigured=${turn != null} " +
                "micGranted=${hasPermission(Manifest.permission.RECORD_AUDIO)} " +
                "cameraGranted=${hasPermission(Manifest.permission.CAMERA)}",
            t
        )
    }

    private val observer = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            val next = when (state) {
                PeerConnection.IceConnectionState.CONNECTED,
                PeerConnection.IceConnectionState.COMPLETED -> "connected"
                PeerConnection.IceConnectionState.DISCONNECTED -> "reconnecting"
                PeerConnection.IceConnectionState.FAILED -> "failed"
                else -> _mediaState.value
            }
            if (state == PeerConnection.IceConnectionState.FAILED) {
                reportDiag(
                    "call_ice_failed",
                    "ICE failed — turnConfigured=${turn != null} srflx=${haveSrflx} relay=${haveRelay}"
                )
            }
            _mediaState.value = next
            // Some phones reset the route when call audio starts — apply earpiece/speaker again.
            if (state == PeerConnection.IceConnectionState.CONNECTED) reapplyRouteSoon()
        }
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
        override fun onIceCandidate(candidate: IceCandidate) {
            val sdp = candidate.sdp.orEmpty()
            if (" typ srflx" in sdp) haveSrflx = true
            if (" typ relay" in sdp) haveRelay = true
        }
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
        override fun onAddStream(stream: MediaStream) {
            stream.videoTracks.firstOrNull()?.let { if (!closed) _remoteVideo.value = it }
        }
        override fun onRemoveStream(stream: MediaStream) {}
        override fun onDataChannel(channel: DataChannel) {}
        override fun onRenegotiationNeeded() {}
        override fun onTrack(transceiver: RtpTransceiver) {
            val track = transceiver.receiver.track()
            if (track is VideoTrack && !closed) _remoteVideo.value = track
        }
    }

    init {
        post { runCatching { setUp() }.onFailure { fail("setup", it) } }
    }

    private open class SimpleSdpObserver(private val label: String) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) { Log.w(TAG, "$label create failed: $error") }
        override fun onSetFailure(error: String?) { Log.w(TAG, "$label set failed: $error") }
    }

    companion object {
        /** Wired / USB / Bluetooth headsets — used instead of the earpiece when connected. */
        private val HEADSET_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26 /* TYPE_BLE_HEADSET */
        )
        private const val TAG = "ChatboxCall"
        private const val STREAM_ID = "chatbox_s0"

        @Volatile private var initialized = false

        internal fun ensureInitialized(context: Context) {
            if (initialized) return
            synchronized(this) {
                if (initialized) return
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context)
                        .createInitializationOptions()
                )
                initialized = true
            }
        }

        internal fun iceServers(turn: TurnServer?): List<PeerConnection.IceServer> = buildList {
            add(PeerConnection.IceServer.builder(CallIceConfig.STUN_URLS).createIceServer())
            if (turn != null && turn.urls.isNotEmpty()) {
                add(
                    PeerConnection.IceServer.builder(turn.urls)
                        .setUsername(turn.username)
                        .setPassword(turn.password)
                        .createIceServer()
                )
            }
        }
    }
}
