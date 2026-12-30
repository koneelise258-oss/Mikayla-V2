package com.example.mikayala.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.ImageDecode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StickerDef(
    val id: String,
    val emoji: String,
    val text: String,
    val category: String,
    val colors: List<Color>
)

fun encodeSticker(s: StickerDef): String = "${s.id}|${s.emoji} ${s.text}".trim()

/** Retourne (identifiant, texte de secours). */
fun decodeSticker(content: String): Pair<String, String> {
    val i = content.indexOf('|')
    return if (i <= 0) "" to content else content.substring(0, i) to content.substring(i + 1)
}

/** Efface le dernier caractère visible avant le curseur (un émoji composé compte pour un). */
fun TextFieldValue.backspace(): TextFieldValue {
    if (!selection.collapsed) {
        return TextFieldValue(text.removeRange(selection.min, selection.max), TextRange(selection.min))
    }
    val end = selection.start.coerceIn(0, text.length)
    if (end == 0) return this
    var start = end
    // Recule sur les modificateurs (sélecteur de variation, tons de peau, accents, balises)
    // puis sur le point de code principal, et continue tant qu'un ZWJ (\u200D) lie un autre émoji.
    while (start > 0) {
        while (start > 0) {
            val cp = Character.codePointBefore(text, start)
            val isTrailingModifier = cp == 0xFE0F || cp == 0xFE0E || cp == 0x20E3 ||
                cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F ||
                Character.getType(cp).let {
                    it == Character.NON_SPACING_MARK.toInt() ||
                        it == Character.COMBINING_SPACING_MARK.toInt() ||
                        it == Character.ENCLOSING_MARK.toInt()
                }
            if (!isTrailingModifier) break
            start -= Character.charCount(cp)
        }
        if (start > 0) {
            val baseCp = Character.codePointBefore(text, start)
            start -= Character.charCount(baseCp)
            // Drapeau (paire d'indicateurs régionaux)
            if (baseCp in 0x1F1E6..0x1F1FF && start > 0) {
                val prevCp = Character.codePointBefore(text, start)
                if (prevCp in 0x1F1E6..0x1F1FF) {
                    start -= Character.charCount(prevCp)
                }
            }
        }
        if (start > 0 && text[start - 1] == '\u200D') {
            start -= 1
            continue
        }
        break
    }
    return TextFieldValue(text.removeRange(start.coerceAtLeast(0), end), TextRange(start.coerceAtLeast(0)))
}

fun TextFieldValue.insert(s: String): TextFieldValue {
    val min = selection.min.coerceIn(0, text.length)
    val max = selection.max.coerceIn(min, text.length)
    return TextFieldValue(text.replaceRange(min, max, s), TextRange(min + s.length))
}

enum class StickerShape(val label: String) {
    ROUNDED("Carré arrondi"),
    CIRCLE("Cercle"),
    HEART("Cœur")
}

sealed interface RecentStickerEntry {
    data class BuiltIn(val def: StickerDef) : RecentStickerEntry
    data class CustomFile(val file: File) : RecentStickerEntry
}

object StickerCatalog {
    data class ImportResult(val added: Int, val duplicates: Int, val ignored: Int)

    val categories = listOf(
        "Récents", "Mes stickers", "Amour", "Tendresse", "Humour", "Bonjour/Nuit", "Réconciliation", "Fête"
    )

