package com.nj.linktogether.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.nj.linktogether.core.PState
import org.junit.Rule
import org.junit.Test

/** Renders every screen with sample data. Images land in app/src/test/snapshots/images/. */
class ScreenshotsTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, theme = "android:Theme.Material.NoActionBar")

    private val perms = listOf(
        PermRow("الإشعارات", "لإظهار طلب الاتصال", true),
        PermRow("إشعار ملء الشاشة", "لإضاءة الشاشة وعرض الطلب فوق القفل", true),
        PermRow("خدمة الوصول (Accessibility)", "لتنفيذ النقر والسحب عند التحكم بهذا الجهاز", false),
        PermRow("استثناء البطارية", "ليبقى التطبيق متصلاً في الخلفية", true),
    )

    private fun shot(content: @Composable () -> Unit) = paparazzi.snapshot { LtTheme { content() } }

    @Test fun s01_home_unpaired() = shot {
        HomeScreen(false, null, perms, "هذا الجهاز: Samsung SM-S918B · 3fa91c", Triple("", "", ""), {}, {}, {}, {}, { _, _, _ -> })
    }

    @Test fun s02_pair_code() = shot { PairScreen(PState.ShowCode("K7QM-4XTB"), {}, {}, {}, {}) }

    @Test fun s03_pair_enter() = shot { PairScreen(PState.Enter, {}, {}, {}, {}, initialCode = "K7QM-4XTB") }

    @Test fun s04_pair_compare() = shot { PairScreen(PState.Compare("482 913", "Google Pixel 8"), {}, {}, {}, {}) }

    @Test fun s05_home_paired() = shot {
        HomeScreen(true, "Google Pixel 8", perms.map { it.copy(ok = true) }, "هذا الجهاز: Samsung SM-S918B · 3fa91c",
            Triple("", "", ""), {}, {}, {}, {}, { _, _, _ -> })
    }

    @Test fun s06_control_calling() = shot { ControlStatusScreen(Phase.Calling, "Google Pixel 8") {} }

    @Test fun s07_control_code() = shot { ControlStatusScreen(Phase.Code("605127"), "Google Pixel 8") {} }

    @Test fun s08_incoming_request() = shot {
        IncomingScreen("Samsung SM-S918B", listOf("318044", "605127", "772390"), {}, {})
    }

    @Test fun s09_live_session() = shot {
        LiveScreen(null, {}, {}) { FakeRemoteScreen() }
    }

    @Test fun s10_ended() = shot {
        ControlStatusScreen(Phase.Ended("اختير رمز غير مطابق على الجهاز الآخر، فأُلغي الطلب."), "Google Pixel 8") {}
    }

    @Test fun s11_turn_settings() = shot {
        HomeScreen(true, "Google Pixel 8", perms.map { it.copy(ok = true) }, "هذا الجهاز: Samsung SM-S918B · 3fa91c",
            Triple("turn:turn.example.com:3478", "linkuser", "secret"), {}, {}, {}, {}, { _, _, _ -> }, turnOpen = true)
    }
}

/** Stand-in for the streamed video: a mock home screen of the controlled phone (illustration only). */
@Composable
private fun FakeRemoteScreen() {
    Box(Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF2B2350), Color(0xFF12301F))), RoundedCornerShape(24.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(36.dp))
            Text("10:24", color = Color.White, fontSize = 52.sp, fontFamily = SerifDisplay)
            Text("الجمعة، 26 ديسمبر", color = Color(0xFFDDDDEE), fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            val colors = listOf(C.lime, C.violet, Color(0xFF6BC8FF), Color(0xFFFF9F6B))
            repeat(3) { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    repeat(4) { i ->
                        Box(Modifier.size(48.dp).background(colors[(i + row) % 4].copy(alpha = 0.85f), RoundedCornerShape(14.dp)))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
