package com.nexvary.privacymesh

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import org.webrtc.*
import java.io.Closeable

/** One call per authenticated room. SDP travels only on the existing pinned TLS connection. */
internal class DirectMedia(
    private val ctx: Context,
    private val ip: String,
    private val remote: String,
    private val display: SurfaceViewRenderer,
    private val emit: (String,String)->Unit,
    private val info: (String)->Unit,
    private val fail: ()->Unit
) : Closeable, PeerConnection.Observer {
    companion object {
        private var factory: PeerConnectionFactory? = null
        @Synchronized private fun engine(ctx: Context): PeerConnectionFactory {
            factory?.let { return it }
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(ctx.applicationContext)
                .setEnableInternalTracer(false).createInitializationOptions())
            return PeerConnectionFactory.builder()
                .setVideoEncoderFactory(SoftwareVideoEncoderFactory())
                .setVideoDecoderFactory(SoftwareVideoDecoderFactory())
                .createPeerConnectionFactory().also { factory = it }
        }
    }
    private val main = Handler(Looper.getMainLooper())
    private var pc: PeerConnection? = null
    private var camera: CameraVideoCapturer? = null
    private var source: VideoSource? = null
    private var frames: SurfaceTextureHelper? = null
    private var egl: EglBase? = null
    private var video: VideoTrack? = null
    private var audio: AudioTrack? = null
    private var mic: AudioSource? = null
    private var sent = false
    private var closed = false
    private fun post(action: ()->Unit) {
        main.post { if (!closed) runCatching(action).onFailure { fail() } }
    }

    fun start(caller: Boolean, withVideo: Boolean) {
        val f = engine(ctx)
        val config = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.DISABLED
        }
        val conn = requireNotNull(f.createPeerConnection(config,this))
        pc = conn
        val input = f.createAudioSource(MediaConstraints())
        mic = input
        audio = f.createAudioTrack("voice",input).also { conn.addTrack(it,listOf("mesh")) }
        if (withVideo) {
            val base = EglBase.create()
            egl = base
            display.init(base.eglBaseContext,null)
            display.visibility = View.VISIBLE
            val devices = Camera2Enumerator(ctx)
            val name = devices.deviceNames.firstOrNull { devices.isFrontFacing(it) } ?: devices.deviceNames.first()
            val capture = requireNotNull(devices.createCapturer(name,null))
            camera = capture
            val helper = SurfaceTextureHelper.create("mesh-camera",base.eglBaseContext)
            frames = helper
            val vs = f.createVideoSource(false)
            source = vs
            capture.initialize(helper,ctx,vs.capturerObserver)
            capture.startCapture(320,240,15)
            video = f.createVideoTrack("video",vs).also { conn.addTrack(it,listOf("mesh")) }
        }
        if (caller) conn.createOffer(Description(),MediaConstraints())
        poll()
    }

    private inner class Description(val answer: Boolean = false) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) = post {
            pc?.setLocalDescription(Description(),desc)
        }
        override fun onSetSuccess() = post {
            if (answer) pc?.createAnswer(Description(),MediaConstraints())
        }
        override fun onCreateFailure(error: String) = post(fail)
        override fun onSetFailure(error: String) = post(fail)
    }

    private fun candidate(line: String, host: String): Boolean {
        val parts = line.split(' ')
        return parts.size >= 8 && parts[2].equals("udp",true) && parts[4] == host &&
            parts[6] == "typ" && parts[7] == "host"
    }

    fun remoteDescription(offer: Boolean, sdp: String) {
        val candidates = sdp.lines().filter { it.startsWith("a=candidate:") }
        require(candidates.isNotEmpty() && candidates.all { candidate(it,remote) })
        val type = if (offer) SessionDescription.Type.OFFER else SessionDescription.Type.ANSWER
        pc?.setRemoteDescription(Description(offer),SessionDescription(type,sdp))
    }

    override fun onIceGatheringChange(value: PeerConnection.IceGatheringState) = post {
        if (value == PeerConnection.IceGatheringState.COMPLETE && !sent) {
            val local = requireNotNull(pc?.localDescription)
            val lines = local.description.lines().filter { !it.startsWith("a=candidate:") || candidate(it,ip) }
            check(lines.any { it.startsWith("a=candidate:") })
            sent = true
            emit(if (local.type == SessionDescription.Type.OFFER) "offer" else "answer",lines.joinToString("\r\n"))
        }
    }
    private fun poll() {
        if (closed) return
        pc?.getStats { report ->
            val inbound = report.statsMap.values.filter { it.type == "inbound-rtp" }
            fun total(kind: String, field: String) = inbound.filter { it.members["kind"] == kind }
                .sumOf { (it.members[field] as? Number)?.toLong() ?: 0L }
            post { info("RX audio " + total("audio","packetsReceived") + " · video " + total("video","framesDecoded")) }
        }
        main.postDelayed({ poll() },1500)
    }
    fun mute(value: Boolean) { audio?.setEnabled(!value) }
    fun switchCamera() { camera?.switchCamera(null) }
    override fun onTrack(transceiver: RtpTransceiver) {
        val track = transceiver.receiver.track()
        if (track is VideoTrack) post { if (egl != null) track.addSink(display) }
    }
    override fun onIceConnectionChange(value: PeerConnection.IceConnectionState) {
        if (value == PeerConnection.IceConnectionState.FAILED) post(fail)
    }
    override fun onSignalingChange(value: PeerConnection.SignalingState) {}
    override fun onIceConnectionReceivingChange(value: Boolean) {}
    override fun onIceCandidate(value: IceCandidate) {}
    override fun onIceCandidatesRemoved(value: Array<IceCandidate>) {}
    override fun onAddStream(stream: MediaStream) {}
    override fun onRemoveStream(stream: MediaStream) {}
    override fun onDataChannel(channel: DataChannel) {}
    override fun onRenegotiationNeeded() {}
    override fun close() {
        if (closed) return
        closed = true
        main.removeCallbacksAndMessages(null)
        runCatching { camera?.stopCapture() }
        pc?.dispose()
        camera?.dispose()
        video?.dispose()
        source?.dispose()
        frames?.dispose()
        audio?.dispose()
        mic?.dispose()
        if (egl != null) display.release()
        egl?.release()
    }
}

