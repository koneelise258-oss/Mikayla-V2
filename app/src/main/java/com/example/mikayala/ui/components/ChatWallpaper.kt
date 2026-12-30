package com.example.mikayala.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.theme.SoftChatStyles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Photo de fond du chat, avec flou et assombrissement réglables.
 *
 * Le flou est calculé par l'application elle-même : il marche sur TOUS les téléphones
 * (avant, le flou d'Android n'existait qu'à partir d'Android 12 et ne faisait rien ailleurs).
 */
@Composable
fun ChatWallpaperImage(
    uri: String,
    blur: Float,
    alpha: Float,
    dim: Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val deviceProfile = remember(context) { com.example.mikayala.util.DeviceProfile.current(context) }
    val base by produceState<Bitmap?>(initialValue = null, uri, deviceProfile.wallpaperMaxPx) {
        value = withContext(Dispatchers.IO) { decodeSampled(context, uri, deviceProfile.wallpaperMaxPx) }
    }
    val blurStep = blur.roundToInt().coerceIn(0, 25)
    val shown by produceState<ImageBitmap?>(initialValue = null, base, blurStep) {
        val src = base
        value = if (src == null) null else withContext(Dispatchers.Default) {
            try { blurredCopy(src, blurStep).asImageBitmap() } catch (_: Throwable) { src.asImageBitmap() }
        }
    }
    Box(modifier) {
        shown?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = alpha.coerceIn(0f, 1f),
                filterQuality = if (deviceProfile.tier == com.example.mikayala.util.DeviceProfile.Tier.LOW_END) {
                    FilterQuality.Medium
                } else {
                    FilterQuality.High
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        if (dim > 0.01f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim.coerceIn(0f, 0.9f))))
        }
    }
}

/**
 * Motif discret dessiné par-dessus le fond du chat (partagé entre le chat et l'aperçu Fond d'écran).
 * Pour « hearts », utilise le chemin propre SoftChatStyles.heartPath avec tailles et inclinaisons variées.
 */
