package com.example.mikayala.ui.media.video

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.mikayala.ui.media.SendQuality
import com.example.mikayala.ui.media.crop.CropResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@androidx.annotation.OptIn(UnstableApi::class)
object VideoTranscoder {
    const val MAX_BYTES = 47L * 1024 * 1024 // marge sous 50 Mo
    const val SERVER_LIMIT_BYTES = 50L * 1024 * 1024

    fun bitrateFor(q: SendQuality, durationMs: Long): Int {
        val seconds = (durationMs / 1000.0).coerceAtLeast(1.0)
        return minOf(q.videoBitrate.toDouble(), MAX_BYTES * 8 / seconds - 160_000).toInt()
    }

    fun estimatedSizeMb(q: SendQuality, durationMs: Long, muted: Boolean): Int {
        val seconds = (durationMs / 1000.0).coerceAtLeast(1.0)
        val audioBitrate = if (muted) 0.0 else 128_000.0
        val vBitrate = bitrateFor(q, durationMs).coerceAtLeast(300_000).toDouble()
        val bytes = ((vBitrate + audioBitrate) * seconds) / 8.0
        return (bytes / (1024.0 * 1024.0)).toInt().coerceAtLeast(1)
    }

    fun isIdentityCrop(crop: CropResult?): Boolean {
        if (crop == null) return true
        if (crop.quarterTurns % 4 != 0 || crop.mirrored) return false
        return crop.rect.left <= 0.002f &&
            crop.rect.top <= 0.002f &&
            crop.rect.right >= 0.998f &&
            crop.rect.bottom >= 0.998f
    }

    /** width et height : taille affichée de la vidéo d'origine (rotation du téléphone déjà prise en compte). */
    suspend fun export(
        context: Context,
        input: Uri,
        startMs: Long,
        endMs: Long,
        mute: Boolean,
        crop: CropResult?,
        width: Int,
        height: Int,
        quality: SendQuality,
        onProgress: (Int) -> Unit
    ): File? = withContext(Dispatchers.Main) {
        val safeDuration = (endMs - startMs).coerceAtLeast(250L)
        val bitrate = bitrateFor(quality, safeDuration)
        if (bitrate < 300_000) return@withContext null // trop longue pour 50 Mo : demander de couper

        val out = File(context.cacheDir, "video_${UUID.randomUUID()}.mp4")
        val turns = (crop?.quarterTurns ?: 0) % 4
        val r = crop?.rect ?: Rect(0f, 0f, 1f, 1f)
        val safeW = width.coerceAtLeast(16)
        val safeH = height.coerceAtLeast(16)
        val rw = (if (turns % 2 == 0) safeW else safeH) * r.width
        val rh = (if (turns % 2 == 0) safeH else safeW) * r.height
        val effects = mutableListOf<Effect>()
        // Media3 tourne dans le sens inverse des aiguilles d'une montre
        if (turns != 0) {
            effects += ScaleAndRotateTransformation.Builder()
                .setRotationDegrees((360 - 90 * turns).toFloat())
                .build()
        }
        if (r.left > 0.002f || r.top > 0.002f || r.right < 0.998f || r.bottom < 0.998f) {
            effects += Crop(r.left * 2 - 1, r.right * 2 - 1, 1 - r.bottom * 2, 1 - r.top * 2)
        }
        val short = minOf(rw, rh).coerceAtLeast(2f)
        val scale = minOf(1f, quality.shortSide / short)
        effects += Presentation.createForHeight(((rh * scale).toInt() / 2 * 2).coerceAtLeast(2))

        val item = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(input)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs)
                        .setEndPositionMs(endMs)
                        .build()
                )
                .build()
        )
            .setRemoveAudio(mute)
            .setEffects(Effects(emptyList(), effects))
            .build()

        val result = CompletableDeferred<Boolean>()
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(bitrate).build()
                    )
                    .build()
            )
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    result.complete(true)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    Log.e("VideoTranscoder", "Export : ${exportException.errorCodeName}", exportException)
                    result.complete(false)
                }
            })
            .build()

        var ok = false
        try {
            transformer.start(item, out.absolutePath)
            val holder = ProgressHolder()
            while (!result.isCompleted) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(holder.progress.coerceIn(0, 100))
                }
                delay(200)
            }
            ok = result.await() && out.exists() && out.length() in 1..SERVER_LIMIT_BYTES
        } finally {
            if (!result.isCompleted) transformer.cancel()
            if (!ok) out.delete()
        }
        if (ok) out else null
    }
}
