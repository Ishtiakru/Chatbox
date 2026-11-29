package com.example.call

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription

/**
 * Admin "test" button: really asks the TURN server for a relay address from this phone
 * (relay-only ICE gathering). A relay candidate = calls on mobile data will connect.
 */
object TurnTester {
    private const val TAG = "TurnTester"

    data class Outcome(val ok: Boolean, val message: String)

    suspend fun test(context: Context, server: TurnServer, timeoutMs: Long = 9_000L): Outcome {
        val resolved = if (server.urls.isEmpty() && server.apiUrl.isNotBlank()) {
            CallIceConfig.fetchIce(server.apiUrl)
                ?: return Outcome(false, "API লিংক থেকে TURN তথ্য আনা যায়নি — লিংক/apiKey ঠিক আছে তো?")
        } else server
        if (resolved.urls.isEmpty()) return Outcome(false, "কোনো turn: URL পাওয়া যায়নি")
        if (resolved.username.isBlank() || resolved.password.isBlank()) {
            return Outcome(false, "Username আর Password দুটোই লাগবে")
        }
        return withContext(Dispatchers.IO) {
            var factory: PeerConnectionFactory? = null
            var pc: PeerConnection? = null
            try {
                CallEngine.ensureInitialized(context.applicationContext)
                val f = PeerConnectionFactory.builder().createPeerConnectionFactory()
                factory = f
                val relay = CompletableDeferred<String>()
                val config = PeerConnection.RTCConfiguration(CallEngine.iceServers(resolved)).apply {
                    sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                    iceTransportsType = PeerConnection.IceTransportsType.RELAY
                }
                val peer = f.createPeerConnection(config, object : PeerConnection.Observer {
                    override fun onIceCandidate(c: IceCandidate) {
                        if (c.sdp.contains(" typ relay")) relay.complete(c.sdp)
                    }
                    override fun onSignalingChange(s: PeerConnection.SignalingState?) {}
                    override fun onIceConnectionChange(s: PeerConnection.IceConnectionState?) {}
                    override fun onIceConnectionReceivingChange(b: Boolean) {}
                    override fun onIceGatheringChange(s: PeerConnection.IceGatheringState?) {
                        if (s == PeerConnection.IceGatheringState.COMPLETE) relay.complete("")
                    }
                    override fun onIceCandidatesRemoved(c: Array<out IceCandidate>?) {}
                    override fun onAddStream(s: MediaStream?) {}
                    override fun onRemoveStream(s: MediaStream?) {}
                    override fun onDataChannel(d: DataChannel?) {}
                    override fun onRenegotiationNeeded() {}
                    override fun onAddTrack(r: RtpReceiver?, s: Array<out MediaStream>?) {}
                }) ?: return@withContext Outcome(false, "টেস্ট শুরু করা যায়নি")
                pc = peer
                peer.createDataChannel("probe", DataChannel.Init())
                peer.createOffer(object : SdpObserver {
                    override fun onCreateSuccess(d: SessionDescription) {
                        peer.setLocalDescription(object : SdpObserver {
                            override fun onCreateSuccess(p0: SessionDescription?) {}
                            override fun onSetSuccess() {}
                            override fun onCreateFailure(p0: String?) {}
                            override fun onSetFailure(p0: String?) { relay.complete("") }
                        }, d)
                    }
                    override fun onSetSuccess() {}
                    override fun onCreateFailure(p0: String?) { relay.complete("") }
                    override fun onSetFailure(p0: String?) {}
                }, MediaConstraints())
                val cand = withTimeoutOrNull(timeoutMs) { relay.await() }.orEmpty()
                if (cand.isNotEmpty()) Outcome(true, "✅ TURN কাজ করছে — মোবাইল ডাটাতেও কল কানেক্ট হবে")
                else Outcome(false, "❌ TURN সার্ভার সাড়া দেয়নি — URL / Username / Password আবার দেখুন")
            } catch (e: Exception) {
                Log.w(TAG, "turn test failed", e)
                Outcome(false, "টেস্ট করা যায়নি: ${e.message?.take(80)}")
            } finally {
                runCatching { pc?.dispose() }
                runCatching { factory?.dispose() }
            }
        }
    }
}
