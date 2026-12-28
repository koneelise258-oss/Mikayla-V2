package com.example.mikayala.util

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Cache local des fichiers vocaux et de leurs ondes sonores réelles (44 barres).
 * - Audio : cacheDir/voices/<safeId>.m4a
 * - Ondes : cacheDir/voices/<safeId>.bars
 */
object VoiceFiles {
    private const val TAG = "VoiceFiles"
    private const val DIR = "voices"

    private fun safeKey(id: String): String =
        id.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "voice" }

    fun voicesDir(context: Context): File =
        File(context.cacheDir, DIR).apply { mkdirs() }

    fun cachedAudioFile(context: Context, messageId: String): File =
        File(voicesDir(context), "${safeKey(messageId)}.m4a")

    fun cachedBarsFile(context: Context, messageId: String): File =
        File(voicesDir(context), "${safeKey(messageId)}.bars")

    /**
     * Retourne le fichier audio local lisible pour [messageId].
     * Si [urlOrPath] est un fichier local existant, il est renvoyé tel quel.
     * Sinon, télécharge depuis l'URL signée vers cacheDir/voices/<id>.m4a.
     */
    suspend fun ensureLocalFile(
        context: Context,
        messageId: String,
        urlOrPath: String?
    ): File? = withContext(Dispatchers.IO) {
        val raw = urlOrPath?.trim().orEmpty()
        if (raw.isNotEmpty() && !raw.startsWith("http://") && !raw.startsWith("https://")) {
            val local = File(raw.removePrefix("file://"))
            if (local.exists() && local.length() > 0L) return@withContext local
        }

        val cached = cachedAudioFile(context, messageId)
        if (cached.exists() && cached.length() > 0L) return@withContext cached

        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            val tmp = File(voicesDir(context), "${safeKey(messageId)}.tmp")
            var conn: HttpURLConnection? = null
            return@withContext try {
                conn = (URL(raw).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 45_000
                    connect()
                }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    }
                    if (tmp.exists() && tmp.length() > 0L) {
                        if (cached.exists()) cached.delete()
                        if (!tmp.renameTo(cached)) {
                            tmp.copyTo(cached, overwrite = true)
                            tmp.delete()
                        }
                        cached
                    } else {
                        tmp.delete()
                        null
                    }
                } else {
                    Log.w(TAG, "Téléchargement vocal refusé (${conn.responseCode})")
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "Téléchargement vocal échoué : ${e.message}")
                runCatching { tmp.delete() }
                null
            } finally {
                conn?.disconnect()
            }
        }
        null
    }

    /** Lit les ondes depuis le cache disque ou les extrait du fichier audio puis les met en cache. */
    suspend fun loadOrExtractBars(
        context: Context,
        messageId: String,
        audioFile: File,
        barsCount: Int = 44
    ): List<Float> = withContext(Dispatchers.IO) {
        val barsFile = cachedBarsFile(context, messageId)
        if (barsFile.exists() && barsFile.length() > 0L) {
            val parsed = runCatching {
                barsFile.readText().trim().split(',')
                    .mapNotNull { it.toFloatOrNull()?.coerceIn(0.08f, 1f) }
            }.getOrNull()
            if (!parsed.isNullOrEmpty() && parsed.size == barsCount) {
                return@withContext parsed
            }
        }
        val extracted = VoiceWaveform.extract(audioFile, barsCount)
        if (extracted.isNotEmpty()) {
            runCatching {
                barsFile.writeText(extracted.joinToString(",") { "%.3f".format(java.util.Locale.US, it) })
            }
        }
        extracted
    }
}
