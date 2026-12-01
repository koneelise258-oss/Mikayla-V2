package com.example.mikayala.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

/**
 * Cœur vectoriel (dessiné, pas un emoji) : dégradé violet → vert, halo, reflet,
 * et un battement doux « boum-boum » toutes les 1,4 s.
 */
@Composable
fun LoveHeart(modifier: Modifier = Modifier, beating: Boolean = true) {
    val beat = if (beating) {
        val t = rememberInfiniteTransition(label = "battement")
        t.animateFloat(
            initialValue = 1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = 1400
                    1f at 0
                    1.12f at 140 using FastOutSlowInEasing
                    1f at 300
                    1.08f at 440 using FastOutSlowInEasing
                    1f at 650
                },
                repeatMode = RepeatMode.Restart
            ),
            label = "echelle"
        ).value
    } else 1f
    Canvas(modifier = modifier.scale(beat)) { drawLoveHeart(this) }
}

private fun heartPath(size: Size, inset: Float = 0f): Path {
    val w = size.width - inset * 2
    val h = size.height - inset * 2
    val x0 = inset
    val y0 = inset
    return Path().apply {
        moveTo(x0 + w * 0.5f, y0 + h * 0.93f)
        cubicTo(x0 + w * 0.18f, y0 + h * 0.70f, x0 - w * 0.02f, y0 + h * 0.45f, x0 + w * 0.08f, y0 + h * 0.24f)
        cubicTo(x0 + w * 0.17f, y0 + h * 0.06f, x0 + w * 0.40f, y0 + h * 0.02f, x0 + w * 0.5f, y0 + h * 0.22f)
        cubicTo(x0 + w * 0.60f, y0 + h * 0.02f, x0 + w * 0.83f, y0 + h * 0.06f, x0 + w * 0.92f, y0 + h * 0.24f)
        cubicTo(x0 + w * 1.02f, y0 + h * 0.45f, x0 + w * 0.82f, y0 + h * 0.70f, x0 + w * 0.5f, y0 + h * 0.93f)
        close()
    }
}

private fun drawLoveHeart(scope: DrawScope) = with(scope) {
    val violet = Color(0xFF9B6BFF)
    val violetDeep = Color(0xFF6A3FD1)
    val green = Color(0xFF2FB463)
    // Halo doux derrière le cœur
    drawCircle(
        brush = Brush.radialGradient(
            listOf(violet.copy(alpha = 0.35f), green.copy(alpha = 0.10f), Color.Transparent),
            center = center,
            radius = size.minDimension * 0.62f
        ),
        radius = size.minDimension * 0.62f
    )
    val inset = size.minDimension * 0.08f
    val path = heartPath(size, inset)
    // Corps du cœur : dégradé diagonal violet → vert
    drawPath(
        path = path,
        brush = Brush.linearGradient(
            colors = listOf(violet, violetDeep, green),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height)
        )
    )
    // Contour fin et lumineux
    drawPath(
        path = path,
        color = Color.White.copy(alpha = 0.35f),
        style = Stroke(width = size.minDimension * 0.025f)
    )
    // Reflet (petite courbe blanche en haut à gauche)
    rotate(degrees = -28f, pivot = Offset(size.width * 0.30f, size.height * 0.30f)) {
        drawArc(
            color = Color.White.copy(alpha = 0.55f),
            startAngle = 200f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(size.width * 0.18f, size.height * 0.20f),
            size = Size(size.width * 0.26f, size.height * 0.22f),
            style = Stroke(width = size.minDimension * 0.05f, cap = StrokeCap.Round)
        )
    }
    drawCircle(
        color = Color.White.copy(alpha = 0.7f),
        radius = size.minDimension * 0.025f,
        center = Offset(size.width * 0.33f, size.height * 0.24f)
    )
}
