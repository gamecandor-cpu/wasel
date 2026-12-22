package com.wasel.app.webrtc

import android.content.Context
import org.webrtc.AudioTrack
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription

/**
 * Thin wrapper over the stream-webrtc (org.webrtc) PeerConnectionFactory.
 * Signaling (offer/answer/ICE) is exchanged through the backend WebSocket;
 * TURN credentials are fetched from the REST endpoint.
 */
class WebRtcManager(private val context: Context) {
    val eglBase: EglBase = EglBase.create()
    private val factory: PeerConnectionFactory
    private var peerConnection: PeerConnection? = null
    private var localAudioTrack: AudioTrack? = null

    init {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions()
        )
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
    }

    fun createPeerConnection(
        iceServers: List<PeerConnection.IceServer>,
        observer: PeerConnection.Observer
    ): PeerConnection? {
        val config = PeerConnection.RTCConfiguration(iceServers)
        peerConnection = factory.createPeerConnection(config, observer)
        return peerConnection
    }

    fun attachLocalAudio(): AudioTrack? {
        val source = factory.createAudioSource(MediaConstraints())
        localAudioTrack = factory.createAudioTrack("wasel_audio", source)
        localAudioTrack?.let { peerConnection?.addTrack(it) }
        return localAudioTrack
    }

    fun setMicEnabled(enabled: Boolean) {
        localAudioTrack?.setEnabled(enabled)
    }

    fun createOffer(onCreated: (SessionDescription) -> Unit) {
        val pc = peerConnection ?: return
        pc.createOffer(object : SdpObserverAdapter() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc.setLocalDescription(this, sdp)
                onCreated(sdp)
            }
        }, MediaConstraints())
    }

    fun createAnswer(onCreated: (SessionDescription) -> Unit) {
        val pc = peerConnection ?: return
        pc.createAnswer(object : SdpObserverAdapter() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc.setLocalDescription(this, sdp)
                onCreated(sdp)
            }
        }, MediaConstraints())
    }

    fun setRemoteDescription(sdp: SessionDescription, onDone: (Boolean) -> Unit) {
        val pc = peerConnection
        if (pc == null) { onDone(false); return }
        pc.setRemoteDescription(object : SdpObserverAdapter() {
            override fun onSetSuccess() = onDone(true)
            override fun onSetFailure(error: String) = onDone(false)
        }, sdp)
    }

    fun addIceCandidate(candidate: IceCandidate) {
        peerConnection?.addIceCandidate(candidate)
    }

    fun buildIceServers(
        turnUrls: List<String>,
        username: String? = null,
        credential: String? = null
    ): List<PeerConnection.IceServer> {
        val list = ArrayList<PeerConnection.IceServer>()
        list.add(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        turnUrls.forEach { url ->
            val builder = PeerConnection.IceServer.builder(url)
            if (!username.isNullOrBlank() && !credential.isNullOrBlank()) {
                builder.setUsername(username)
                builder.setPassword(credential)
            }
            list.add(builder.createIceServer())
        }
        return list
    }

    fun release() {
        peerConnection?.close()
        peerConnection = null
        localAudioTrack?.dispose()
        localAudioTrack = null
        factory.dispose()
        eglBase.release()
    }
}

open class SdpObserverAdapter : SdpObserver {
    override fun onCreateSuccess(sdp: SessionDescription) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String) {}
    override fun onSetFailure(error: String) {}
}