    val all: List<StickerDef> = listOf(
        // Amour (6)
        StickerDef("love_miss", "🥺", "Tu me manques", "Amour", listOf(Color(0xFF7C3AED), Color(0xFFEC4899))),
        StickerDef("love_kiss", "😘", "Bisou", "Amour", listOf(Color(0xFFDB2777), Color(0xFFF472B6))),
        StickerDef("love_forever", "♾️", "Toi & moi", "Amour", listOf(Color(0xFF6D28D9), Color(0xFF10B981))),
        StickerDef("love_heart", "❤️", "Je t'aime", "Amour", listOf(Color(0xFFE11D48), Color(0xFFF97316))),
        StickerDef("love_mine", "💍", "Mon amour", "Amour", listOf(Color(0xFF9333EA), Color(0xFFC084FC))),
        StickerDef("love_think", "💭", "Je pense à toi", "Amour", listOf(Color(0xFF4F46E5), Color(0xFFEC4899))),

        // Tendresse (6)
        StickerDef("tend_hug", "🤗", "Câlin ?", "Tendresse", listOf(Color(0xFF0EA5E9), Color(0xFF8B5CF6))),
        StickerDef("tend_proud", "🌟", "Fier de toi", "Tendresse", listOf(Color(0xFFF59E0B), Color(0xFFEF4444))),
        StickerDef("tend_here", "🫶", "Je suis là", "Tendresse", listOf(Color(0xFF059669), Color(0xFF34D399))),
        StickerDef("tend_thanks", "🙏", "Merci mon cœur", "Tendresse", listOf(Color(0xFF7C3AED), Color(0xFF2DD4BF))),
        StickerDef("tend_safe", "🏡", "Bien rentré ?", "Tendresse", listOf(Color(0xFF0284C7), Color(0xFF10B981))),
        StickerDef("tend_take_care", "🍵", "Prends soin de toi", "Tendresse", listOf(Color(0xFF16A34A), Color(0xFF84CC16))),

        // Humour (5)
        StickerDef("hum_pout", "😤", "Je boude", "Humour", listOf(Color(0xFFF97316), Color(0xFFE11D48))),
        StickerDef("hum_coming", "🏃", "J'arrive !", "Humour", listOf(Color(0xFF2563EB), Color(0xFF06B6D4))),
        StickerDef("hum_hungry", "🍕", "On mange quoi ?", "Humour", listOf(Color(0xFFEA580C), Color(0xFFFACC15))),
        StickerDef("hum_laugh", "😂", "JPP de toi", "Humour", listOf(Color(0xFF9333EA), Color(0xFFF59E0B))),
        StickerDef("hum_suspicious", "🤨", "Vraiment ?", "Humour", listOf(Color(0xFF475569), Color(0xFF6366F1))),

        // Bonjour / Bonne nuit (5)
        StickerDef("day_morning", "☀️", "Bonjour !", "Bonjour/Nuit", listOf(Color(0xFFF59E0B), Color(0xFFFB7185))),
        StickerDef("day_coffee", "☕", "Café ensemble ?", "Bonjour/Nuit", listOf(Color(0xFF78350F), Color(0xFFD97706))),
        StickerDef("day_night", "🌙", "Bonne nuit", "Bonjour/Nuit", listOf(Color(0xFF1E1B4B), Color(0xFF6D28D9))),
        StickerDef("day_sweet", "✨", "Fais de beaux rêves", "Bonjour/Nuit", listOf(Color(0xFF312E81), Color(0xFF0EA5E9))),
        StickerDef("day_evening", "🌇", "Belle soirée", "Bonjour/Nuit", listOf(Color(0xFF9D174D), Color(0xFFF59E0B))),

        // Réconciliation (5)
        StickerDef("rec_sorry", "🥺", "Pardon", "Réconciliation", listOf(Color(0xFF6366F1), Color(0xFF94A3B8))),
        StickerDef("rec_peace", "🕊️", "On fait la paix ?", "Réconciliation", listOf(Color(0xFF0D9488), Color(0xFF38BDF8))),
        StickerDef("rec_myfault", "🙋", "C'est ma faute", "Réconciliation", listOf(Color(0xFF7C3AED), Color(0xFFF43F5E))),
        StickerDef("rec_talk", "💬", "On s'appelle ?", "Réconciliation", listOf(Color(0xFF059669), Color(0xFF6366F1))),
        StickerDef("rec_big_hug", "💞", "Tout va bien", "Réconciliation", listOf(Color(0xFFEC4899), Color(0xFF8B5CF6))),

        // Fête (5)
        StickerDef("fest_bday", "🎂", "Joyeux anniv !", "Fête", listOf(Color(0xFFEC4899), Color(0xFFF59E0B))),
        StickerDef("fest_party", "🎉", "Bravo !", "Fête", listOf(Color(0xFF8B5CF6), Color(0xFF10B981))),
        StickerDef("fest_date", "🥂", "Ce soir c'est nous", "Fête", listOf(Color(0xFFBE185D), Color(0xFF7C3AED))),
        StickerDef("fest_month", "📅", "Joyeux mois !", "Fête", listOf(Color(0xFFE11D48), Color(0xFF9333EA))),
        StickerDef("fest_gift", "🎁", "Surprise !", "Fête", listOf(Color(0xFF0EA5E9), Color(0xFFEC4899)))
    )

