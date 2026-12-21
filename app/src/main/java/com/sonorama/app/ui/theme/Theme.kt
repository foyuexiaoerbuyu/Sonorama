package com.sonorama.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 全局色板：音乐用红、影像用蓝，底子是近黑。 */
object C {
    val Bg = Color(0xFF07070A)
    val Surface = Color(0xFF0C0C11)
    val Card = Color(0xFF16161C)
    val Card2 = Color(0xFF1D1D25)
    val Text = Color(0xFFF0F0F5)
    val Muted = Color(0xFF8A8A96)
    val Muted2 = Color(0xFF5C5C68)
    val Red = Color(0xFFFF3D5E)
    val Blue = Color(0xFF4E7BFF)
    val Gold = Color(0xFFE7B15B)
    val Green = Color(0xFF3ED598)
    val Line = Color(0x14FFFFFF)
    val LineStrong = Color(0x24FFFFFF)
}

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Text),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = C.Text),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text),
    bodyLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, color = C.Text),
    bodyMedium = TextStyle(fontSize = 12.5.sp, fontWeight = FontWeight.Normal, color = C.Muted),
    bodySmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Normal, color = C.Muted2),
    labelSmall = TextStyle(fontSize = 9.5.sp, fontWeight = FontWeight.Medium, color = C.Muted)
)

@Composable
fun SonoramaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Red,
            onPrimary = Color.White,
            secondary = C.Blue,
            background = C.Bg,
            surface = C.Card,
            onBackground = C.Text,
            onSurface = C.Text
        ),
        typography = AppTypography,
        content = content
    )
}