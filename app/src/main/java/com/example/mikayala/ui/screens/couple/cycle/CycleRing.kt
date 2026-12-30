package com.example.mikayala.ui.screens.couple.cycle

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.mikayala.util.CycleDay
import com.example.mikayala.util.CycleMath
import com.example.mikayala.util.CyclePhase
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CycleRing(
    today: CycleDay,
    length: Int,
    period: Int,
    modifier: Modifier = Modifier,
    center: @Composable () -> Unit
) {
    val p = LocalCyclePalette.current
    val context = LocalContext.current
    val animated = remember {
        try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        } catch (_: Throwable) {
            true
        }
    }
    val reveal = remember { Animatable(if (animated) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animated) reveal.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    }
    val pulse = if (animated) {
        rememberInfiniteTransition(label = "cycle").animateFloat(
            initialValue = 1f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pulse"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    fun color(day: Int) = when (CycleMath.phaseOf(day, length, period)) {
        CyclePhase.PERIOD -> p.period
        CyclePhase.OVULATION -> p.ovulation
        CyclePhase.FERTILE -> p.fertile
        else -> if (p.isDark) p.line else Color(0xFFDDD3F5)
    }

    Box(
        modifier = modifier
            .size(236.dp)
            .semantics(mergeDescendants = true) {},
        contentAlignment = Alignment.Center
    ) {
        // Les animations sont lues dans le dessin seulement : aucune recomposition
        Canvas(Modifier.fillMaxSize()) {
            val c = this.center
            val r = size.minDimension / 2 - 14.dp.toPx()
            fun at(day: Int): Offset {
                val a = Math.toRadians(-90.0 + (day - 1) * 360.0 / length)
                return Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())
            }
            val current = today.day.coerceIn(1, length)
            if (p.isDark) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF5A3AA8), Color(0xFF1F1440)),
                        center = Offset(c.x - r * .22f, c.y - r * .32f),
                        radius = r * 1.25f
                    ),
                    radius = (r - 18.dp.toPx()) * (0.985f + 0.015f * pulse.value),
                    center = c
                )
                val step = 360f / length
                for (d in 1..(length * reveal.value).toInt()) {
                    drawArc(
                        color = color(d),
                        startAngle = -90f + (d - 1) * step - step / 2,
                        sweepAngle = step + .6f,
                        useCenter = false,
                        topLeft = Offset(c.x - r, c.y - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke(9.dp.toPx(), cap = StrokeCap.Butt)
                    )
                }
                drawCircle(p.accent.copy(alpha = .35f), 13.dp.toPx() * pulse.value, at(current))
                drawCircle(Color.White, 9.dp.toPx(), at(current))
            } else {
                for (d in 1..(length * reveal.value).toInt()) {
                    if (d != current) {
                        drawCircle(color(d), (if (d == CycleMath.ovulationDay(length)) 8 else 6).dp.toPx(), at(d))
                    }
                }
                drawCircle(p.accent.copy(alpha = .22f), 14.dp.toPx() * pulse.value, at(current))
                drawCircle(p.accent, 12.dp.toPx(), at(current))
            }
        }
        center()
    }
}