    private val byId = all.associateBy { it.id }

    fun findById(id: String): StickerDef? = byId[id]

    fun stickersDir(context: Context): File = File(context.filesDir, "stickers").apply { mkdirs() }

    fun listMyStickers(context: Context): List<File> =
        stickersDir(context).listFiles { f -> f.isFile && f.extension.equals("webp", true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun getRecents(context: Context): List<String> {
        val raw = context.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)
            .getString("recent_stickers_v1", "") ?: ""
        return raw.split(',').filter { it.isNotBlank() && byId.containsKey(it) }.take(12)
    }

    fun recordRecent(context: Context, stickerId: String) {
        if (!byId.containsKey(stickerId)) return
        val prefs = context.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)
        val updated = (listOf(stickerId) + getRecents(context).filter { it != stickerId }).take(12)
        prefs.edit().putString("recent_stickers_v1", updated.joinToString(",")).apply()
        recordRecentOrderToken(context, "b:$stickerId")
    }

    /** Préférence séparée pour les stickers photo et WhatsApp (les fichiers supprimés sont ignorés). */
    fun getRecentPhotoStickers(context: Context): List<File> {
        val prefs = context.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("recent_photo_stickers_v1", "") ?: ""
        val valid = raw.split('\n').filter { it.isNotBlank() }.map { File(it) }
            .filter { it.exists() && it.length() > 0L }.take(24)
        return valid
    }

