package com.example.mikayala.ui.screens.couple.cycle

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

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

val LocalCyclePalette = staticCompositionLocalOf { CycleLight }

@Composable
fun CycleTheme(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalCyclePalette provides CycleLight, content = content)
