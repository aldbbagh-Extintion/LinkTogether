package com.nj.linktogether.ui

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.nj.linktogether.core.Bus
import com.nj.linktogether.core.Crypto
import com.nj.linktogether.core.IceBatcher
import com.nj.linktogether.core.PairInfo
import com.nj.linktogether.core.PcObserver
import com.nj.linktogether.core.Relay
import com.nj.linktogether.core.Rtc
import com.nj.linktogether.core.SdpAdapter
import com.nj.linktogether.core.Session
import com.nj.linktogether.core.Store
import com.nj.linktogether.core.b64
import com.nj.linktogether.core.hex
import com.nj.linktogether.core.unb64
import com.nj.linktogether.svc.HostService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.RendererCommon
import org.webrtc.RtpReceiver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import kotlin.math.min
import kotlin.math.roundToInt

sealed interface Phase {
    data object Calling : Phase
    data class Code(val code: String) : Phase
    data object Connecting : Phase
    data object Live : Phase
    data class Ended(val msg: String) : Phase
}

/** Controller side: sends the request, shows the matching code, renders the remote screen, captures gestures. */
class ControlActivity : ComponentActivity() {
    private val phase = mutableStateOf<Phase>(Phase.Calling)
    private val remote = mutableStateOf(IntSize(0, 0))
    private val warn = mutableStateOf<String?>(null)
    private lateinit var pair: PairInfo
    private val sid = Crypto.random(8).hex()
    private val eph = Crypto.genKeyPair()
    private var pc: PeerConnection? = null
    @Volatile private var dc: DataChannel? = null
    private var renderer: SurfaceViewRenderer? = null
    private var track: VideoTrack? = null
    private val pendingIce = mutableListOf<IceCandidate>()
    @Volatile private var remoteSet = false
    private val ice = IceBatcher { send(JSONObject().put("t", "ice").put("c", Rtc.iceToJson(it))) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pair = Store.pair() ?: run { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        HostService.start(this)

        lifecycleScope.launch { Bus.flow.collect { m -> if (m.optString("sid") == sid) onSignal(m) } }
        send(JSONObject().put("t", "req").put("eph", eph.public.encoded.b64()).put("name", Store.deviceName))
        lifecycleScope.launch {
            delay(25_000)
            if (phase.value is Phase.Calling) {
                phase.value = Phase.Ended("لا يستجيب ${pair.peerName}. تأكد أنه متصل بالإنترنت وأن LinkTogether مفعّل عليه.")
            }
        }
        setContent { LtTheme { Screen() } }
    }

    private fun send(m: JSONObject) {
        m.put("sid", sid)
        Relay.post(pair.topic, pair.pairKey, m)
    }

    private fun onSignal(m: JSONObject) {
        when (m.optString("t")) {
            "ring" -> {
                val shared = try { Crypto.ecdh(eph.private, m.optString("eph").unb64()) } catch (_: Exception) { return }
                if (phase.value is Phase.Calling) phase.value = Phase.Code(Session.code(shared, pair.pairKey, sid))
            }
            "accept" -> if (phase.value is Phase.Code) phase.value = Phase.Connecting
            "reject" -> phase.value = Phase.Ended(
                when (m.optString("reason")) {
                    "code" -> "اختير رمز غير مطابق على الجهاز الآخر، فأُلغي الطلب."
                    "busy" -> "الجهاز الآخر في جلسة أخرى."
                    "projection" -> "لم يُسمح بمشاركة الشاشة على الجهاز الآخر."
                    else -> "رُفض الطلب."
                }
            )
            "offer" -> if (phase.value is Phase.Connecting || phase.value is Phase.Code) {
                phase.value = Phase.Connecting
                val sdp = try { Rtc.unpack(m.optString("sdp")) } catch (_: Exception) { return }
                startPeer(sdp)
            }
            "ice" -> Rtc.iceFromJson(m.optJSONArray("c")).forEach { c ->
                val now = synchronized(pendingIce) { if (!remoteSet) { pendingIce.add(c); false } else true }
                if (now) pc?.addIceCandidate(c)
            }
            "bye" -> {
                phase.value = Phase.Ended("انتهت الجلسة من الجهاز الآخر.")
                cleanup(false)
            }
        }
    }

    private fun startPeer(sdp: String) {
        if (pc != null) return
        val conn = Rtc.factory.createPeerConnection(Rtc.config(), object : PcObserver() {
            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate?.let { ice.add(it) }
            }

            override fun onAddTrack(receiver: RtpReceiver?, mediaStreams: Array<out MediaStream>?) {
                val t = receiver?.track() as? VideoTrack ?: return
                runOnUiThread { attach(t) }
            }

            override fun onDataChannel(dc: DataChannel?) {
                dc ?: return
                this@ControlActivity.dc = dc
                dc.registerObserver(object : DataChannel.Observer {
                    override fun onBufferedAmountChange(previousAmount: Long) {}
                    override fun onStateChange() {}
                    override fun onMessage(buffer: DataChannel.Buffer?) {
                        buffer ?: return
                        val j = try { JSONObject(Rtc.readText(buffer)) } catch (_: Exception) { return }
                        runOnUiThread {
                            when (j.optString("t")) {
                                "info" -> remote.value = IntSize(j.optInt("w"), j.optInt("h"))
                                "warn" -> warn.value = "فعّل «خدمة الوصول» لتطبيق LinkTogether على ${pair.peerName} ليعمل النقر والسحب."
                            }
                        }
                    }
                })
            }

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                runOnUiThread {
                    when (state) {
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> phase.value = Phase.Live
                        PeerConnection.IceConnectionState.FAILED -> {
                            phase.value = Phase.Ended("تعذّر الاتصال المباشر بين الشبكتين. أضف خادم TURN من الإعدادات ثم أعد المحاولة.")
                            cleanup(true)
                        }
                        else -> {}
                    }
                }
            }
        }) ?: return
        pc = conn
        conn.setRemoteDescription(object : SdpAdapter() {
            override fun onSetSuccess() {
                val list = synchronized(pendingIce) { remoteSet = true; pendingIce.toList().also { pendingIce.clear() } }
                list.forEach { conn.addIceCandidate(it) }
                conn.createAnswer(object : SdpAdapter() {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        desc ?: return
                        conn.setLocalDescription(SdpAdapter(), desc)
                        send(JSONObject().put("t", "answer").put("sdp", Rtc.pack(desc.description)))
                    }
                }, MediaConstraints())
            }
        }, SessionDescription(SessionDescription.Type.OFFER, sdp))
    }

    private fun attach(t: VideoTrack) {
        track = t
        renderer?.let { t.addSink(it) }
    }

    private fun sendCtl(o: JSONObject) = Rtc.sendText(dc, o.toString())

    private fun cleanup(notifyPeer: Boolean) {
        if (notifyPeer) send(JSONObject().put("t", "bye"))
        try { renderer?.let { r -> track?.removeSink(r) } } catch (_: Exception) {}
        try { dc?.unregisterObserver(); dc?.close() } catch (_: Exception) {}
        try { pc?.close(); pc?.dispose() } catch (_: Exception) {}
        dc = null
        pc = null
    }

    override fun onDestroy() {
        val live = pc != null || phase.value is Phase.Code || phase.value is Phase.Calling
        cleanup(live)
        try { renderer?.release() } catch (_: Exception) {}
        super.onDestroy()
    }

    // ---------------- UI ----------------

    @Composable
    private fun Screen() {
        when (val p = phase.value) {
            Phase.Calling -> Waiting("جارٍ الاتصال بـ ${pair.peerName}…", "ستضيء شاشة الجهاز الآخر ويظهر عليه إشعار")
            is Phase.Code -> Centered {
                Spacer(Modifier.height(40.dp))
                Label("رمز المطابقة")
                Spacer(Modifier.height(8.dp))
                Panel(Modifier.fillMaxWidth(), color = C.card2) {
                    Text(Session.pretty(p.code), fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 56.sp, color = C.lime, letterSpacing = 6.sp)
                    Spacer(Modifier.height(12.dp))
                    Text("على ${pair.peerName} اختر هذا الرمز نفسه من بين الرموز الظاهرة، ثم اسمح بمشاركة الشاشة كاملة.", color = C.muted)
                }
                Spacer(Modifier.height(20.dp))
                Pill("إلغاء", { finish() }, bg = C.red)
            }
            Phase.Connecting -> Waiting("تمت الموافقة", "جارٍ فتح قناة الفيديو والتحكم…")
            Phase.Live -> Live()
            is Phase.Ended -> Centered {
                Spacer(Modifier.height(40.dp))
                Text("انتهت المحاولة", fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 28.sp)
                Spacer(Modifier.height(12.dp))
                Panel(Modifier.fillMaxWidth()) { Text(p.msg) }
                Spacer(Modifier.height(20.dp))
                Pill("رجوع", { finish() }, bg = C.violet)
            }
        }
    }

    @Composable
    private fun Waiting(title: String, sub: String) = Centered {
        Spacer(Modifier.height(80.dp))
        CircularProgressIndicator(color = C.lime)
        Spacer(Modifier.height(24.dp))
        Text(title, fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 26.sp)
        Text(sub, color = C.muted)
        Spacer(Modifier.height(32.dp))
        Pill("إلغاء", { finish() }, bg = C.red)
    }

    @Composable
    private fun Live() {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceViewRenderer(ctx).also { r ->
                            r.init(Rtc.egl.eglBaseContext, null)
                            r.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
                            r.setEnableHardwareScaler(true)
                            renderer = r
                            track?.addSink(r)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().remoteGestures(remote.value) { sendCtl(JSONObject().put("t", "g").put("s", it)) })
                warn.value?.let {
                    Text(
                        it, color = Color.Black, fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.TopCenter).padding(12.dp)
                            .background(C.lime, RoundedCornerShape(16.dp)).padding(12.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().background(C.card).navigationBarsPadding().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Key(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") { key("back") }
                Key(Icons.Filled.Home, "الرئيسية") { key("home") }
                Key(Icons.AutoMirrored.Filled.List, "التطبيقات") { key("recents") }
                Key(Icons.Filled.Notifications, "الإشعارات") { key("notif") }
                Key(Icons.Filled.Lock, "قفل") { key("lock") }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = { finish() }, modifier = Modifier.size(48.dp).background(C.red, RoundedCornerShape(24.dp))) {
                    Icon(Icons.Filled.Close, "إنهاء", tint = Color.Black)
                }
            }
        }
    }

    private fun key(a: String) = sendCtl(JSONObject().put("t", "k").put("a", a))

    @Composable
    private fun Key(icon: ImageVector, label: String, onClick: () -> Unit) {
        IconButton(onClick = onClick) { Icon(icon, label, tint = C.text) }
    }
}

