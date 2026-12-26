package com.nj.linktogether.ui

import android.app.KeyguardManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nj.linktogether.core.Notif
import com.nj.linktogether.core.Relay
import com.nj.linktogether.core.Session
import com.nj.linktogether.core.Store
import com.nj.linktogether.svc.ShareService
import org.json.JSONObject

/** Shown over the lock screen when the paired phone asks to connect. Number matching, then consent. */
class IncomingActivity : ComponentActivity() {
    private var incoming: Session.Incoming? = null

    private val projection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val inc = incoming
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null && inc != null) {
            ShareService.start(this, inc.sid, data)
        } else {
            reject("projection")
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val inc = Session.incoming
        if (inc == null || inc.expired) {
            finish()
            return
        }
        incoming = inc
        Notif.cancelIncoming(this)
        val options = Session.choices(inc.code)

        setContent {
            LtTheme {
                Centered {
                    Spacer(Modifier.height(32.dp))
                    Label("طلب اتصال")
                    Text(inc.peerName, fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 30.sp)
                    Text("يريد التحكم بهذا الجهاز", color = C.muted)
                    Spacer(Modifier.height(28.dp))
                    Panel(Modifier.fillMaxWidth(), color = C.card2) {
                        Text("اختر الرمز الظاهر الآن على ${inc.peerName}", fontWeight = FontWeight.Bold)
                        Text("اختيار رمز خاطئ يلغي الطلب فوراً", color = C.muted, fontSize = 12.sp)
                        Spacer(Modifier.height(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            options.forEach { code ->
                                Box(
                                    Modifier.fillMaxWidth()
                                        .background(C.card, RoundedCornerShape(22.dp))
                                        .border(1.dp, C.line, RoundedCornerShape(22.dp))
                                        .clickable { pick(code) }
                                        .padding(vertical = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) { BigCode(Session.pretty(code), color = C.text) }
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Pill("رفض", { reject("user"); finish() }, bg = C.red)
                }
            }
        }
    }

    private fun pick(code: String) {
        val inc = incoming ?: return
        if (inc.expired) {
            Toast.makeText(this, "انتهت صلاحية الطلب", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        if (code != inc.code) {
            reject("code")
            Toast.makeText(this, "الرمز غير مطابق — أُلغي الطلب", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val km = getSystemService(KeyguardManager::class.java)
        if (km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = askProjection()
                override fun onDismissError() = askProjection()
            })
        } else {
            askProjection()
        }
    }

    private fun askProjection() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val i = if (Build.VERSION.SDK_INT >= 34) mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        else mpm.createScreenCaptureIntent()
        projection.launch(i)
    }

    private fun reject(reason: String) {
        val inc = incoming ?: return
        val p = Store.pair() ?: return
        Relay.post(p.topic, p.pairKey, JSONObject().put("t", "reject").put("sid", inc.sid).put("reason", reason))
        Session.incoming = null
        incoming = null
    }
}
