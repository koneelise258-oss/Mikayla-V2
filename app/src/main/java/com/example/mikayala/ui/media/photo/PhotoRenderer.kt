package com.example.mikayala.ui.media.photo

import android.content.Context
import android.graphics.*
import android.os.Build
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import com.example.mikayala.ui.components.AppleEmoji
import com.example.mikayala.ui.media.SendQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Copie très floue de la photo, calculée une fois après chaque recadrage. */
fun strongBlur(src: Bitmap): Bitmap {
    val k = 28f / maxOf(src.width, src.height).coerceAtLeast(1)
    val tiny = Bitmap.createScaledBitmap(
        src,
        (src.width * k).toInt().coerceAtLeast(2),
        (src.height * k).toInt().coerceAtLeast(2),
        true
    )
    val out = Bitmap.createScaledBitmap(
        tiny,
        (src.width / 4).coerceAtLeast(2),
        (src.height / 4).coerceAtLeast(2),
        true
    )
    if (tiny !== src && tiny !== out) tiny.recycle()
    return out
}

/** Même fonction pour l'aperçu et l'image envoyée. path est déjà à la taille de « area ». */
fun drawBlurStrokes(
    canvas: Canvas,
    area: RectF,
    blurred: Bitmap,
    strokes: List<Pair<Path, Float>>,
    colors: ColorFilter?
) {
    if (strokes.isEmpty()) return
    val layer = canvas.saveLayer(area, null)
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    strokes.forEach { (path, width) ->
        pen.strokeWidth = width
        canvas.drawPath(path, pen)
    }
    canvas.drawBitmap(
        blurred,
        null,
        area,
        Paint(Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            colorFilter = colors
        }
    )
    canvas.restoreToCount(layer)
}

fun buildSmoothPath(points: List<Offset>, width: Float, height: Float): Path {
    val path = Path()
    if (points.isEmpty()) return path
    val x0 = points[0].x * width
    val y0 = points[0].y * height
    path.moveTo(x0, y0)
    if (points.size == 1) {
        path.lineTo(x0 + 0.5f, y0 + 0.5f)
        return path
    }
    for (i in 1 until points.size - 1) {
        val x1 = points[i].x * width
        val y1 = points[i].y * height
        val mx = (x1 + points[i + 1].x * width) / 2f
        val my = (y1 + points[i + 1].y * height) / 2f
        path.quadTo(x1, y1, mx, my)
    }
    val last = points.last()
    path.lineTo(last.x * width, last.y * height)
    return path
}

object PhotoRenderer {

    suspend fun renderToWebpBytes(
        context: Context,
        state: PhotoEditorState,
        quality: SendQuality = state.quality
    ): ByteArray? = withContext(Dispatchers.Default) {
        val working = state.workingBitmap ?: return@withContext null
        try {
            // Ne jamais agrandir une photo plus petite que la qualité choisie
            val maxSide = quality.photoMaxSide
            val longest = maxOf(working.width, working.height).coerceAtLeast(1)
            val scaleDown = minOf(1f, maxSide.toFloat() / longest)
            val outW = (working.width * scaleDown).toInt().coerceAtLeast(1)
            val outH = (working.height * scaleDown).toInt().coerceAtLeast(1)
            val outWf = outW.toFloat()
            val outHf = outH.toFloat()
            val area = RectF(0f, 0f, outWf, outHf)

            val renderedBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(renderedBitmap)

            // 1. Photo avec filtre et réglages
            val colorMatrix = createAdjustedColorMatrix(state.adjustments, state.activeFilter)
            val androidColorFilter = ColorMatrixColorFilter(colorMatrix)
            val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = androidColorFilter
            }
            canvas.drawBitmap(working, null, area, imagePaint)

            // 2. Flou (avec même ColorFilter que la photo)
            val blurPaths = state.drawPaths.filter { it.isBlur }
            if (blurPaths.isNotEmpty()) {
                val blurred = state.blurredBitmap ?: strongBlur(working)
                val nativeStrokes = blurPaths.map { item ->
                    buildSmoothPath(item.points, outWf, outHf) to (item.strokeFraction * outWf)
                }
                drawBlurStrokes(canvas, area, blurred, nativeStrokes, androidColorFilter)
            }

            // 3. Dessins dans un calque séparé (la gomme n'efface que les traits)
            val inkPaths = state.drawPaths.filter { !it.isBlur }
            if (inkPaths.isNotEmpty()) {
                val strokeLayer = canvas.saveLayer(area, null)
                val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                for (pathItem in inkPaths) {
                    if (pathItem.points.isEmpty()) continue
                    if (pathItem.isEraser) {
                        pathPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                    } else {
                        pathPaint.xfermode = null
                        pathPaint.color = pathItem.color.toArgb()
                    }
                    pathPaint.strokeWidth = pathItem.strokeFraction * outWf
                    canvas.drawPath(buildSmoothPath(pathItem.points, outWf, outHf), pathPaint)
                }
                canvas.restoreToCount(strokeLayer)
            }

            // 4. Textes (centrés sur centerFrac, rotation & scale identiques à l'aperçu)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            for (item in state.textOverlays) {
                val cx = item.centerFrac.x * outWf
                val cy = item.centerFrac.y * outHf
                val textPx = item.sizeFrac * outWf * item.scale
                textPaint.color = item.color.toArgb()
                textPaint.textSize = textPx
                textPaint.setShadowLayer(textPx * 0.14f, 0f, textPx * 0.05f, android.graphics.Color.argb(180, 0, 0, 0))
                val lines = item.text.split("\n")
                val fm = textPaint.fontMetrics
                val lineHeight = fm.descent - fm.ascent
                val totalHeight = lineHeight * lines.size
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(item.rotationDeg)
                lines.forEachIndexed { idx, line ->
                    val lineCenterY = -totalHeight / 2f + lineHeight * (idx + 0.5f)
                    val baseline = lineCenterY - (fm.ascent + fm.descent) / 2f
                    canvas.drawText(line, 0f, baseline, textPaint)
                }
                canvas.restore()
            }

