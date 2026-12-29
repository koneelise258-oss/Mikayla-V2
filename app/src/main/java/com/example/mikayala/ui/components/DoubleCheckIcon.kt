package com.example.mikayala.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.example.mikayala.theme.MikayalaColors

@Composable
fun MessageStatusIndicator(
    status: String,
    modifier: Modifier = Modifier,
    onOutgoingBubble: Boolean = false,
    onMediaOverlay: Boolean = false
) {
    val c = MikayalaColors
    val neutralTint = when {
        onMediaOverlay -> Color.White.copy(alpha = 0.85f)
        onOutgoingBubble -> Color.White.copy(alpha = 0.72f)
        else -> c.textMuted
    }
    val readTint = when {
        onMediaOverlay -> Color(0xFF5CE1E6)
        onOutgoingBubble -> Color(0xFF6EE7B7)
        c.isDark -> Color(0xFF5CE1E6)
        else -> Color(0xFF0284C7)
    }

    val checkTint by androidx.compose.animation.animateColorAsState(
        if (status == "read") readTint else neutralTint,
        androidx.compose.animation.core.tween(350), label = "read_tint"
    )

    Box(
        modifier = modifier.size(16.dp),
        contentAlignment = Alignment.Center
    ) {
        when (status) {
            "pending", "sending", "queued_offline" -> {
                Icon(
                    imageVector = Icons.Rounded.AccessTime,
                    contentDescription = "En attente / Envoi",
                    tint = neutralTint,
                    modifier = Modifier.size(11.dp)
                )
            }
            "sent" -> {
                SingleCheck(color = neutralTint)
            }
            "delivered", "read" -> DoubleCheck(color = checkTint)
            "failed" -> Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Échec d'envoi",
                tint = if (onOutgoingBubble || onMediaOverlay) Color(0xFFFFB4AB) else c.danger,
                modifier = Modifier.size(13.dp)
            )
            else -> {
                SingleCheck(color = neutralTint)
            }
        }
    }
}

@Composable
fun SingleCheck(color: Color) {
    Canvas(modifier = Modifier.size(13.dp)) {
        val stroke = 1.65.dp.toPx()
        val start = Offset(size.width * 0.14f, size.height * 0.54f)
        val mid = Offset(size.width * 0.42f, size.height * 0.80f)
        val end = Offset(size.width * 0.88f, size.height * 0.24f)

        drawLine(color, start, mid, strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, mid, end, strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun DoubleCheck(color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val stroke = 1.65.dp.toPx()
        val start1 = Offset(size.width * 0.06f, size.height * 0.54f)
        val mid1 = Offset(size.width * 0.31f, size.height * 0.80f)
        val end1 = Offset(size.width * 0.65f, size.height * 0.24f)

        drawLine(color, start1, mid1, strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, mid1, end1, strokeWidth = stroke, cap = StrokeCap.Round)

        val start2 = Offset(size.width * 0.31f, size.height * 0.54f)
        val mid2 = Offset(size.width * 0.56f, size.height * 0.80f)
        val end2 = Offset(size.width * 0.92f, size.height * 0.24f)

        drawLine(color, start2, mid2, strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, mid2, end2, strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
