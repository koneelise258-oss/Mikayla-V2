package com.example.mikayala.ui.media.photo

import android.graphics.BitmapFactory
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.mikayala.ui.components.EmojiGlyph
import kotlin.math.roundToInt

@Composable
fun PhotoEditorCanvas(
    state: PhotoEditorState,
    viewModel: PhotoEditorViewModel,
    onSwipeUpFilters: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var activePointsFrac by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var draggingOverlayId by remember { mutableStateOf<String?>(null) }
    var inTrashZone by remember { mutableStateOf(false) }

    val colorFilter = remember(state.adjustments, state.activeFilter) {
        ColorMatrixColorFilter(PhotoRenderer.createAdjustedColorMatrix(state.adjustments, state.activeFilter))
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val latestState by rememberUpdatedState(state)

        // Geste principal : dessin/flou/gomme en mode DRAW, sinon glisser vers le haut pour Filtres
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.activeTab, wPx, hPx) {
                    if (state.activeTab == PhotoEditorActiveTab.DRAW) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                activePointsFrac = listOf(Offset((pos.x / wPx).coerceIn(0f, 1f), (pos.y / hPx).coerceIn(0f, 1f)))
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val p = change.position
                                activePointsFrac = activePointsFrac + Offset((p.x / wPx).coerceIn(0f, 1f), (p.y / hPx).coerceIn(0f, 1f))
                            },
                            onDragEnd = {
                                if (activePointsFrac.isNotEmpty()) {
                                    viewModel.addDrawPath(activePointsFrac)
                                }
                                activePointsFrac = emptyList()
                            },
                            onDragCancel = {
                                activePointsFrac = emptyList()
                            }
                        )
                    } else if (state.activeTab == PhotoEditorActiveTab.NONE) {
                        var totalDy = 0f
                        var triggered = false
                        detectDragGestures(
                            onDragStart = {
                                totalDy = 0f
                                triggered = false
                            },
                            onDrag = { _, dragAmount ->
                                totalDy += dragAmount.y
                                if (!triggered && totalDy < -48.dp.toPx()) {
                                    triggered = true
                                    onSwipeUpFilters()
                                }
                            }
                        )
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val area = RectF(0f, 0f, size.width, size.height)
                drawIntoCanvas { composeCanvas ->
                    val native = composeCanvas.nativeCanvas

                    // 1. Traits de flou (enregistrés + trait actif en direct)
                    val blurList = ArrayList<Pair<android.graphics.Path, Float>>()
                    latestState.drawPaths.filter { it.isBlur }.forEach { item ->
                        blurList += buildSmoothPath(item.points, size.width, size.height) to (item.strokeFraction * size.width)
                    }
                    if (activePointsFrac.isNotEmpty() && latestState.brushMode == DrawBrushMode.BLUR) {
                        blurList += buildSmoothPath(activePointsFrac, size.width, size.height) to (viewModel.currentStrokeFraction() * size.width)
                    }
                    val blurred = latestState.blurredBitmap
                    if (blurList.isNotEmpty() && blurred != null) {
                        drawBlurStrokes(native, area, blurred, blurList, colorFilter)
                    }

                    // 2. Traits couleur et gomme dans un calque séparé (la gomme n'efface pas la photo)
                    val inkPaths = latestState.drawPaths.filter { !it.isBlur }
                    val hasActiveInk = activePointsFrac.isNotEmpty() && latestState.brushMode != DrawBrushMode.BLUR
                    if (inkPaths.isNotEmpty() || hasActiveInk) {
                        val layer = native.saveLayer(area, null)
                        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                        }
                        for (item in inkPaths) {
                            if (item.isEraser) {
                                pen.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                            } else {
                                pen.xfermode = null
                                pen.color = item.color.toArgb()
                            }
                            pen.strokeWidth = item.strokeFraction * size.width
                            native.drawPath(buildSmoothPath(item.points, size.width, size.height), pen)
                        }
                        if (hasActiveInk) {
                            if (latestState.brushMode == DrawBrushMode.ERASER) {
                                pen.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                            } else {
                                pen.xfermode = null
                                pen.color = latestState.currentBrushColor.toArgb()
                            }
                            pen.strokeWidth = viewModel.currentStrokeFraction() * size.width
                            native.drawPath(buildSmoothPath(activePointsFrac, size.width, size.height), pen)
                        }
                        native.restoreToCount(layer)
                    }
                }
            }
        }

        // 3. Textes déplaçables, agrandissables et pivotables
        state.textOverlays.forEach { item ->
            var center by remember(item.id, item.centerFrac) { mutableStateOf(item.centerFrac) }
            var scale by remember(item.id, item.scale) { mutableFloatStateOf(item.scale) }
            var rot by remember(item.id, item.rotationDeg) { mutableFloatStateOf(item.rotationDeg) }

            val fontSizeSp = with(density) { (item.sizeFrac * wPx).toSp() }
            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val loose = constraints.copy(minWidth = 0, minHeight = 0)
                        val placeable = measurable.measure(loose)
                        layout(placeable.width, placeable.height) {
                            val cx = (center.x * wPx).roundToInt()
                            val cy = (center.y * hPx).roundToInt()
                            placeable.placeRelative(cx - placeable.width / 2, cy - placeable.height / 2)
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        rotationZ = rot
                    }
                    .pointerInput(item.id, wPx, hPx) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            draggingOverlayId = item.id
                            do {
                                val event = awaitPointerEvent()
                                val pan = event.calculatePan()
                                val zoom = event.calculateZoom()
                                val rotationChange = event.calculateRotation()
                                center = Offset(
                                    (center.x + pan.x / wPx).coerceIn(0.02f, 0.98f),
                                    (center.y + pan.y / hPx).coerceIn(0.02f, 0.98f)
                                )
                                scale = (scale * zoom).coerceIn(0.4f, 4.5f)
                                rot = (rot + rotationChange) % 360f
                                inTrashZone = center.y > 0.87f
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } while (event.changes.any { it.pressed })
                            draggingOverlayId = null
                            if (inTrashZone) {
                                inTrashZone = false
                                viewModel.removeTextOverlay(item.id)
                            } else {
                                viewModel.updateTextTransform(item.id, center, scale, rot)
                            }
                        }
                    }
                    .padding(6.dp)
            ) {
                Text(
                    text = item.text,
                    color = item.color,
                    fontSize = fontSizeSp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = Color.Black.copy(alpha = 0.7f),
                            offset = Offset(0f, 3f),
                            blurRadius = 6f
                        )
                    )
                )
            }
        }

        // 4. Stickers (AppleEmoji et Mes Stickers) déplaçables, agrandissables et pivotables
        state.stickerOverlays.forEach { sticker ->
            var center by remember(sticker.id, sticker.centerFrac) { mutableStateOf(sticker.centerFrac) }
            var scale by remember(sticker.id, sticker.scale) { mutableFloatStateOf(sticker.scale) }
            var rot by remember(sticker.id, sticker.rotationDeg) { mutableFloatStateOf(sticker.rotationDeg) }

            val baseDp = with(density) { (sticker.sizeFrac * wPx).toDp() }
            val staticStickerBitmap = remember(sticker.filePath) {
                sticker.filePath?.let { path ->
                    runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
                }
            }

            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val loose = constraints.copy(minWidth = 0, minHeight = 0)
                        val placeable = measurable.measure(loose)
                        layout(placeable.width, placeable.height) {
                            val cx = (center.x * wPx).roundToInt()
                            val cy = (center.y * hPx).roundToInt()
                            placeable.placeRelative(cx - placeable.width / 2, cy - placeable.height / 2)
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        rotationZ = rot
                    }
                    .pointerInput(sticker.id, wPx, hPx) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            draggingOverlayId = sticker.id
                            do {
                                val event = awaitPointerEvent()
                                val pan = event.calculatePan()
                                val zoom = event.calculateZoom()
                                val rotationChange = event.calculateRotation()
                                center = Offset(
                                    (center.x + pan.x / wPx).coerceIn(0.02f, 0.98f),
                                    (center.y + pan.y / hPx).coerceIn(0.02f, 0.98f)
                                )
                                scale = (scale * zoom).coerceIn(0.35f, 4.5f)
                                rot = (rot + rotationChange) % 360f
                                inTrashZone = center.y > 0.87f
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } while (event.changes.any { it.pressed })
                            draggingOverlayId = null
                            if (inTrashZone) {
                                inTrashZone = false
                                viewModel.removeSticker(sticker.id)
                            } else {
                                viewModel.updateStickerTransform(sticker.id, center, scale, rot)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (staticStickerBitmap != null) {
                    Image(
                        bitmap = staticStickerBitmap,
                        contentDescription = "Sticker",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(baseDp)
                    )
                } else if (sticker.emoji.isNotBlank()) {
                    EmojiGlyph(
                        emoji = sticker.emoji,
                        size = baseDp
                    )
                }
            }
        }

        // Corbeille en bas pendant le déplacement d'un texte ou sticker
        AnimatedVisibility(
            visible = draggingOverlayId != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (inTrashZone) MaterialTheme.colorScheme.error else Color.Black.copy(alpha = 0.7f),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Supprimer",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}
