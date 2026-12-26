package com.nj.linktogether.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nj.linktogether.core.PState
import com.nj.linktogether.core.Session

// Stateless screens: activities feed them live state; screenshot tests feed them sample state.

data class PermRow(val title: String, val hint: String, val ok: Boolean)

@Composable
fun HomeScreen(
    online: Boolean,
    peerName: String?,
    perms: List<PermRow>,
    deviceLine: String,
    turn: Triple<String, String, String>,
    onControl: () -> Unit,
    onUnpair: () -> Unit,
    onPair: (host: Boolean) -> Unit,
    onFix: (Int) -> Unit,
    onSaveTurn: (String, String, String) -> Unit,
    turnOpen: Boolean = false,
) {
    val okCount = perms.count { it.ok }
    var showTurn by remember { mutableStateOf(turnOpen) }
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
                    Text(if (peerName == null) "غير مقترن" else if (online) "متصل" else "غير متصل", fontWeight = FontWeight.Bold, fontSize = 18.sp)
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
            if (peerName != null) {
                Label("الجهاز المقترن")
                Text(peerName, fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 26.sp)
                Spacer(Modifier.height(16.dp))
                Pill("تحكّم الآن", onControl)
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onUnpair) { Text("إلغاء الاقتران", color = C.red) }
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
            perms.forEachIndexed { i, p ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !p.ok) { onFix(i) }.padding(vertical = 10.dp),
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
            if (showTurn) {
                var url by remember { mutableStateOf(turn.first) }
                var user by remember { mutableStateOf(turn.second) }
                var pass by remember { mutableStateOf(turn.third) }
                Spacer(Modifier.height(12.dp))
                Field(url, "turn:host:3478") { url = it }
                Field(user, "اسم المستخدم") { user = it }
                Field(pass, "كلمة المرور", secret = true) { pass = it }
                Spacer(Modifier.height(10.dp))
                Pill("حفظ", { onSaveTurn(url, user, pass) }, bg = C.violet)
            }
        }

        Text(deviceLine, color = C.muted, fontSize = 12.sp)
    }
}

@Composable
fun Field(v: String, label: String, secret: Boolean = false, caps: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = v, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(capitalization = if (caps) KeyboardCapitalization.Characters else KeyboardCapitalization.None),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.lime, unfocusedBorderColor = C.line, cursorColor = C.lime),
    )
}

@Composable
fun PairScreen(
    st: PState,
    onExit: () -> Unit,
    onJoin: (String) -> Unit,
    onConfirm: () -> Unit,
    onDeny: () -> Unit,
    initialCode: String = "",
) {
    Centered {
        TextButton(onClick = onExit) { Text("→ رجوع", color = C.muted) }
        Spacer(Modifier.height(24.dp))
        Text("اقتران جهازين", fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 30.sp)
        Spacer(Modifier.height(24.dp))
        Panel(Modifier.fillMaxWidth(), color = C.card2) {
            when (st) {
                is PState.ShowCode -> {
                    Label("أدخل هذا الرمز على الجهاز الآخر")
                    Spacer(Modifier.height(12.dp))
                    BigCode(st.code)
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = C.violet, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("بانتظار الجهاز الآخر…", color = C.muted)
                    }
                }
                PState.Enter -> {
                    var code by remember { mutableStateOf(initialCode) }
                    Label("اكتب الرمز الظاهر على الجهاز الآخر")
                    Field(code, "XXXX-XXXX", caps = true) { code = it }
                    Spacer(Modifier.height(12.dp))
                    Pill("متابعة", { onJoin(code) })
                }
                PState.Waiting -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = C.lime, strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("جارٍ البحث عن الجهاز الآخر…")
                }
                is PState.Compare -> {
                    Label("رقم التحقق مع ${st.peer}")
                    Spacer(Modifier.height(8.dp))
                    BigCode(st.sas)
                    Spacer(Modifier.height(8.dp))
                    Text("تأكد أن الرقم نفسه ظاهر على الجهازين، ثم اضغط «متطابق» على كليهما.", color = C.muted)
                    Spacer(Modifier.height(16.dp))
                    Pill("متطابق", onConfirm)
                    Spacer(Modifier.height(10.dp))
                    Pill("غير متطابق", onDeny, bg = C.red)
                }
                PState.WaitingPeer -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = C.lime, strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("بانتظار تأكيد الجهاز الآخر…")
                }
                is PState.Done -> {
                    Label("تم")
                    Text("اقترن هذا الجهاز مع ${st.peer}", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(Modifier.height(16.dp))
                    Pill("العودة للرئيسية", onExit)
                }
                is PState.Failed -> {
                    Text(st.msg, color = C.red)
                    Spacer(Modifier.height(16.dp))
                    Pill("رجوع", onExit, bg = C.violet)
                }
                PState.Idle -> Text("…")
            }
        }
    }
}

