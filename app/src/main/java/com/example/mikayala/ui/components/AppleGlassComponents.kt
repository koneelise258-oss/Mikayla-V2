package com.example.mikayala.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.mikayala.theme.MikayalaColors

/**
 * Jetons d'animation et surfaces verre dépoli inspirés d'Apple iOS 18.
 * Conçus pour rester fluides à 60/120 Hz sur tous les appareils Android (API 23+).
 */
object AppleMotion {
    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = 460f
    )

    fun <T> bouncySpring() = spring<T>(
        dampingRatio = 0.66f,
        stiffness = 420f
    )

    fun <T> gentleSpring() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )
}

/**
 * Surface discrète façon iOS 18 (léger givrage sans effet Liquid Glass prononcé),
 * réservée à quelques éléments flottants (bulle de réactions, bouton bas de page, cadenas).
 */
@Composable
fun AppleGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    tintColor: Color? = null,
    alpha: Float? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 0.5.dp,
    shadowElevation: Dp = 2.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val c = MikayalaColors
    val base = tintColor ?: c.surfaceElevated
    val resolvedAlpha = alpha ?: if (c.isDark) 0.88f else 0.93f
    val topSpecular = if (c.isDark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.25f)
    val resolvedBorder = borderColor ?: c.borderStrong.copy(alpha = if (c.isDark) 0.55f else 0.70f)

    Surface(
        shape = shape,
        color = base.copy(alpha = resolvedAlpha),
        shadowElevation = shadowElevation,
        border = BorderStroke(borderWidth, resolvedBorder),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(topSpecular, Color.Transparent)
                    )
                ),
            content = content
        )
    }
}

/**
 * Effet de pression élastique type iOS (légère réduction à l'appui, rebond doux au relâchement).
 */
@Composable
fun Modifier.applePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.955f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = AppleMotion.bouncySpring(),
        label = "apple_press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Animation d'apparition « iMessage / Apple » pour une nouvelle bulle envoyée ou reçue.
 * Uniquement jouée pour les messages fraîchement créés (pas lors du défilement de l'historique).
 */
@Composable
fun Modifier.appleMessagePopEntrance(
    messageId: String,
    createdAt: Long,
    isSender: Boolean
): Modifier {
    val isFresh = remember(messageId) {
        val age = System.currentTimeMillis() - createdAt
        age in -5_000L..6_000L
    }
    val progress = remember(messageId) { Animatable(if (isFresh) 0f else 1f) }
    LaunchedEffect(messageId) {
        if (isFresh && progress.value < 1f) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.74f,
                    stiffness = 440f
                )
            )
        }
    }
    if (!isFresh && progress.value >= 1f) return this
    val p = progress.value
    val alpha = (p * 1.45f).coerceIn(0f, 1f)
    val scale = 0.84f + 0.16f * p
    return this.graphicsLayer {
        this.alpha = alpha
        this.scaleX = scale
        this.scaleY = scale
        this.translationY = (1f - p) * 24.dp.toPx()
        this.transformOrigin = TransformOrigin(if (isSender) 0.94f else 0.06f, 0.95f)
    }
}
