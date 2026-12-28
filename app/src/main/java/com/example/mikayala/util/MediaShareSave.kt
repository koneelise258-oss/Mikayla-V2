package com.example.mikayala.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Utilitaires réels de partage (FileProvider) et d'enregistrement (MediaStore / album Mikayla). */
object MediaShareSave {
    private const val SHARE_DIR = "shared_media"
    private const val MAX_SHARED_AGE_MS = 24L * 60 * 60 * 1000

    private fun openMediaInputStream(urlOrPath: String): Pair<InputStream, HttpURLConnection?>? {
        if (urlOrPath.isBlank()) return null
        return if (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")) {
            val conn = (URL(urlOrPath).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                connect()
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream to conn
            } else {
                conn.disconnect()
                null
            }
        } else {
            val file = File(urlOrPath.removePrefix("file://"))
            if (file.exists() && file.length() > 0L) file.inputStream() to null else null
        }
    }

    private fun extensionFor(type: String, storagePath: String?, urlOrPath: String): String {
        val candidate = (storagePath ?: urlOrPath).substringBefore('?').substringAfterLast('.', "")
        if (candidate.length in 2..5 && candidate.all { it.isLetterOrDigit() }) {
            return candidate.lowercase()
        }
        return when (type) {
            "video" -> "mp4"
            "audio", "voice" -> "m4a"
            "image", "photo" -> "webp"
            else -> "bin"
        }
    }

    private fun mimeTypeFor(type: String, ext: String): String = when {
        type == "video" || ext == "mp4" || ext == "mov" -> "video/mp4"
        type == "audio" || type == "voice" || ext == "m4a" -> "audio/mp4"
        ext == "jpg" || ext == "jpeg" -> "image/jpeg"
        ext == "png" -> "image/png"
        ext == "webp" -> "image/webp"
        ext == "pdf" -> "application/pdf"
        type == "image" || type == "photo" -> "image/*"
        else -> "application/octet-stream"
    }

    /** Copie ou télécharge un média dans cacheDir/shared_media/ puis ouvre la feuille de partage système. */
    suspend fun shareMediaFile(
        context: Context,
        urlOrPath: String,
        type: String,
        storagePath: String? = null,
        baseName: String = "mikayla_media"
    ): Boolean {
        val prepared: Pair<File, String> = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
            // Nettoyage opportuniste des anciens fichiers de partage
            val cutoff = System.currentTimeMillis() - MAX_SHARED_AGE_MS
            dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }

            val ext = extensionFor(type, storagePath, urlOrPath)
            val safeName = baseName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40).ifBlank { "mikayla_media" }
            val outFile = File(dir, "${safeName}_${System.currentTimeMillis()}.$ext")
            val opened = openMediaInputStream(urlOrPath) ?: return@withContext null
            try {
                opened.first.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
            } finally {
                opened.second?.disconnect()
            }
            if (!outFile.exists() || outFile.length() == 0L) {
                outFile.delete()
                return@withContext null
            }
            outFile to mimeTypeFor(type, ext)
        } ?: return false

        return withContext(Dispatchers.Main) {
            try {
                val authority = "${context.packageName}.fileprovider"
                val contentUri = FileProvider.getUriForFile(context, authority, prepared.first)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    this.type = prepared.second
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(shareIntent, "Partager").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    /** Enregistre une photo ou vidéo dans la galerie système (album "Mikayla"). */
    suspend fun saveMediaToGallery(
        context: Context,
        urlOrPath: String,
        type: String,
        storagePath: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val isVideo = type == "video"
        val ext = extensionFor(type, storagePath, urlOrPath)
        val mime = mimeTypeFor(type, ext)
        val displayName = "Mikayla_${System.currentTimeMillis()}.$ext"
        val resolver = context.contentResolver

        val collection = if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val baseDir = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/Mikayla")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val targetUri = resolver.insert(collection, values) ?: return@withContext false
        val opened = openMediaInputStream(urlOrPath)
        if (opened == null) {
            resolver.delete(targetUri, null, null)
            return@withContext false
        }
        try {
            resolver.openOutputStream(targetUri)?.use { out ->
                opened.first.use { input -> input.copyTo(out) }
            } ?: run {
                resolver.delete(targetUri, null, null)
                return@withContext false
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(targetUri, done, null, null)
            }
            true
        } catch (_: Exception) {
            runCatching { resolver.delete(targetUri, null, null) }
            false
        } finally {
            runCatching { opened.first.close() }
            opened.second?.disconnect()
        }
    }
}
