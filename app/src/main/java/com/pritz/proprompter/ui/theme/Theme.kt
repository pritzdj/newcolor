package com.pritz.proprompter.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object Pp {
    val Bg = Color(0xFF07070A)
    val Surface = Color(0xFF111116)
    val Surface2 = Color(0xFF1A1A21)
    val Stroke = Color(0x1FFFFFFF)
    val Text = Color(0xFFF4F4F6)
    val Dim = Color(0xFF9A9AA6)
    val Faint = Color(0xFF5E5E69)
    val Accent = Color(0xFFFF5A3C)
    val Accent2 = Color(0xFFFF2D87)
    val Violet = Color(0xFF7C5CFF)
    val Cyan = Color(0xFF34E0FF)
    val Rec = Color(0xFFFF3B30)
    val Ok = Color(0xFF3DDC84)
    val Brand = Brush.linearGradient(listOf(Accent, Accent2, Violet))

    val TextColors = listOf(
        "White" to Color(0xFFFFFFFF),
        "Warm" to Color(0xFFFFF1D0),
        "Amber" to Color(0xFFFFD84D),
        "Cyan" to Color(0xFF7CF4FF),
        "Mint" to Color(0xFF8CFFB0),
    )
}

@Composable
fun ProPrompterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pp.Accent,
            secondary = Pp.Violet,
            background = Pp.Bg,
            surface = Pp.Surface,
            surfaceVariant = Pp.Surface2,
            onPrimary = Color.White,
            onBackground = Pp.Text,
            onSurface = Pp.Text,
            onSurfaceVariant = Pp.Dim,
        ),
        typography = Typography(),
        content = content,
    )
}
