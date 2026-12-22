package com.wasel.app.webrtc

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.CandidatePairChangeEvent
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.IceCandidateErrorEvent
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SessionDescription

/**
 * High-level call state holder. Wraps [WebRtcManager] and exposes simple
 * start / offer / answer / remote-SDP / ICE operations consumed by the
 * Repository over the backend WebSocket.
 */
object CallManager {
    enum class State { IDLE, OUTGOING, INCOMING, CONNECTED, ENDED }

    private val _state = MutableStateFlow(State.IDLE)
    val state = _state.asStateFlow()

    private var manager: WebRtcManager? = null
    private var micEnabled = true

    var peerId: String = ""
        private set

    val isRunning: Boolean get() = manager != null

    fun ensure(context: Context) {
        if (manager == null) manager = WebRtcManager(context.applicationContext)
    }

    fun start(
        turnUrls: List<String>,
        username: String?,
        credential: String?,
        peer: String,
        onLocalIce: (IceCandidate) -> Unit,
        onRemoteTrack: (MediaStreamTrack) -> Unit
    ) {
        val m = manager ?: return
        peerId = peer
        val observer = object : PeerConnection.Observer {
            override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(p0: PeerConnection.IceConnectionState?) {
                if (p0 == PeerConnection.IceConnectionState.CONNECTED) {
                    _state.value = State.CONNECTED
                }
            }
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidate(p0: IceCandidate?) { p0?.let(onLocalIce) }
            override fun onIceCandidateError(p0: IceCandidateErrorEvent?) {}
            override fun onIceCandidatesRemoved(p0: Array<IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onAddTrack(p0: RtpReceiver?, p1: Array<MediaStream>?) {
                p0?.track()?.let(onRemoteTrack)
            }
            override fun onRemoveTrack(p0: RtpReceiver?) {}
            override fun onDataChannel(p0: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
            override fun onConnectionChange(p0: PeerConnection.PeerConnectionState?) {}
            override fun onSelectedCandidatePairChanged(p0: CandidatePairChangeEvent?) {}
            override fun onTrack(p0: RtpTransceiver?) {
                p0?.receiver?.track()?.let(onRemoteTrack)
            }
        }
        m.createPeerConnection(m.buildIceServers(turnUrls, username, credential), observer)
        m.attachLocalAudio()
        if (_state.value != State.INCOMING) _state.value = State.OUTGOING
    }

    fun markIncoming() {
        if (manager != null) _state.value = State.INCOMING
    }

    fun createOffer(onCreated: (SessionDescription) -> Unit) {
        manager?.createOffer(onCreated)
    }

    fun createAnswer(onCreated: (SessionDescription) -> Unit) {
        manager?.createAnswer(onCreated)
    }

    fun setRemote(sdp: SessionDescription, onDone: (Boolean) -> Unit) {
        manager?.setRemoteDescription(sdp, onDone)
    }

    fun addIce(candidate: IceCandidate) {
        manager?.addIceCandidate(candidate)
    }

    fun toggleMic(): Boolean {
        micEnabled = !micEnabled
        manager?.setMicEnabled(micEnabled)
        return micEnabled
    }

    fun hangup() {
        _state.value = State.ENDED
        manager?.release()
        manager = null
        peerId = ""
        micEnabled = true
    }
}
