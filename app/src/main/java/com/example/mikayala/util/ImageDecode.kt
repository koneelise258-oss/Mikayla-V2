package com.example.mikayala.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import coil.request.ImageRequest
import java.io.ByteArrayOutputStream

/** Helpers de décodage orienté, miniatures vidéo et cache Coil stable. */
object ImageDecode {
    /** Décode une photo déjà réduite et dans le bon sens. À appeler hors du fil principal. */
    fun decodeOriented(context: Context, uri: Uri, maxSide: Int): Bitmap? {
        return try {
            val cr = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (longest <= 0) return null
            var sample = 1
            while (longest / (sample * 2) >= maxSide) sample *= 2
            val raw = cr.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val exif = runCatching {
                cr.openInputStream(uri)?.use { ExifInterface(it) }
            }.getOrNull() ?: return raw
            if (exif.rotationDegrees == 0 && !exif.isFlipped) return raw
            val m = Matrix().apply {
                if (exif.isFlipped) postScale(-1f, 1f)
                postRotate(exif.rotationDegrees.toFloat())
            }
            val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
            if (out !== raw) raw.recycle()
            out
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    /** Première image d'une vidéo, en WebP de 640 px maximum. */
    fun videoThumbnail(context: Context, uri: Uri): ByteArray? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            extractThumbnailBytes(r)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    /** Première image d'un fichier vidéo local, en WebP de 640 px maximum. */
    fun videoThumbnailFromFile(path: String): ByteArray? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            extractThumbnailBytes(r)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private fun extractThumbnailBytes(r: MediaMetadataRetriever): ByteArray? {
        val frame = r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
        val longest = maxOf(frame.width, frame.height).coerceAtLeast(1)
        val k = 640f / longest
        val small = if (k < 1f) {
            Bitmap.createScaledBitmap(
                frame,
                (frame.width * k).toInt().coerceAtLeast(1),
                (frame.height * k).toInt().coerceAtLeast(1),
                true
            )
        } else {
            frame
        }
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        val bytes = ByteArrayOutputStream().also { small.compress(format, 75, it) }.toByteArray()
        if (small !== frame) small.recycle()
        frame.recycle()
        return bytes.takeIf { it.isNotEmpty() }
    }

    /** Chemin privé de la miniature vidéo : <coupleId>/photos/<messageId>.webp */
    fun videoThumbnailPath(coupleId: String, messageId: String): String =
        "$coupleId/photos/$messageId.webp"
}

/** Requête Coil avec clé mémoire et disque stable basée sur storagePath. */
fun mediaRequest(
    context: Context,
    url: String?,
    storagePath: String? = null,
    animated: Boolean = false
): ImageRequest =
    ImageRequest.Builder(context).data(url).apply {
        if (!storagePath.isNullOrBlank()) {
            memoryCacheKey(storagePath)
            diskCacheKey(storagePath)
        }
        if (animated) {
            crossfade(false)
            allowHardware(false)
            size(coil.size.Size.ORIGINAL)
        }
    }.build()
