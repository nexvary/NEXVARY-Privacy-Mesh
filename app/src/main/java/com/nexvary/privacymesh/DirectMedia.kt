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
    private val relay: Relay?,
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
        main.post { if (!closed) runCatching(action).onFailure { trace("callback " + it.javaClass.simpleName); fail() } }
    }

    fun start(caller: Boolean, withVideo: Boolean) {
        val f = engine(ctx)
        val servers = relay?.let {
            listOf(PeerConnection.IceServer.builder("turn:"+it.ip+":3478?transport=udp")
                .setUsername(it.user).setPassword(it.password).createIceServer())
        } ?: emptyList()
        val config = PeerConnection.RTCConfiguration(servers).apply {
            if (relay != null) iceTransportsType = PeerConnection.IceTransportsType.RELAY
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

    private val localIce = mutableListOf<IceCandidate>()
    private val remoteIce = mutableListOf<IceCandidate>()
    private var remoteReady = false
    private fun trace(msg: String) {
        if (BuildConfig.DEBUG) android.util.Log.i("MeshMedia",msg)
    }
    private inner class Description(val remoteSet: Boolean = false,val answer: Boolean = false) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) = post {
            pc?.setLocalDescription(Description(),desc)
        }
        override fun onSetSuccess() = post {
            if (remoteSet) {
                remoteReady = true
                remoteIce.forEach { pc?.addIceCandidate(it) }
                remoteIce.clear()
                if (answer) pc?.createAnswer(Description(),MediaConstraints())
            } else {
                val local = requireNotNull(pc?.localDescription)
                val sdp = local.description.lines().filterNot { it.startsWith("a=candidate:") }.joinToString("\r\n")
                emit(if (local.type == SessionDescription.Type.OFFER) "offer" else "answer",sdp)
                sent = true
                trace("description sent")
                localIce.forEach { sendCandidate(it) }
                localIce.clear()
            }
        }
        override fun onCreateFailure(error: String) = post { trace("create failed"); fail() }
        override fun onSetFailure(error: String) = post { trace("set failed"); fail() }
    }
    private fun candidate(line: String, host: String): Boolean {
        val p = line.trim().split(Regex(" +"))
        return p.size >= 8 && p[0].startsWith("candidate:") && p[2].equals("udp",true) &&
            p[6] == "typ" && (if (relay == null) p[4] == host && p[7] == "host"
            else p[4] == relay.ip && p[7] == "relay") && '\n' !in line && '\r' !in line
    }
    private fun sendCandidate(c: IceCandidate) {
        emit("ice",c.sdpMid+"\n"+c.sdpMLineIndex+"\n"+c.sdp)
        trace("candidate sent")
    }
    override fun onIceCandidate(value: IceCandidate) = post {
        if (candidate(value.sdp,ip)) {
            if (sent) sendCandidate(value) else if (localIce.size < 20) localIce.add(value)
        } else trace("candidate filtered")
    }
    fun remoteCandidate(body: String) {
        val parts = body.split('\n',limit=3)
        require(parts.size == 3 && candidate(parts[2],remote) && parts[1].toInt() in 0..2)
        val c = IceCandidate(parts[0],parts[1].toInt(),parts[2])
        if (remoteReady) pc?.addIceCandidate(c) else if (remoteIce.size < 20) remoteIce.add(c)
    }
    fun remoteDescription(offer: Boolean, sdp: String) {
        require(!sdp.contains("a=candidate:",true))
        val type = if (offer) SessionDescription.Type.OFFER else SessionDescription.Type.ANSWER
        pc?.setRemoteDescription(Description(true,offer),SessionDescription(type,sdp))
    }
    override fun onIceGatheringChange(value: PeerConnection.IceGatheringState) { trace("gather $value") }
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
        trace("ice $value")
        if (value == PeerConnection.IceConnectionState.FAILED) post(fail)
    }
    override fun onSignalingChange(value: PeerConnection.SignalingState) {}
    override fun onIceConnectionReceivingChange(value: Boolean) {}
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

