package com.nj.linktogether.core

import android.os.Handler
import android.os.Looper
import com.nj.linktogether.App
import org.json.JSONArray
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.Deflater
import java.util.zip.Inflater

object Rtc {
    val egl: EglBase by lazy { EglBase.create() }

    val factory: PeerConnectionFactory by lazy {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(App.instance).createInitializationOptions()
        )
        PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }

    fun config(): PeerConnection.RTCConfiguration {
        val servers = mutableListOf(
            PeerConnection.IceServer.builder(
                listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302", "stun:stun.cloudflare.com:3478")
            ).createIceServer()
        )
        val t = Store.turnUrl
        if (t.isNotBlank()) {
            servers += PeerConnection.IceServer.builder(t)
                .setUsername(Store.turnUser).setPassword(Store.turnPass).createIceServer()
        }
        return PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
    }

    fun pack(s: String): String {
        val d = Deflater(9)
        d.setInput(s.toByteArray())
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray().b64()
    }

    fun unpack(b: String): String {
        val inf = Inflater()
        inf.setInput(b.unb64())
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
            require(out.size() < 512 * 1024)
        }
        inf.end()
        return String(out.toByteArray())
    }

    fun iceToJson(list: List<IceCandidate>): JSONArray = JSONArray().also { a ->
        list.forEach { c ->
            a.put(org.json.JSONObject().put("m", c.sdpMid).put("i", c.sdpMLineIndex).put("s", c.sdp))
        }
    }

    fun iceFromJson(a: JSONArray?): List<IceCandidate> {
        if (a == null) return emptyList()
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            IceCandidate(o.optString("m"), o.optInt("i"), o.optString("s"))
        }
    }

    fun sendText(dc: DataChannel?, s: String) {
        dc ?: return
        if (dc.state() != DataChannel.State.OPEN) return
        dc.send(DataChannel.Buffer(ByteBuffer.wrap(s.toByteArray()), false))
    }

    fun readText(b: DataChannel.Buffer): String {
        val bytes = ByteArray(b.data.remaining())
        b.data.get(bytes)
        return String(bytes)
    }
}

/** Collects local ICE candidates for ~350 ms and sends them as one relay message (relay rate limits). */
class IceBatcher(private val flush: (List<IceCandidate>) -> Unit) {
    private val h = Handler(Looper.getMainLooper())
    private val buf = mutableListOf<IceCandidate>()
    private var scheduled = false

    fun add(c: IceCandidate) {
        synchronized(this) {
            buf.add(c)
            if (scheduled) return
            scheduled = true
        }
        h.postDelayed({
            val l = synchronized(this) { scheduled = false; buf.toList().also { buf.clear() } }
            if (l.isNotEmpty()) flush(l)
        }, 350)
    }
}

open class SdpAdapter : SdpObserver {
    override fun onCreateSuccess(desc: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String?) {}
    override fun onSetFailure(error: String?) {}
}

open class PcObserver : PeerConnection.Observer {
    override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {}
    override fun onIceConnectionReceivingChange(receiving: Boolean) {}
    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}
    override fun onIceCandidate(candidate: IceCandidate?) {}
    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
    override fun onAddStream(stream: MediaStream?) {}
    override fun onRemoveStream(stream: MediaStream?) {}
    override fun onDataChannel(dc: DataChannel?) {}
    override fun onRenegotiationNeeded() {}
}
