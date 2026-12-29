package com.example.mikayala.ui.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** Petit rebond quand [shown] devient vrai sous nos yeux ; rien si c'était déjà affiché. */
@Composable
fun Modifier.popWhenShown(key: Any, shown: Boolean): Modifier {
    val anim = remember(key) { Animatable(1f) }
    var was by remember(key) { mutableStateOf(shown) }
    LaunchedEffect(key, shown) {
        if (shown && !was) {
            anim.snapTo(0.4f)
            was = true
            anim.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 380f))
        } else was = shown
    }
    val waiting = shown && !was
    return this.graphicsLayer {
        val s = if (waiting) 0.4f else anim.value
        scaleX = s
        scaleY = s
    }
}

/** Le bouton s'enfonce légèrement sous le doigt. */
@Composable
fun Modifier.pressScale(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "press")
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}