            // 5. Stickers (AppleEmoji ou Mes Stickers, centrés avec rotation & scale)
            val stickerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val emojiFallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
            }
            for (sticker in state.stickerOverlays) {
                val cx = sticker.centerFrac.x * outWf
                val cy = sticker.centerFrac.y * outHf
                val targetPx = sticker.sizeFrac * outWf * sticker.scale
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(sticker.rotationDeg)
                val bmp: Bitmap? = when {
                    !sticker.filePath.isNullOrBlank() -> runCatching { BitmapFactory.decodeFile(sticker.filePath) }.getOrNull()
                    sticker.emoji.isNotBlank() -> AppleEmoji.androidBitmapForEmoji(context, sticker.emoji)
                    else -> null
                }
                if (bmp != null) {
                    val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                    val drawW = if (aspect >= 1f) targetPx else targetPx * aspect
                    val drawH = if (aspect >= 1f) targetPx / aspect else targetPx
                    val dst = RectF(-drawW / 2f, -drawH / 2f, drawW / 2f, drawH / 2f)
                    canvas.drawBitmap(bmp, null, dst, stickerPaint)
                } else if (sticker.emoji.isNotBlank()) {
                    emojiFallbackPaint.textSize = targetPx * 0.85f
                    val fm = emojiFallbackPaint.fontMetrics
                    canvas.drawText(sticker.emoji, 0f, -(fm.ascent + fm.descent) / 2f, emojiFallbackPaint)
                }
                canvas.restore()
            }

            // 6. Encodage WebP selon la qualité choisie
            val outputStream = ByteArrayOutputStream()
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            renderedBitmap.compress(format, quality.photoQuality, outputStream)
            val finalBytes = outputStream.toByteArray()
            renderedBitmap.recycle()

            Log.d("PhotoRenderer", "Rendered edited photo to WebP: ${finalBytes.size} bytes (${outW}x$outH, q=${quality.photoQuality})")
            finalBytes
        } catch (e: Exception) {
            Log.e("PhotoRenderer", "Error rendering edited photo: ${e.message}", e)
            null
        }
    }

    internal fun createAdjustedColorMatrix(
        adj: PhotoAdjustment,
        filter: PhotoFilterType
    ): ColorMatrix {
        val matrix = ColorMatrix()
        matrix.setSaturation(adj.saturation)

        val scale = adj.contrast
        val translate = (-0.5f * scale + 0.5f) * 255f + adj.brightness
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, translate,
                0f, scale, 0f, 0f, translate,
                0f, 0f, scale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        matrix.postConcat(contrastMatrix)

        when (filter) {
            PhotoFilterType.NORMAL -> Unit
            PhotoFilterType.BLACK_AND_WHITE -> {
                val bw = ColorMatrix()
                bw.setSaturation(0f)
                matrix.postConcat(bw)
            }
            PhotoFilterType.WARM -> {
                val warmMatrix = ColorMatrix(
                    floatArrayOf(
                        1.2f, 0f, 0f, 0f, 20f,
                        0f, 1.1f, 0f, 0f, 10f,
                        0f, 0f, 0.85f, 0f, -10f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                matrix.postConcat(warmMatrix)
            }
            PhotoFilterType.COLD -> {
                val coldMatrix = ColorMatrix(
                    floatArrayOf(
                        0.85f, 0f, 0f, 0f, -15f,
                        0f, 1.05f, 0f, 0f, 5f,
                        0f, 0f, 1.25f, 0f, 25f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                matrix.postConcat(coldMatrix)
            }
        }
        return matrix
    }
}