@Composable
fun ChatWallpaperPatternOverlay(
    pattern: String,
    primaryColor: Color,
    secondaryColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val alphaPrimary = if (isDark) 0.055f else 0.075f
    val alphaSecondary = if (isDark) 0.045f else 0.065f
    Spacer(
        modifier = modifier.drawWithCache {
            val step = 76.dp.toPx()
            val cols = (size.width / step).toInt() + 2
            val rows = (size.height / step).toInt() + 2
            val stroke = Stroke(width = 1.35.dp.toPx())
            val thinStroke = 1.15.dp.toPx()
            val c1 = primaryColor.copy(alpha = alphaPrimary)
            val c2 = secondaryColor.copy(alpha = alphaSecondary)
            val baseHeart = 13.dp.toPx()
            onDrawBehind {
                for (r in 0..rows) {
                    for (c in 0..cols) {
                        val cx = c * step + if (r % 2 == 1) step * 0.5f else 0f
                        val cy = r * step
                        val tint = if ((r + c) % 2 == 0) c1 else c2
                        when (pattern) {
                            "hearts" -> {
                                val hash = (r * 31 + c * 17)
                                val scale = 0.72f + (hash and 3) * 0.22f
                                val angle = ((hash % 5) - 2) * 9f
                                val path = SoftChatStyles.heartPath(cx, cy, baseHeart * scale)
                                rotate(degrees = angle, pivot = Offset(cx, cy)) {
                                    if (hash % 4 == 0) {
                                        drawPath(path = path, color = tint)
                                    } else {
                                        drawPath(path = path, color = tint, style = stroke)
                                    }
                                }
                            }
                            "botanical" -> {
                                val s = 12.dp.toPx()
                                drawOval(
                                    color = tint,
                                    topLeft = Offset(cx - s * 0.4f, cy - s * 0.7f),
                                    size = Size(s * 0.8f, s * 1.4f),
                                    style = stroke
                                )
                                drawLine(tint, Offset(cx, cy - s * 0.6f), Offset(cx, cy + s * 0.85f), strokeWidth = thinStroke)
                            }
                            else -> {
                                val s = 9.dp.toPx()
                                when ((r + c) % 3) {
                                    0 -> drawRoundRect(
                                        color = tint,
                                        topLeft = Offset(cx - s, cy - s * 0.7f),
                                        size = Size(s * 2f, s * 1.4f),
                                        cornerRadius = CornerRadius(s * 0.6f, s * 0.6f),
                                        style = stroke
                                    )
                                    1 -> drawCircle(color = tint, radius = s * 0.75f, center = Offset(cx, cy), style = stroke)
                                    else -> {
                                        drawLine(tint, Offset(cx - s * 0.6f, cy), Offset(cx + s * 0.6f, cy), strokeWidth = thinStroke)
                                        drawLine(tint, Offset(cx, cy - s * 0.6f), Offset(cx, cy + s * 0.6f), strokeWidth = thinStroke)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}

/**
 * Réglage du fond : aperçu en direct + curseurs Flou, Assombrir et Visibilité.
 */
@Composable
fun ChatWallpaperAdjustDialog(
    uri: String,
    initialBlur: Float,
    initialDim: Float,
    initialOpacity: Float,
    onChangePhoto: () -> Unit,
    onRemove: () -> Unit,
    onSave: (blur: Float, dim: Float, opacity: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var blur by remember { mutableFloatStateOf(initialBlur.coerceIn(0f, 25f)) }
    var dim by remember { mutableFloatStateOf(initialDim.coerceIn(0f, 0.85f)) }
    var opacity by remember { mutableFloatStateOf(initialOpacity.coerceIn(0.25f, 1f)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fond de la discussion") },
        text = {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0F0B1A))
                ) {
                    ChatWallpaperImage(uri = uri, blur = blur, alpha = opacity, dim = dim, modifier = Modifier.fillMaxSize())
                    // Petites bulles d'exemple pour juger la lisibilité
                    Column(Modifier.fillMaxSize().padding(12.dp)) {
                        PreviewBubble("Coucou mon cœur 💜", mine = false)
                        Spacer(Modifier.height(8.dp))
                        PreviewBubble("Tu me manques !", mine = true)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("Flou : ${blur.roundToInt()}", fontSize = 13.sp)
                Slider(
                    value = blur, onValueChange = { blur = it }, valueRange = 0f..25f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF9B6BFF), activeTrackColor = Color(0xFF9B6BFF))
                )
                Text("Assombrir : ${(dim * 100).roundToInt()} %", fontSize = 13.sp)
                Slider(
                    value = dim, onValueChange = { dim = it }, valueRange = 0f..0.85f,
                    colors = SliderDefaults.colors(thumbColor = Color(0xFF2FB463), activeTrackColor = Color(0xFF2FB463))
                )
                Text("Visibilité : ${(opacity * 100).roundToInt()} %", fontSize = 13.sp)
                Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.25f..1f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
                    TextButton(onClick = onChangePhoto) { Text("Changer la photo") }
                    TextButton(onClick = onRemove) { Text("Retirer", color = Color(0xFFE5484D)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(blur, dim, opacity) }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
private fun PreviewBubble(text: String, mine: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) androidx.compose.foundation.layout.Arrangement.End else androidx.compose.foundation.layout.Arrangement.Start) {
        if (mine) Spacer(Modifier.width(40.dp))
        Text(
            text,
            fontSize = 13.sp,
            color = Color.White,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(if (mine) Color(0xFF7B4DDB) else Color(0xFF2A2633))
                .padding(horizontal = 12.dp, vertical = 7.dp)
        )
        if (!mine) Spacer(Modifier.width(40.dp))
    }
}

private fun decodeSampled(context: Context, rawUri: String, maxSide: Int): Bitmap? {
    if (rawUri.isBlank()) return null
    val uri = Uri.parse(rawUri.substringBefore('?'))
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSide || bounds.outHeight / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (_: Throwable) {
        null
    }
}

/** Flou rapide : réduction de l'image puis flou par boîtes (2 passes). Agrandie à l'écran, elle reste douce. */
private fun blurredCopy(src: Bitmap, strength: Int): Bitmap {
    if (strength <= 0) return src
    val scale = 1f + strength / 2.5f
    val w = (src.width / scale).roundToInt().coerceAtLeast(16)
    val h = (src.height / scale).roundToInt().coerceAtLeast(16)
    val small = Bitmap.createScaledBitmap(src, w, h, true)
    val radius = (strength / 3).coerceIn(1, 6)
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    repeat(2) {
        boxBlurHorizontal(px, w, h, radius)
        boxBlurVertical(px, w, h, radius)
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(px, 0, w, 0, 0, w, h)
    if (small != src) small.recycle()
    return out
}

private fun boxBlurHorizontal(px: IntArray, w: Int, h: Int, r: Int) {
    val row = IntArray(w)
    val div = 2 * r + 1
    for (y in 0 until h) {
        val off = y * w
        var a = 0; var rr = 0; var g = 0; var b = 0
        for (i in -r..r) {
            val c = px[off + i.coerceIn(0, w - 1)]
            a += c ushr 24; rr += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
        }
        for (x in 0 until w) {
            row[x] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
            val outC = px[off + (x - r).coerceIn(0, w - 1)]
            val inC = px[off + (x + r + 1).coerceIn(0, w - 1)]
            a += (inC ushr 24) - (outC ushr 24)
            rr += ((inC shr 16) and 0xFF) - ((outC shr 16) and 0xFF)
            g += ((inC shr 8) and 0xFF) - ((outC shr 8) and 0xFF)
            b += (inC and 0xFF) - (outC and 0xFF)
        }
        System.arraycopy(row, 0, px, off, w)
    }
}

private fun boxBlurVertical(px: IntArray, w: Int, h: Int, r: Int) {
    val col = IntArray(h)
    val div = 2 * r + 1
    for (x in 0 until w) {
        var a = 0; var rr = 0; var g = 0; var b = 0
        for (i in -r..r) {
            val c = px[i.coerceIn(0, h - 1) * w + x]
            a += c ushr 24; rr += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
        }
        for (y in 0 until h) {
            col[y] = ((a / div) shl 24) or ((rr / div) shl 16) or ((g / div) shl 8) or (b / div)
            val outC = px[(y - r).coerceIn(0, h - 1) * w + x]
            val inC = px[(y + r + 1).coerceIn(0, h - 1) * w + x]
            a += (inC ushr 24) - (outC ushr 24)
            rr += ((inC shr 16) and 0xFF) - ((outC shr 16) and 0xFF)
            g += ((inC shr 8) and 0xFF) - ((outC shr 8) and 0xFF)
            b += (inC and 0xFF) - (outC and 0xFF)
        }
        for (y in 0 until h) px[y * w + x] = col[y]
    }
}
