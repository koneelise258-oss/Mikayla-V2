package com.example.mikayala.ui.media.crop

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

enum class CropHandle(
    val left: Boolean = false,
    val top: Boolean = false,
    val right: Boolean = false,
    val bottom: Boolean = false
) {
    TL(left = true, top = true),
    TR(top = true, right = true),
    BL(left = true, bottom = true),
    BR(right = true, bottom = true),
    L(left = true),
    T(top = true),
    R(right = true),
    B(bottom = true),
    MOVE;

    val isCorner get() = (left || right) && (top || bottom)
}

/** Calculs purs, à tester. Rect en fractions de l'image (0 à 1). ratio = largeur/hauteur en fractions. */
object CropMath {
    private const val MIN = 0.08f
    fun full() = Rect(0f, 0f, 1f, 1f)
    fun centered(ratio: Float): Rect {
        val w = minOf(1f, ratio)
        val h = w / ratio
        return Rect((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2)
    }

    fun drag(r: Rect, h: CropHandle, dx: Float, dy: Float, ratio: Float?): Rect {
        if (h == CropHandle.MOVE) {
            return r.translate(dx.coerceIn(-r.left, 1f - r.right), dy.coerceIn(-r.top, 1f - r.bottom))
        }
        val l = if (h.left) (r.left + dx).coerceIn(0f, (r.right - MIN).coerceAtLeast(0f)) else r.left
        val rr = if (h.right) (r.right + dx).coerceIn((r.left + MIN).coerceAtMost(1f), 1f) else r.right
        val t = if (h.top) (r.top + dy).coerceIn(0f, (r.bottom - MIN).coerceAtLeast(0f)) else r.top
        val b = if (h.bottom) (r.bottom + dy).coerceIn((r.top + MIN).coerceAtMost(1f), 1f) else r.bottom
        if (ratio == null) return Rect(l, t, rr, b)
        if (!h.isCorner) return r
        val maxW = minOf(if (h.left) r.right else 1f - r.left, (if (h.top) r.bottom else 1f - r.top) * ratio)
        val minW = minOf(maxW, minOf(MIN, maxW))
        val w = (if (h.left) r.right - l else rr - r.left).coerceIn(minW, maxW.coerceAtLeast(minW))
        val hh = w / ratio
        return Rect(
            if (h.left) r.right - w else r.left,
            if (h.top) r.bottom - hh else r.top,
            if (h.left) r.right else r.left + w,
            if (h.top) r.bottom else r.top + hh
        )
    }
}

// Ordre : miroir, puis rotation (sens horaire), puis cadre
data class CropResult(val rect: Rect, val quarterTurns: Int, val mirrored: Boolean = false)

fun Bitmap.mirror(on: Boolean): Bitmap = if (!on) this else
    Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postScale(-1f, 1f) }, true)

fun Bitmap.quarterTurn(turns: Int): Bitmap = if (turns % 4 == 0) this else
    Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(90f * (turns % 4)) }, true)

fun Bitmap.cropTo(r: Rect): Bitmap {
    val x = (r.left * width).roundToInt().coerceIn(0, width - 1)
    val y = (r.top * height).roundToInt().coerceIn(0, height - 1)
    return Bitmap.createBitmap(
        this,
        x,
        y,
        (r.width * width).roundToInt().coerceIn(1, width - x),
        (r.height * height).roundToInt().coerceIn(1, height - y)
    )
}