/**
 * Records every finger (multi-touch) from down to up with timestamps, mapped onto the remote
 * screen inside the letterboxed video, and hands the whole gesture over when the last finger lifts.
 */
private fun Modifier.remoteGestures(remote: IntSize, onGesture: (JSONArray) -> Unit): Modifier =
    pointerInput(remote) {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false)
            val base = first.uptimeMillis
            val strokes = LinkedHashMap<PointerId, MutableList<Double>>()
            val lastT = HashMap<PointerId, Long>()

            fun add(c: PointerInputChange, force: Boolean) {
                if (remote.width == 0 || remote.height == 0) return
                val bw = size.width.toFloat()
                val bh = size.height.toFloat()
                val sc = min(bw / remote.width, bh / remote.height)
                val dw = remote.width * sc
                val dh = remote.height * sc
                val nx = ((c.position.x - (bw - dw) / 2) / dw).coerceIn(0f, 1f)
                val ny = ((c.position.y - (bh - dh) / 2) / dh).coerceIn(0f, 1f)
                val t = c.uptimeMillis - base
                val lt = lastT[c.id]
                if (!force && lt != null && t - lt < 12) return
                val list = strokes.getOrPut(c.id) { mutableListOf() }
                list.add((nx * 10000).roundToInt() / 10000.0)
                list.add((ny * 10000).roundToInt() / 10000.0)
                list.add(t.toDouble())
                lastT[c.id] = t
            }

            add(first, true)
            first.consume()
            while (true) {
                val ev = awaitPointerEvent()
                ev.changes.forEach { c ->
                    add(c, !c.pressed || c.changedToDown())
                    c.consume()
                }
                if (ev.changes.none { it.pressed }) break
            }
            val arr = JSONArray()
            strokes.values.forEach { l -> arr.put(JSONArray().also { a -> l.forEach { a.put(it) } }) }
            if (arr.length() > 0) onGesture(arr)
        }
    }
