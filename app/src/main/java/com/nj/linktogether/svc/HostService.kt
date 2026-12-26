package com.nj.linktogether.svc

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.nj.linktogether.core.Bus
import com.nj.linktogether.core.Crypto
import com.nj.linktogether.core.Notif
import com.nj.linktogether.core.PairInfo
import com.nj.linktogether.core.Relay
import com.nj.linktogether.core.Session
import com.nj.linktogether.core.Store
import com.nj.linktogether.core.b64
import com.nj.linktogether.core.unb64
import org.json.JSONObject

/** Always-on listener on the private pair topic. Wakes the screen when the paired phone asks to connect. */
class HostService : Service() {
    private var sub: Relay.Sub? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val n = Notif.host(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notif.ID_HOST, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notif.ID_HOST, n)
        }
        connect()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RELOAD) {
            sub?.close()
            sub = null
            connect()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        sub?.close()
        Bus.online.value = false
        super.onDestroy()
    }

    private fun connect() {
        val p = Store.pair() ?: return
        sub = Relay.Sub(p.topic, p.pairKey, onOnline = { Bus.online.value = it }) { m ->
            if (m.optString("t") == "req") onRequest(p, m) else Bus.post(m)
        }
    }

    private fun onRequest(p: PairInfo, m: JSONObject) {
        val sid = m.optString("sid")
        if (sid.isBlank()) return
        if (ShareService.running) {
            Relay.post(p.topic, p.pairKey, JSONObject().put("t", "reject").put("sid", sid).put("reason", "busy"))
            return
        }
        val eph = Crypto.genKeyPair()
        val shared = try { Crypto.ecdh(eph.private, m.optString("eph").unb64()) } catch (_: Exception) { return }
        Session.incoming = Session.Incoming(sid, Session.code(shared, p.pairKey, sid), p.peerName, System.currentTimeMillis())
        wakeScreen()
        Notif.incoming(this, p.peerName)
        Relay.post(p.topic, p.pairKey, JSONObject().put("t", "ring").put("sid", sid).put("eph", eph.public.encoded.b64()))
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val wl = pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "linktogether:wake"
        )
        wl.acquire(15_000)
    }

    companion object {
        const val ACTION_RELOAD = "com.nj.linktogether.RELOAD"

        fun start(ctx: Context, reload: Boolean = false) {
            if (Store.pair() == null) return
            val i = Intent(ctx, HostService::class.java)
            if (reload) i.action = ACTION_RELOAD
            ContextCompat.startForegroundService(ctx, i)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) HostService.start(context)
    }
}