    fun recordRecentPhotoSticker(context: Context, file: File) {
        if (!file.exists()) return
        val path = file.absolutePath
        val prefs = context.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)
        val existing = getRecentPhotoStickers(context).map { it.absolutePath }.filter { it != path }
        val updated = (listOf(path) + existing).take(24)
        prefs.edit().putString("recent_photo_stickers_v1", updated.joinToString("\n")).apply()
        recordRecentOrderToken(context, "f:$path")
    }

    private fun recordRecentOrderToken(context: Context, token: String) {
        val prefs = context.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)
        val cur = (prefs.getString("recent_stickers_order_v1", "") ?: "")
            .split('\n').filter { it.isNotBlank() && it != token }
        prefs.edit().putString("recent_stickers_order_v1", (listOf(token) + cur).take(30).joinToString("\n")).apply()
    }

    fun getAllRecents(context: Context): List<RecentStickerEntry> {
        val prefs = context.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)
        val tokens = (prefs.getString("recent_stickers_order_v1", "") ?: "")
            .split('\n').filter { it.isNotBlank() }
        val entries = mutableListOf<RecentStickerEntry>()
        val seenTokens = HashSet<String>()
        for (t in tokens) {
            if (!seenTokens.add(t)) continue
            when {
                t.startsWith("b:") -> byId[t.removePrefix("b:")]?.let { entries += RecentStickerEntry.BuiltIn(it) }
                t.startsWith("f:") -> {
                    val f = File(t.removePrefix("f:"))
                    if (f.exists() && f.length() > 0L) entries += RecentStickerEntry.CustomFile(f)
                }
            }
        }
        // Fallback si des récents existaient avant recent_stickers_order_v1
        for (f in getRecentPhotoStickers(context)) {
            if (seenTokens.add("f:${f.absolutePath}")) entries += RecentStickerEntry.CustomFile(f)
        }
        for (id in getRecents(context)) {
            if (seenTokens.add("b:$id")) byId[id]?.let { entries += RecentStickerEntry.BuiltIn(it) }
        }
        return entries.take(30)
    }

    fun whatsAppStickersUri(): Uri {
        val docPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "primary:Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers"
        } else {
            // Android 8–10 : WhatsApp enregistre directement dans WhatsApp/Media/WhatsApp Stickers
            "primary:WhatsApp/Media/WhatsApp Stickers"
        }
        return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docPath)
    }

    fun whatsAppLegacyBusinessStickersUri(): Uri {
        val docPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Stickers"
        } else {
            "primary:WhatsApp Business/Media/WhatsApp Business Stickers"
        }
        return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docPath)
    }

    /** Sur Android 8–10, trouve directement les stickers WhatsApp locaux si l'accès stockage est déjà accordé. */
    fun findLegacyWhatsAppStickerFiles(context: Context): List<File> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return emptyList()
        val hasRead = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_EXTERNAL_STORAGE
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasRead) return emptyList()
        return runCatching {
            @Suppress("DEPRECATION")
            val root = android.os.Environment.getExternalStorageDirectory()
            val dirs = listOf(
                File(root, "WhatsApp/Media/WhatsApp Stickers"),
                File(root, "WhatsApp Business/Media/WhatsApp Business Stickers"),
                File(root, "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers"),
                File(root, "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Stickers")
            )
            dirs.filter { it.isDirectory }
                .flatMap { dir -> dir.listFiles()?.filter { it.isFile && it.name.endsWith(".webp", true) }.orEmpty() }
        }.getOrDefault(emptyList())
    }

    suspend fun importFolder(context: Context, tree: Uri, onProgress: (Int, Int) -> Unit): ImportResult =
        withContext(Dispatchers.IO) {
            val uris = mutableListOf<Uri>()
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            fun scan(parentDocId: String, depth: Int) {
                if (depth > 3) return
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
                runCatching {
                    context.contentResolver.query(children, projection, null, null, null)?.use { cur ->
                        while (cur.moveToNext()) {
                            val docId = cur.getString(0) ?: continue
                            val name = cur.getString(1).orEmpty()
                            val mime = cur.getString(2).orEmpty()
                            when {
                                mime == DocumentsContract.Document.MIME_TYPE_DIR -> {
                                    // Si l'utilisateur a choisi WhatsApp/ ou WhatsApp/Media/, descendre vers le dossier des stickers
                                    val useful = depth == 0 ||
                                        name.contains("WhatsApp", true) ||
                                        name.equals("Media", true) ||
                                        name.contains("Sticker", true)
                                    if (useful) scan(docId, depth + 1)
                                }
                                name.endsWith(".webp", true) -> {
                                    uris += DocumentsContract.buildDocumentUriUsingTree(tree, docId)
                                }
                            }
                        }
                    }
                }
            }
            scan(DocumentsContract.getTreeDocumentId(tree), 0)
            importUris(context, uris, onProgress)
        }

    suspend fun importUris(context: Context, uris: List<Uri>, onProgress: (Int, Int) -> Unit): ImportResult =
        withContext(Dispatchers.IO) {
            fun hash(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b)
                .joinToString("") { "%02x".format(it) }
            val known = listMyStickers(context).mapTo(HashSet()) { hash(it.readBytes()) }
            var added = 0
            var dup = 0
            var bad = 0
            val maxStickerBytes = 1_500_000
            uris.forEachIndexed { i, uri ->
                ensureActive()
                val bytes = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > maxStickerBytes) return@use null
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                }.getOrNull()
                val isWebp = bytes != null && bytes.size in 13..maxStickerBytes &&
                    String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
                if (!isWebp) {
                    bad++
                } else {
                    val h = hash(bytes!!)
                    if (!known.add(h)) {
                        dup++
                    } else {
                        File(stickersDir(context), "wa_${h.take(24)}.webp").writeBytes(bytes)
                        added++
                    }
                }
                if (i % 10 == 0 || i == uris.lastIndex) onProgress(i + 1, uris.size)
            }
            ImportResult(added, dup, bad)
        }

    /** Crée un sticker WebP transparent de 512x512 avec forme choisie et contour blanc. */
    suspend fun createPhotoSticker(context: Context, uri: Uri, shape: StickerShape): File? =
        withContext(Dispatchers.IO) {
            val decoded = ImageDecode.decodeOriented(context, uri, 768) ?: return@withContext null
            try {
                val outFile = renderMaskedStickerWebp(context, decoded, shape)
                outFile
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        }

    /** Enregistre un sticker photo déjà téléchargé dans "Mes stickers". */
    suspend fun saveReceivedStickerFile(context: Context, source: File): File? =
        withContext(Dispatchers.IO) {
            if (!source.exists() || source.length() == 0L) return@withContext null
            runCatching {
                val dest = File(stickersDir(context), "stk_${UUID.randomUUID()}.webp")
                source.copyTo(dest, overwrite = true)
                dest
            }.getOrNull()
        }

    private fun renderMaskedStickerWebp(context: Context, src: Bitmap, shape: StickerShape): File? {
        val size = 512
        val pad = 18f
        val inner = size - pad * 2f
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        val path = Path().apply {
            when (shape) {
                StickerShape.CIRCLE -> addOval(RectF(pad, pad, size - pad, size - pad), Path.Direction.CW)
                StickerShape.ROUNDED -> addRoundRect(RectF(pad, pad, size - pad, size - pad), 88f, 88f, Path.Direction.CW)
                StickerShape.HEART -> {
                    val cx = size / 2f
                    val cy = size / 2f + 16f
                    val s = inner * 0.92f
                    val top = cy - s * 0.22f
                    moveTo(cx, cy + s * 0.45f)
                    cubicTo(cx - s * 0.75f, cy - s * 0.02f, cx - s * 0.45f, cy - s * 0.62f, cx, top)
                    cubicTo(cx + s * 0.45f, cy - s * 0.62f, cx + s * 0.75f, cy - s * 0.02f, cx, cy + s * 0.45f)
                    close()
                }
            }
        }

        // Contour blanc
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.save()
        canvas.drawPath(path, borderPaint)
        canvas.restore()

        // Image recadrée au centre à l'intérieur du contour blanc
        val innerMatrix = Matrix()
        val insetRatio = 0.94f
        innerMatrix.setScale(insetRatio, insetRatio, size / 2f, size / 2f)
        val clipPath = Path(path).apply { transform(innerMatrix) }

        val maskBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(maskBmp)
        maskCanvas.drawPath(clipPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })

        val photoBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val photoCanvas = Canvas(photoBmp)
        val scale = maxOf(size.toFloat() / src.width, size.toFloat() / src.height)
        val dx = (size - src.width * scale) / 2f
        val dy = (size - src.height * scale) / 2f
        photoCanvas.drawBitmap(src, Matrix().apply {
            postScale(scale, scale)
            postTranslate(dx, dy)
        }, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        val maskedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        photoCanvas.drawBitmap(maskBmp, 0f, 0f, maskedPaint)
        canvas.drawBitmap(photoBmp, 0f, 0f, null)

        maskBmp.recycle()
        photoBmp.recycle()

        val outFile = File(stickersDir(context), "stk_${UUID.randomUUID()}.webp")
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        return try {
            FileOutputStream(outFile).use { fos -> output.compress(format, 88, fos) }
            outFile.takeIf { it.exists() && it.length() > 0L }
        } catch (_: Exception) {
            runCatching { outFile.delete() }
            null
        } finally {
            output.recycle()
        }
    }
}

