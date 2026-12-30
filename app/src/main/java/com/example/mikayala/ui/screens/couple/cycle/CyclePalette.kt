package com.example.mikayala.ui.screens.couple.cycle

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.mikayala.theme.MikayalaColors

@Immutable
data class CyclePalette(
    val isDark: Boolean,
    val bg: Color,
    val card: Color,
    val text: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val soft: Color,
    val period: Color,
    val fertile: Color,
    val ovulation: Color
)

val CycleLight = CyclePalette(
    isDark = false,
    bg = Color(0xFFF8F6FE),
    card = Color.White,
    text = Color(0xFF1A1625),
    muted = Color(0xFF645D75),
    line = Color(0xFFE4DCF5),
    accent = Color(0xFF7C3AED),
    onAccent = Color.White,
    soft = Color(0xFFEDE6FE),
    period = Color(0xFFD6336C),
    fertile = Color(0xFFA78BFA),
    ovulation = Color(0xFF5B21B6)
)

val CycleDark = CyclePalette(
    isDark = true,
    bg = Color(0xFF0D0916),
    card = Color(0xFF1A1329),
    text = Color(0xFFF5F1FF),
    muted = Color(0xFFB3A7CF),
    line = Color(0xFF30254A),
    accent = Color(0xFFA988FF),
    onAccent = Color(0xFF160D2B),
    soft = Color(0xFF2B1F4B),
    period = Color(0xFFFF7AA8),
    fertile = Color(0xFF8B6CF0),
    ovulation = Color(0xFFE2D4FF)
)

val LocalCyclePalette = staticCompositionLocalOf { CycleLight }

@Composable
fun CycleTheme(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalCyclePalette provides if (MikayalaColors.isDark) CycleDark else CycleLight, content = content)