private enum class CropFormatPreset(val label: String, val pixelRatio: Float?) {
    FREE("Libre", null),
    ORIGINAL("Original", -1f),
    SQUARE("Carré", 1f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    VERTICAL_9_16("9:16", 9f / 16f),
    WIDE_16_9("16:9", 16f / 9f)
}

@Composable
fun CropScreen(
    source: Bitmap,
    allowMirror: Boolean,
    onCancel: () -> Unit,
    onDone: (CropResult) -> Unit
) {
    var turns by remember { mutableIntStateOf(0) }
    var mirrored by remember { mutableStateOf(false) }
    val bmp = remember(source, turns, mirrored) { source.mirror(mirrored).quarterTurn(turns) }
    var crop by remember(bmp) { mutableStateOf(CropMath.full()) }
    var ratio by remember(bmp) { mutableStateOf<Float?>(null) }
    var selectedPreset by remember(bmp) { mutableStateOf(CropFormatPreset.FREE) }
    var formatMenuOpen by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(28.dp),
            contentAlignment = Alignment.Center
        ) {
            val d = LocalDensity.current
            val fit = minOf(constraints.maxWidth / bmp.width.toFloat(), constraints.maxHeight / bmp.height.toFloat())
            val w = bmp.width * fit
            val h = bmp.height * fit
            Box(Modifier.size(with(d) { w.toDp() }, with(d) { h.toDp() })) {
                Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(bmp, w, h, ratio) {
                            val reach = 32.dp.toPx()
                            var active: CropHandle? = null
                            detectDragGestures(
                                onDragStart = { p ->
                                    val r = Rect(crop.left * w, crop.top * h, crop.right * w, crop.bottom * h)
                                    val points = mapOf(
                                        CropHandle.TL to r.topLeft, CropHandle.TR to r.topRight,
                                        CropHandle.BL to r.bottomLeft, CropHandle.BR to r.bottomRight
                                    ) + if (ratio == null) mapOf(
                                        CropHandle.L to r.centerLeft, CropHandle.R to r.centerRight,
                                        CropHandle.T to r.topCenter, CropHandle.B to r.bottomCenter
                                    ) else emptyMap()
                                    val near = points.minByOrNull { (_, q) -> (q - p).getDistance() }
                                    active = when {
                                        near != null && (near.value - p).getDistance() <= reach -> near.key
                                        r.contains(p) -> CropHandle.MOVE
                                        else -> null
                                    }
                                },
                                onDragEnd = { active = null },
                                onDragCancel = { active = null }
                            ) { change, drag ->
                                active?.let {
                                    change.consume()
                                    crop = CropMath.drag(crop, it, drag.x / w, drag.y / h, ratio)
                                }
                            }
                        }
                ) {
                    val r = Rect(
                        crop.left * size.width,
                        crop.top * size.height,
                        crop.right * size.width,
                        crop.bottom * size.height
                    )
                    clipRect(r.left, r.top, r.right, r.bottom, ClipOp.Difference) {
                        drawRect(Color.Black.copy(alpha = 0.6f))
                    }
                    for (i in 1..2) {
                        val x = r.left + r.width * i / 3
                        val y = r.top + r.height * i / 3
                        drawLine(Color.White.copy(alpha = 0.4f), Offset(x, r.top), Offset(x, r.bottom), 1f)
                        drawLine(Color.White.copy(alpha = 0.4f), Offset(r.left, y), Offset(r.right, y), 1f)
                    }
                    drawRect(Color.White, r.topLeft, r.size, style = Stroke(1.5.dp.toPx()))
                    val s = 4.dp.toPx()
                    val len = minOf(22.dp.toPx(), r.width / 3, r.height / 3)
                    listOf(
                        r.topLeft to Offset(1f, 1f),
                        r.topRight to Offset(-1f, 1f),
                        r.bottomLeft to Offset(1f, -1f),
                        r.bottomRight to Offset(-1f, -1f)
                    ).forEach { (p, k) ->
                        drawLine(Color.White, p, p + Offset(len * k.x, 0f), s, StrokeCap.Round)
                        drawLine(Color.White, p, p + Offset(0f, len * k.y), s, StrokeCap.Round)
                    }
                }
            }
        }

        // Barre du bas : Annuler | Pivoter | Miroir (si allowMirror) | Format | Terminé
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xE6111318))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("crop_cancel_button")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text(" Annuler", color = Color.White, fontSize = 13.sp)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = { turns = (turns + 1) % 4 },
                    modifier = Modifier.testTag("crop_rotate_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Pivoter", tint = Color.White)
                }

                if (allowMirror) {
                    IconButton(
                        onClick = { mirrored = !mirrored },
                        modifier = Modifier.testTag("crop_mirror_button")
                    ) {
                        Icon(
                            Icons.Rounded.Flip,
                            contentDescription = "Miroir",
                            tint = if (mirrored) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                }

                Box {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (ratio != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.1f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { formatMenuOpen = true }
                            .testTag("crop_format_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AspectRatio,
                                contentDescription = "Format",
                                tint = if (ratio != null) MaterialTheme.colorScheme.primary else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = selectedPreset.label,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = formatMenuOpen,
                        onDismissRequest = { formatMenuOpen = false }
                    ) {
                        CropFormatPreset.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = preset.label,
                                        fontWeight = if (selectedPreset == preset) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    formatMenuOpen = false
                                    selectedPreset = preset
                                    val nextRatio = when (preset) {
                                        CropFormatPreset.FREE -> null
                                        CropFormatPreset.ORIGINAL -> 1f
                                        else -> (preset.pixelRatio ?: 1f) * bmp.height / bmp.width
                                    }
                                    ratio = nextRatio
                                    crop = nextRatio?.let(CropMath::centered) ?: CropMath.full()
                                }
                            )
                        }
                    }
                }
            }

            TextButton(
                onClick = { onDone(CropResult(crop, turns, mirrored)) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("crop_done_button")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    " Terminé",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
