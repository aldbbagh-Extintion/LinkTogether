package com.nj.linktogether.svc

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display
import androidx.core.content.ContextCompat
import com.nj.linktogether.core.Bus
import com.nj.linktogether.core.IceBatcher
import com.nj.linktogether.core.Notif
import com.nj.linktogether.core.PairInfo
import com.nj.linktogether.core.PcObserver
import com.nj.linktogether.core.Relay
import com.nj.linktogether.core.Rtc
import com.nj.linktogether.core.SdpAdapter
import com.nj.linktogether.core.Session
import com.nj.linktogether.core.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import kotlin.math.max
import kotlin.math.min

/** Controlled side of an accepted session: screen capture -> WebRTC video; data channel -> gestures. */
class ShareService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var pair: PairInfo
    private var sid = ""
    private var pc: PeerConnection? = null
    private var dc: DataChannel? = null
    private var capturer: ScreenCapturerAndroid? = null
    private var source: VideoSource? = null
    private var helper: SurfaceTextureHelper? = null
    private val pendingIce = mutableListOf<IceCandidate>()
    @Volatile private var remoteSet = false
    private var screenW = 0
    private var screenH = 0
    private var capW = 0
    private var capH = 0
    private val ice = IceBatcher { send(JSONObject().put("t", "ice").put("c", Rtc.iceToJson(it))) }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {}
        override fun onDisplayRemoved(id: Int) {}
        override fun onDisplayChanged(id: Int) {
            if (id != Display.DEFAULT_DISPLAY || !running) return
            val oldW = screenW
            val oldH = screenH
            measure()
            if (oldW != screenW || oldH != screenH) {
                try { capturer?.changeCaptureFormat(capW, capH, 30) } catch (_: Exception) {}
                sendInfo()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            end(notifyPeer = true)
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        val p = Store.pair()
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra("data", Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra("data")
        val s = intent?.getStringExtra("sid")
        if (p == null || data == null || s == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        pair = p
        sid = s
        val n = Notif.share(this, p.peerName)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(Notif.ID_SHARE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(Notif.ID_SHARE, n)
        }
        running = true
        send(JSONObject().put("t", "accept"))
        scope.launch { Bus.flow.collect { m -> if (m.optString("sid") == sid) onSignal(m) } }
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, main)
        try {
            startRtc(data)
        } catch (e: Exception) {
            end(notifyPeer = true)
        }
        return START_NOT_STICKY
    }

    private fun measure() {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m)
        screenW = m.widthPixels
        screenH = m.heightPixels
        val scale = min(1f, 1280f / max(screenW, screenH))
        capW = ((screenW * scale).toInt() / 2) * 2
        capH = ((screenH * scale).toInt() / 2) * 2
    }

    private fun startRtc(data: Intent) {
        val f = Rtc.factory
        measure()
        val cap = ScreenCapturerAndroid(data, object : MediaProjection.Callback() {
            override fun onStop() {
                main.post { end(notifyPeer = true) }
            }
        })
        capturer = cap
        val h = SurfaceTextureHelper.create("lt-capture", Rtc.egl.eglBaseContext)
        helper = h
        val src = f.createVideoSource(true)
        source = src
        cap.initialize(h, this, src.capturerObserver)
        cap.startCapture(capW, capH, 30)
        val track = f.createVideoTrack("screen", src)

        val conn = f.createPeerConnection(Rtc.config(), object : PcObserver() {
            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate?.let { ice.add(it) }
            }

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                if (state == PeerConnection.IceConnectionState.FAILED ||
                    state == PeerConnection.IceConnectionState.CLOSED
                ) main.post { end(notifyPeer = true) }
            }
        }) ?: throw IllegalStateException("peer connection")
        pc = conn

        val sender = conn.addTrack(track, listOf("screen"))
        try {
            val params = sender.parameters
            params.encodings.forEach { it.maxBitrateBps = 4_000_000 }
            sender.parameters = params
        } catch (_: Exception) {
        }

        val channel = conn.createDataChannel("ctl", DataChannel.Init().apply { ordered = true })
        dc = channel
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {
                if (channel.state() == DataChannel.State.OPEN) main.post { sendInfo() }
            }

            override fun onMessage(buffer: DataChannel.Buffer?) {
                buffer ?: return
                val txt = Rtc.readText(buffer)
                main.post { onControl(txt) }
            }
        })

        conn.createOffer(object : SdpAdapter() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                conn.setLocalDescription(SdpAdapter(), desc)
                send(JSONObject().put("t", "offer").put("sdp", Rtc.pack(desc.description)))
            }
        }, MediaConstraints())
    }

    private fun sendInfo() {
        Rtc.sendText(dc, JSONObject().put("t", "info").put("w", screenW).put("h", screenH).toString())
        if (!ControlA11yService.isEnabled(this)) {
            Rtc.sendText(dc, JSONObject().put("t", "warn").put("m", "a11y").toString())
        }
    }

    private fun onControl(txt: String) {
        val j = try { JSONObject(txt) } catch (_: Exception) { return }
        val svc = ControlA11yService.instance
        if (svc == null) {
            Rtc.sendText(dc, JSONObject().put("t", "warn").put("m", "a11y").toString())
            return
        }
        when (j.optString("t")) {
            "g" -> {
                val arr = j.optJSONArray("s") ?: return
                val strokes = (0 until arr.length()).mapNotNull { i ->
                    val s = arr.optJSONArray(i) ?: return@mapNotNull null
                    FloatArray(s.length()) { k -> s.optDouble(k).toFloat() }
                }
                svc.perform(strokes)
            }
            "k" -> svc.global(j.optString("a"))
        }
    }

    private fun onSignal(m: JSONObject) {
        val conn = pc ?: return
        when (m.optString("t")) {
            "answer" -> {
                val sdp = try { Rtc.unpack(m.optString("sdp")) } catch (_: Exception) { return }
                conn.setRemoteDescription(object : SdpAdapter() {
                    override fun onSetSuccess() {
                        val list = synchronized(pendingIce) { remoteSet = true; pendingIce.toList().also { pendingIce.clear() } }
                        list.forEach { conn.addIceCandidate(it) }
                    }
                }, SessionDescription(SessionDescription.Type.ANSWER, sdp))
            }
            "ice" -> Rtc.iceFromJson(m.optJSONArray("c")).forEach { c ->
                val now = synchronized(pendingIce) { if (!remoteSet) { pendingIce.add(c); false } else true }
                if (now) conn.addIceCandidate(c)
            }
            "bye" -> end(notifyPeer = false)
        }
    }

    private fun send(m: JSONObject) {
        m.put("sid", sid)
        Relay.post(pair.topic, pair.pairKey, m)
    }

    private fun end(notifyPeer: Boolean) {
        if (!running) {
            stopSelf()
            return
        }
        running = false
        if (notifyPeer) send(JSONObject().put("t", "bye"))
        try { getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener) } catch (_: Exception) {}
        try { dc?.unregisterObserver(); dc?.close() } catch (_: Exception) {}
        try { pc?.close() } catch (_: Exception) {}
        try { capturer?.stopCapture() } catch (_: Exception) {}
        try { capturer?.dispose() } catch (_: Exception) {}
        try { pc?.dispose() } catch (_: Exception) {}
        try { source?.dispose() } catch (_: Exception) {}
        try { helper?.dispose() } catch (_: Exception) {}
        dc = null; pc = null; capturer = null; source = null; helper = null
        Session.incoming = null
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running) end(notifyPeer = true)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.nj.linktogether.STOP"
        @Volatile var running = false
            private set

        fun start(ctx: Context, sid: String, data: Intent) {
            ContextCompat.startForegroundService(
                ctx, Intent(ctx, ShareService::class.java).putExtra("sid", sid).putExtra("data", data)
            )
        }
    }
}