@Composable
fun IncomingScreen(peerName: String, options: List<String>, onPick: (String) -> Unit, onReject: () -> Unit) {
    Centered {
        Spacer(Modifier.height(32.dp))
        Label("طلب اتصال")
        Text(peerName, fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 30.sp)
        Text("يريد التحكم بهذا الجهاز", color = C.muted)
        Spacer(Modifier.height(28.dp))
        Panel(Modifier.fillMaxWidth(), color = C.card2) {
            Text("اختر الرمز الظاهر الآن على $peerName", fontWeight = FontWeight.Bold)
            Text("اختيار رمز خاطئ يلغي الطلب فوراً", color = C.muted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                options.forEach { code ->
                    Box(
                        Modifier.fillMaxWidth()
                            .background(C.card, RoundedCornerShape(22.dp))
                            .border(1.dp, C.line, RoundedCornerShape(22.dp))
                            .clickable { onPick(code) }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { BigCode(Session.pretty(code), color = C.text) }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Pill("رفض", onReject, bg = C.red)
    }
}

sealed interface Phase {
    data object Calling : Phase
    data class Code(val code: String) : Phase
    data object Connecting : Phase
    data object Live : Phase
    data class Ended(val msg: String) : Phase
}

/** Every controller phase except Live. */
@Composable
fun ControlStatusScreen(phase: Phase, peerName: String, onCancel: () -> Unit) {
    when (phase) {
        Phase.Calling -> Waiting("جارٍ الاتصال بـ $peerName…", "ستضيء شاشة الجهاز الآخر ويظهر عليه إشعار", onCancel)
        is Phase.Code -> Centered {
            Spacer(Modifier.height(40.dp))
            Label("رمز المطابقة")
            Spacer(Modifier.height(8.dp))
            Panel(Modifier.fillMaxWidth(), color = C.card2) {
                Text(Session.pretty(phase.code), fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 56.sp, color = C.lime, letterSpacing = 6.sp,
                    style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                Spacer(Modifier.height(12.dp))
                Text("على $peerName اختر هذا الرمز نفسه من بين الرموز الظاهرة، ثم اسمح بمشاركة الشاشة كاملة.", color = C.muted)
            }
            Spacer(Modifier.height(20.dp))
            Pill("إلغاء", onCancel, bg = C.red)
        }
        Phase.Connecting -> Waiting("تمت الموافقة", "جارٍ فتح قناة الفيديو والتحكم…", onCancel)
        Phase.Live -> {}
        is Phase.Ended -> Centered {
            Spacer(Modifier.height(40.dp))
            Text("انتهت المحاولة", fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 28.sp)
            Spacer(Modifier.height(12.dp))
            Panel(Modifier.fillMaxWidth()) { Text(phase.msg) }
            Spacer(Modifier.height(20.dp))
            Pill("رجوع", onCancel, bg = C.violet)
        }
    }
}

@Composable
private fun Waiting(title: String, sub: String, onCancel: () -> Unit) = Centered {
    Spacer(Modifier.height(80.dp))
    CircularProgressIndicator(color = C.lime)
    Spacer(Modifier.height(24.dp))
    Text(title, fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 26.sp)
    Text(sub, color = C.muted)
    Spacer(Modifier.height(32.dp))
    Pill("إلغاء", onCancel, bg = C.red)
}

/** Live session: the remote screen fills the top, system keys along the bottom. */
@Composable
fun LiveScreen(warn: String?, onKey: (String) -> Unit, onEnd: () -> Unit, video: @Composable BoxScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            video()
            warn?.let {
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
            Key(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") { onKey("back") }
            Key(Icons.Filled.Home, "الرئيسية") { onKey("home") }
            Key(Icons.AutoMirrored.Filled.List, "التطبيقات") { onKey("recents") }
            Key(Icons.Filled.Notifications, "الإشعارات") { onKey("notif") }
            Key(Icons.Filled.Lock, "قفل") { onKey("lock") }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onEnd, modifier = Modifier.size(48.dp).background(C.red, RoundedCornerShape(24.dp))) {
                Icon(Icons.Filled.Close, "إنهاء", tint = Color.Black)
            }
        }
    }
}

@Composable
private fun Key(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(icon, label, tint = C.text) }
}
