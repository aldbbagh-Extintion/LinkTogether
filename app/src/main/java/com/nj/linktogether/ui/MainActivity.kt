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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nj.linktogether.core.Bus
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

    private class Perm(val row: PermRow, val fix: () -> Unit)

    private fun perms(): List<Perm> {
        val nm = getSystemService(NotificationManager::class.java)
        val pm = getSystemService(PowerManager::class.java)
        return listOf(
            Perm(
                PermRow("الإشعارات", "لإظهار طلب الاتصال",
                    Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
            ) { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
            Perm(
                PermRow("إشعار ملء الشاشة", "لإضاءة الشاشة وعرض الطلب فوق القفل",
                    Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent())
            ) {
                if (Build.VERSION.SDK_INT >= 34) open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            },
            Perm(
                PermRow("خدمة الوصول (Accessibility)",
                    "لتنفيذ النقر والسحب عند التحكم بهذا الجهاز. إن ظهر «إعداد مقيّد»: معلومات التطبيق ← ⋮ ← السماح بالإعدادات المقيّدة",
                    ControlA11yService.isEnabled(this))
            ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            Perm(
                PermRow("استثناء البطارية", "ليبقى التطبيق متصلاً في الخلفية", pm.isIgnoringBatteryOptimizations(packageName))
            ) { open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) },
        )
    }

    private fun open(i: Intent) {
        try { startActivity(i) } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    @Composable
    private fun Root() {
        var screen by remember { mutableStateOf("home") }
        if (screen == "pair") {
            val st by PairFlow.state.collectAsState()
            val exit = { PairFlow.reset(); screen = "home" }
            BackHandler { exit() }
            PairScreen(st, onExit = exit, onJoin = { PairFlow.join(it) }, onConfirm = { PairFlow.confirm() }, onDeny = { PairFlow.deny() })
        } else {
            @Suppress("UNUSED_VARIABLE") val t = tick.intValue // recompose on resume
            val online by Bus.online.collectAsState()
            val perms = perms()
            HomeScreen(
                online = online,
                peerName = Store.pair()?.peerName,
                perms = perms.map { it.row },
                deviceLine = "هذا الجهاز: ${Store.deviceName} · ${Store.deviceId.take(6)}",
                turn = Triple(Store.turnUrl, Store.turnUser, Store.turnPass),
                onControl = { startActivity(Intent(this, ControlActivity::class.java)) },
                onUnpair = {
                    Store.clearPair()
                    stopService(Intent(this, HostService::class.java))
                    tick.intValue++
                },
                onPair = { host -> if (host) PairFlow.host() else PairFlow.enter(); screen = "pair" },
                onFix = { perms[it].fix() },
                onSaveTurn = { u, n, p -> Store.turnUrl = u; Store.turnUser = n; Store.turnPass = p },
            )
        }
    }
}
