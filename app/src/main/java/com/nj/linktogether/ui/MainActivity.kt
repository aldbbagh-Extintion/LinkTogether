package com.nj.linktogether.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nj.linktogether.core.Bus
import com.nj.linktogether.core.PState
import com.nj.linktogether.core.PairFlow
import com.nj.linktogether.core.Store
import com.nj.linktogether.svc.ControlA11yService
import com.nj.linktogether.svc.HostService

class MainActivity : ComponentActivity() {
    private val tick = mutableIntStateOf(0)
    private val notifLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { tick.intValue++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HostService.start(this)
        setContent { LtTheme { Root() } }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++
    }

    // ---------- permissions ----------
    private class Perm(val title: String, val hint: String, val ok: Boolean, val fix: () -> Unit)

    private fun perms(): List<Perm> {
        val nm = getSystemService(NotificationManager::class.java)
        val pm = getSystemService(PowerManager::class.java)
        val list = mutableListOf<Perm>()
        list += Perm(
            "الإشعارات", "لإظهار طلب الاتصال",
            Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        ) { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        list += Perm(
            "إشعار ملء الشاشة", "لإضاءة الشاشة وعرض الطلب فوق القفل",
            Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent(),
        ) {
            if (Build.VERSION.SDK_INT >= 34) open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
        }
        list += Perm(
            "خدمة الوصول (Accessibility)",
            "لتنفيذ النقر والسحب عند التحكم بهذا الجهاز. إن ظهر «إعداد مقيّد»: معلومات التطبيق ← ⋮ ← السماح بالإعدادات المقيّدة",
            ControlA11yService.isEnabled(this),
        ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        list += Perm(
            "استثناء البطارية", "ليبقى التطبيق متصلاً في الخلفية",
            pm.isIgnoringBatteryOptimizations(packageName),
        ) { open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
        return list
    }

    private fun open(i: Intent) {
        try { startActivity(i) } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    // ---------- screens ----------
    @Composable
    private fun Root() {
        var screen by remember { mutableStateOf("home") }
        when (screen) {
            "pair" -> {
                BackHandler { PairFlow.reset(); screen = "home" }
                PairScreen { PairFlow.reset(); screen = "home" }
            }
            else -> Home(onPair = { host -> if (host) PairFlow.host() else PairFlow.enter(); screen = "pair" })
        }
    }

    @Composable
    private fun Home(onPair: (Boolean) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val t = tick.intValue // recompose on resume
        val online by Bus.online.collectAsState()
        val pair = Store.pair()
        val perms = perms()
        val okCount = perms.count { it.ok }
        var showTurn by remember { mutableStateOf(false) }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("LinkTogether", fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 36.sp, color = C.text)
            Text("تحكّم كامل بين جهازيك، مشفّر من الطرف إلى الطرف", color = C.muted, fontSize = 15.sp)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel(Modifier.weight(1f)) {
                    Label("حالة القناة")
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(if (online) C.lime else C.red, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(if (pair == null) "غير مقترن" else if (online) "متصل" else "غير متصل", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                }
                Panel(Modifier.weight(1f)) {
                    Label("الأذونات")
                    Spacer(Modifier.height(4.dp))
                    Text("$okCount/${perms.size}", fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 28.sp,
                        color = if (okCount == perms.size) C.lime else C.violet)
                }
            }

            Panel(Modifier.fillMaxWidth(), color = C.card2) {
                if (pair != null) {
                    Label("الجهاز المقترن")
                    Text(pair.peerName, fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 26.sp)
                    Spacer(Modifier.height(16.dp))
                    Pill("تحكّم الآن", { startActivity(Intent(this@MainActivity, ControlActivity::class.java)) })
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = {
                        Store.clearPair()
                        stopService(Intent(this@MainActivity, HostService::class.java))
                        tick.intValue++
                    }) { Text("إلغاء الاقتران", color = C.red) }
                } else {
                    Label("لا يوجد جهاز مقترن")
                    Text("اقرن جهازيك مرة واحدة", fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    Spacer(Modifier.height(16.dp))
                    Pill("إنشاء رمز اقتران", { onPair(true) })
                    Spacer(Modifier.height(10.dp))
                    Pill("إدخال رمز من الجهاز الآخر", { onPair(false) }, bg = C.violet)
                }
            }

            Panel(Modifier.fillMaxWidth()) {
                Text("جاهزية هذا الجهاز", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.height(10.dp))
                perms.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !p.ok) { p.fix() }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(28.dp).background(if (p.ok) C.lime else C.card2, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Text(if (p.ok) "✓" else "!", color = if (p.ok) Color.Black else C.violet, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.title, fontWeight = FontWeight.Bold)
                            Text(p.hint, color = C.muted, fontSize = 12.sp)
                        }
                        if (!p.ok) Text("تفعيل", color = C.lime, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable { showTurn = !showTurn }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("خادم TURN (اختياري)", fontWeight = FontWeight.Bold)
                        Text("يلزم فقط إذا فشل الاتصال بين شبكتين مختلفتين", color = C.muted, fontSize = 12.sp)
                    }
                    Text(if (showTurn) "إخفاء" else "إعداد", color = C.lime)
                }
                if (showTurn) TurnFields()
            }

            Text("هذا الجهاز: ${Store.deviceName} · ${Store.deviceId.take(6)}", color = C.muted, fontSize = 12.sp)
        }
    }

    @Composable
    private fun TurnFields() {
        var url by remember { mutableStateOf(Store.turnUrl) }
        var user by remember { mutableStateOf(Store.turnUser) }
        var pass by remember { mutableStateOf(Store.turnPass) }
        Spacer(Modifier.height(12.dp))
        Field(url, "turn:host:3478") { url = it }
        Field(user, "اسم المستخدم") { user = it }
        Field(pass, "كلمة المرور", secret = true) { pass = it }
        Spacer(Modifier.height(10.dp))
        Pill("حفظ", { Store.turnUrl = url; Store.turnUser = user; Store.turnPass = pass }, bg = C.violet)
    }

    @Composable
    private fun Field(v: String, label: String, secret: Boolean = false, caps: Boolean = false, onChange: (String) -> Unit) {
        OutlinedTextField(
            value = v, onValueChange = onChange, label = { Text(label) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            shape = RoundedCornerShape(18.dp),
            visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(capitalization = if (caps) KeyboardCapitalization.Characters else KeyboardCapitalization.None),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.lime, unfocusedBorderColor = C.line, cursorColor = C.lime),
        )
    }

    @Composable
    private fun PairScreen(onExit: () -> Unit) {
        val st by PairFlow.state.collectAsState()
        Centered {
            TextButton(onClick = onExit) { Text("→ رجوع", color = C.muted) }
            Spacer(Modifier.height(24.dp))
            Text("اقتران جهازين", fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 30.sp)
            Spacer(Modifier.height(24.dp))
            Panel(Modifier.fillMaxWidth(), color = C.card2) {
                when (val s = st) {
                    is PState.ShowCode -> {
                        Label("أدخل هذا الرمز على الجهاز الآخر")
                        Spacer(Modifier.height(12.dp))
                        BigCode(s.code)
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = C.violet, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("بانتظار الجهاز الآخر…", color = C.muted)
                        }
                    }
                    PState.Enter -> {
                        var code by remember { mutableStateOf("") }
                        Label("اكتب الرمز الظاهر على الجهاز الآخر")
                        Field(code, "XXXX-XXXX", caps = true) { code = it }
                        Spacer(Modifier.height(12.dp))
                        Pill("متابعة", { PairFlow.join(code) })
                    }
                    PState.Waiting -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = C.lime, strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("جارٍ البحث عن الجهاز الآخر…")
                    }
                    is PState.Compare -> {
                        Label("رقم التحقق مع ${s.peer}")
                        Spacer(Modifier.height(8.dp))
                        BigCode(s.sas)
                        Spacer(Modifier.height(8.dp))
                        Text("تأكد أن الرقم نفسه ظاهر على الجهازين، ثم اضغط «متطابق» على كليهما.", color = C.muted)
                        Spacer(Modifier.height(16.dp))
                        Pill("متطابق", { PairFlow.confirm() })
                        Spacer(Modifier.height(10.dp))
                        Pill("غير متطابق", { PairFlow.deny() }, bg = C.red)
                    }
                    PState.WaitingPeer -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = C.lime, strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("بانتظار تأكيد الجهاز الآخر…")
                    }
                    is PState.Done -> {
                        Label("تم")
                        Text("اقترن هذا الجهاز مع ${s.peer}", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Spacer(Modifier.height(16.dp))
                        Pill("العودة للرئيسية", onExit)
                    }
                    is PState.Failed -> {
                        Text(s.msg, color = C.red)
                        Spacer(Modifier.height(16.dp))
                        Pill("رجوع", onExit, bg = C.violet)
                    }
                    PState.Idle -> Text("…")
                }
            }
        }
    }
}