@Composable
fun StickerCardVisual(
    sticker: StickerDef,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val radius = if (compact) 18.dp else 28.dp
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .background(Brush.linearGradient(sticker.colors))
            .padding(if (compact) 6.dp else 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            com.example.mikayala.ui.components.EmojiGlyph(
                emoji = sticker.emoji,
                size = if (compact) 32.dp else 56.dp
            )
            if (sticker.text.isNotBlank()) {
                Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
                Text(
                    text = sticker.text,
                    fontSize = if (compact) 11.sp else 14.sp,
                    lineHeight = if (compact) 13.sp else 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
    }
}

private fun formatImportSummary(res: StickerCatalog.ImportResult): String {
    val parts = mutableListOf<String>()
    parts += if (res.added <= 1) "${res.added} ajouté" else "${res.added} ajoutés"
    if (res.duplicates > 0) parts += "${res.duplicates} déjà présent" + if (res.duplicates > 1) "s" else ""
    if (res.ignored > 0) parts += "${res.ignored} ignoré" + if (res.ignored > 1) "s" else ""
    return parts.joinToString(", ")
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StickerPickerPanel(
    onSendBuiltInSticker: (StickerDef) -> Unit,
    onSendPhotoSticker: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MikayalaColors

    var selectedCategory by remember { mutableStateOf("Amour") }
    var myStickers by remember { mutableStateOf<List<File>>(emptyList()) }
    var recents by remember { mutableStateOf<List<RecentStickerEntry>>(emptyList()) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadKey) {
        val loadedFiles = withContext(Dispatchers.IO) { StickerCatalog.listMyStickers(context) }
        val loadedRecents = withContext(Dispatchers.IO) { StickerCatalog.getAllRecents(context) }
        myStickers = loadedFiles
        recents = loadedRecents
    }

    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var selectedShape by remember { mutableStateOf(StickerShape.ROUNDED) }
    var stickerToDelete by remember { mutableStateOf<File?>(null) }
    var creatingSticker by remember { mutableStateOf(false) }

    var showWhatsAppGuide by remember { mutableStateOf(false) }
    var showFallbackFilesDialog by remember { mutableStateOf(false) }
    var importJob by remember { mutableStateOf<Job?>(null) }
    var importProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var importSummary by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) pendingPhotoUri = uri
    }

    val docsFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importSummary = null
        importProgress = 0 to uris.size
        importJob = scope.launch {
            try {
                val res = StickerCatalog.importUris(context, uris) { done, total ->
                    importProgress = done to total
                }
                reloadKey++
                importSummary = formatImportSummary(res)
            } catch (_: CancellationException) {
                reloadKey++
                importSummary = "Import annulé"
            } finally {
                importProgress = null
                importJob = null
            }
        }
    }

    val whatsAppTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        importSummary = null
        importProgress = 0 to 1
        importJob = scope.launch {
            try {
                val res = StickerCatalog.importFolder(context, tree) { done, total ->
                    importProgress = done to total
                }
                reloadKey++
                if (res.added == 0 && res.duplicates == 0) {
                    showFallbackFilesDialog = true
                } else {
                    importSummary = formatImportSummary(res)
                }
            } catch (_: CancellationException) {
                reloadKey++
                importSummary = "Import annulé"
            } finally {
                importProgress = null
                importJob = null
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(c.surface)
    ) {
        // Catégories
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StickerCatalog.categories.forEach { cat ->
                val isSelected = selectedCategory == cat
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = c.accentSoft,
                        selectedLabelColor = c.accent,
                        containerColor = c.surfaceElevated,
                        labelColor = c.textSecondary
                    )
                )
            }
        }

        importProgress?.let { (done, total) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.surfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (total > 1) "Importation… $done / $total" else "Lecture du dossier…",
                        fontSize = 12.sp,
                        color = c.textPrimary
                    )
                    TextButton(onClick = { importJob?.cancel() }) {
                        Text("Annuler", fontSize = 12.sp, color = c.danger)
                    }
                }
                if (total > 1) {
                    LinearProgressIndicator(
                        progress = { (done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = c.accent
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = c.accent)
                }
            }
        }

        importSummary?.let { summary ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.accentSoft)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(summary, fontSize = 12.sp, color = c.accent, fontWeight = FontWeight.Medium)
                TextButton(onClick = { importSummary = null }) {
                    Text("OK", fontSize = 12.sp, color = c.accent)
                }
            }
        }

        when (selectedCategory) {
            "Mes stickers" -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 84.dp),
                    contentPadding = PaddingValues(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    item(key = "create_sticker_tile") {
                        Surface(
                            onClick = {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            shape = RoundedCornerShape(18.dp),
                            color = c.surfaceElevated,
                            border = BorderStroke(1.dp, c.accent.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .aspectRatio(1f)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Créer un sticker photo", tint = c.accent)
                                Text("Créer", fontSize = 11.sp, color = c.accent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    item(key = "import_whatsapp_tile") {
                        Surface(
                            onClick = { showWhatsAppGuide = true },
                            shape = RoundedCornerShape(18.dp),
                            color = c.surfaceElevated,
                            border = BorderStroke(1.dp, c.secondary.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .aspectRatio(1f)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.FileDownload, contentDescription = "Importer WhatsApp", tint = c.secondary)
                                Text(
                                    "Importer WhatsApp",
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    color = c.secondary,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    items(myStickers, key = { it.absolutePath }) { file ->
                        val req = remember(file.absolutePath) {
                            ImageRequest.Builder(context)
                                .data(file)
                                .crossfade(false)
                                .allowHardware(false)
                                .size(coil.size.Size.ORIGINAL)
                                .build()
                        }
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .combinedClickable(
                                    onClick = {
                                        StickerCatalog.recordRecentPhotoSticker(context, file)
                                        recents = StickerCatalog.getAllRecents(context)
                                        onSendPhotoSticker(file)
                                    },
                                    onLongClick = { stickerToDelete = file }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = req,
                                contentDescription = "Mon sticker",
                                contentScale = ContentScale.Fit,
                                onSuccess = { state ->
                                    (state.result.drawable as? android.graphics.drawable.Animatable)?.start()
                                },
                                modifier = Modifier.fillMaxSize().padding(4.dp)
                            )
                        }
                    }
                }
            }
            "Récents" -> {
                if (recents.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Vos stickers récents apparaîtront ici", fontSize = 12.sp, color = c.textMuted)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 84.dp),
                        contentPadding = PaddingValues(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(
                            recents,
                            key = {
                                when (it) {
                                    is RecentStickerEntry.BuiltIn -> "b:${it.def.id}"
                                    is RecentStickerEntry.CustomFile -> "f:${it.file.absolutePath}"
                                }
                            }
                        ) { entry ->
                            when (entry) {
                                is RecentStickerEntry.BuiltIn -> {
                                    val stk = entry.def
                                    StickerCardVisual(
                                        sticker = stk,
                                        compact = true,
                                        modifier = Modifier
                                            .aspectRatio(1f)
                                            .combinedClickable(onClick = {
                                                StickerCatalog.recordRecent(context, stk.id)
                                                recents = StickerCatalog.getAllRecents(context)
                                                onSendBuiltInSticker(stk)
                                            })
                                    )
                                }
                                is RecentStickerEntry.CustomFile -> {
                                    val file = entry.file
                                    val req = remember(file.absolutePath) {
                                        ImageRequest.Builder(context)
                                            .data(file)
                                            .crossfade(false)
                                            .allowHardware(false)
                                            .size(coil.size.Size.ORIGINAL)
                                            .build()
                                    }
                                    Box(
                                        modifier = Modifier
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .combinedClickable(
                                                onClick = {
                                                    StickerCatalog.recordRecentPhotoSticker(context, file)
                                                    recents = StickerCatalog.getAllRecents(context)
                                                    onSendPhotoSticker(file)
                                                },
                                                onLongClick = { stickerToDelete = file }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = req,
                                            contentDescription = "Sticker récent",
                                            contentScale = ContentScale.Fit,
                                            onSuccess = { state ->
                                                (state.result.drawable as? android.graphics.drawable.Animatable)?.start()
                                            },
                                            modifier = Modifier.fillMaxSize().padding(4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                val list = remember(selectedCategory) {
                    StickerCatalog.all.filter { it.category == selectedCategory }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 84.dp),
                    contentPadding = PaddingValues(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(list, key = { it.id }) { stk ->
                        StickerCardVisual(
                            sticker = stk,
                            compact = true,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .combinedClickable(onClick = {
                                    StickerCatalog.recordRecent(context, stk.id)
                                    recents = StickerCatalog.getAllRecents(context)
                                    onSendBuiltInSticker(stk)
                                })
                        )
                    }
                }
            }
        }
    }

    if (showWhatsAppGuide) {
        val isLegacyAndroid = Build.VERSION.SDK_INT < Build.VERSION_CODES.R
        AlertDialog(
            onDismissRequest = { showWhatsAppGuide = false },
            title = { Text("Importer depuis WhatsApp") },
            text = {
                Text(
                    if (isLegacyAndroid) {
                        "Sur Android 8 à 10, tes stickers sont dans le dossier WhatsApp > Media > WhatsApp Stickers (directement à la racine de ton téléphone).\n\nTu peux choisir ce dossier (ou le dossier WhatsApp) ou sélectionner directement tes fichiers WebP."
                    } else {
                        "Appuie sur \"Ouvrir le dossier\" puis valide \"Utiliser ce dossier\" (Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers). Tu peux aussi choisir directement des fichiers WebP."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    showWhatsAppGuide = false
                    val directFiles = if (isLegacyAndroid) StickerCatalog.findLegacyWhatsAppStickerFiles(context) else emptyList()
                    if (directFiles.isNotEmpty()) {
                        importSummary = null
                        importProgress = 0 to directFiles.size
                        importJob = scope.launch {
                            try {
                                val res = StickerCatalog.importUris(context, directFiles.map { Uri.fromFile(it) }) { done, total ->
                                    importProgress = done to total
                                }
                                reloadKey++
                                importSummary = formatImportSummary(res)
                            } catch (_: CancellationException) {
                                reloadKey++
                                importSummary = "Import annulé"
                            } finally {
                                importProgress = null
                                importJob = null
                            }
                        }
                    } else {
                        runCatching { whatsAppTreeLauncher.launch(StickerCatalog.whatsAppStickersUri()) }
                            .onFailure {
                                runCatching { whatsAppTreeLauncher.launch(null) }
                                    .onFailure { showFallbackFilesDialog = true }
                            }
                    }
                }) { Text(if (isLegacyAndroid) "Importer" else "Ouvrir le dossier") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        showWhatsAppGuide = false
                        docsFallbackLauncher.launch(arrayOf("image/webp"))
                    }) { Text("Fichiers") }
                    TextButton(onClick = { showWhatsAppGuide = false }) { Text("Annuler") }
                }
            }
        )
    }

    if (showFallbackFilesDialog) {
        AlertDialog(
            onDismissRequest = { showFallbackFilesDialog = false },
            title = { Text("Aucun sticker trouvé ici") },
            text = { Text("Ce dossier est vide ou inaccessible. Tu peux sélectionner directement tes fichiers WebP.") },
            confirmButton = {
                Button(onClick = {
                    showFallbackFilesDialog = false
                    docsFallbackLauncher.launch(arrayOf("image/webp"))
                }) { Text("Choisir des fichiers") }
            },
            dismissButton = {
                TextButton(onClick = { showFallbackFilesDialog = false }) { Text("Annuler") }
            }
        )
    }

    pendingPhotoUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { if (!creatingSticker) pendingPhotoUri = null },
            title = { Text("Créer un sticker") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AsyncImage(
                        model = uri,
                        contentDescription = "Aperçu du sticker",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(120.dp)
                            .clip(
                                when (selectedShape) {
                                    StickerShape.CIRCLE -> CircleShape
                                    StickerShape.HEART -> RoundedCornerShape(38.dp)
                                    StickerShape.ROUNDED -> RoundedCornerShape(24.dp)
                                }
                            )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StickerShape.entries.forEach { s ->
                            FilterChip(
                                selected = selectedShape == s,
                                onClick = { selectedShape = s },
                                label = { Text(s.label, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !creatingSticker,
                    onClick = {
                        creatingSticker = true
                        scope.launch {
                            val file = StickerCatalog.createPhotoSticker(context, uri, selectedShape)
                            creatingSticker = false
                            pendingPhotoUri = null
                            if (file != null) {
                                StickerCatalog.recordRecentPhotoSticker(context, file)
                                reloadKey++
                                onSendPhotoSticker(file)
                            }
                        }
                    }
                ) { Text(if (creatingSticker) "Création…" else "Envoyer") }
            },
            dismissButton = {
                TextButton(enabled = !creatingSticker, onClick = { pendingPhotoUri = null }) {
                    Text("Annuler")
                }
            }
        )
    }

    stickerToDelete?.let { file ->
        AlertDialog(
            onDismissRequest = { stickerToDelete = null },
            title = { Text("Supprimer ce sticker ?") },
            text = { Text("Il sera retiré de « Mes stickers » sur ce téléphone.") },
            confirmButton = {
                Button(onClick = {
                    runCatching { file.delete() }
                    reloadKey++
                    stickerToDelete = null
                }) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { stickerToDelete = null }) { Text("Annuler") }
            }
        )
    }
}

