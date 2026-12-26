package com.nj.linktogether.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nj.linktogether.R

/** Dark analytics-dashboard look: near-black canvas, soft charcoal bento cards, lime + violet accents. */
object C {
    val bg = Color(0xFF0D0E12)
    val card = Color(0xFF16181E)
    val card2 = Color(0xFF1E2128)
    val line = Color(0xFF2A2E37)
    val text = Color(0xFFF3F4F6)
    val muted = Color(0xFF8D93A0)
    val lime = Color(0xFFD5F56A)
    val violet = Color(0xFF9B8CFF)
    val red = Color(0xFFFF6B6B)
}

val SerifText = FontFamily(
    Font(R.font.serif_text_regular, FontWeight.Normal),
    Font(R.font.serif_text_bold, FontWeight.Bold),
)
val SerifDisplay = FontFamily(Font(R.font.serif_display_bold, FontWeight.Bold))

private val base = Typography()
private fun TextStyle.t() = copy(fontFamily = SerifText)
private fun TextStyle.d() = copy(fontFamily = SerifDisplay)
private val AppType = Typography(
    displayLarge = base.displayLarge.d(), displayMedium = base.displayMedium.d(), displaySmall = base.displaySmall.d(),
    headlineLarge = base.headlineLarge.d(), headlineMedium = base.headlineMedium.d(), headlineSmall = base.headlineSmall.d(),
    titleLarge = base.titleLarge.t(), titleMedium = base.titleMedium.t(), titleSmall = base.titleSmall.t(),
    bodyLarge = base.bodyLarge.t(), bodyMedium = base.bodyMedium.t(), bodySmall = base.bodySmall.t(),
    labelLarge = base.labelLarge.t(), labelMedium = base.labelMedium.t(), labelSmall = base.labelSmall.t(),
)

@Composable
fun LtTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = C.bg, surface = C.card, primary = C.lime, onPrimary = Color.Black,
            secondary = C.violet, onSecondary = Color.Black, onBackground = C.text, onSurface = C.text,
            error = C.red,
        ),
        typography = AppType,
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(color = C.bg, modifier = Modifier.fillMaxSize()) { content() }
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, color: Color = C.card, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .background(color, RoundedCornerShape(28.dp))
            .border(1.dp, C.line, RoundedCornerShape(28.dp))
            .padding(20.dp),
        content = content,
    )
}

@Composable
fun Pill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, bg: Color = C.lime, fg: Color = Color.Black, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg, disabledContainerColor = C.card2),
    ) { Text(text, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
}

@Composable
fun Label(text: String) = Text(text, color = C.muted, fontSize = 13.sp)

@Composable
fun BigCode(text: String, color: Color = C.lime) =
    Text(text, color = color, fontFamily = SerifDisplay, fontWeight = FontWeight.Bold, fontSize = 44.sp, letterSpacing = 4.sp,
        style = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))

@Composable
fun Centered(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp)) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}
