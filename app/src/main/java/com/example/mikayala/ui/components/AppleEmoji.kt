package com.example.mikayala.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import java.util.Locale

object AppleEmoji {
    data class Part(val text: String, val file: String?)

    private const val DIR = "emoji/apple"
    @Volatile private var index: Map<String, String> = emptyMap()
    @Volatile private var maxLen = 1
    private val cache = LruCache<String, ImageBitmap>(250)

    /** À appeler dans MikayalaApplication.onCreate. Sans images, tout reste en Noto. */
    fun init(context: Context) {
        runCatching {
            cache.resize(com.example.mikayala.util.DeviceProfile.current(context).appleEmojiCacheSize)
        }
        val map = try {
            context.assets.open("$DIR/index.txt").bufferedReader().useLines { lines ->
                lines.map { it.trim() }.filter { it.isNotEmpty() }
                    .associateBy { f -> f.split('-').filter { it != "fe0f" }.joinToString("-") }
            }
        } catch (_: Exception) {
            emptyMap()
        }
        maxLen = map.keys.maxOfOrNull { k -> k.count { it == '-' } + 1 } ?: 1
        index = map
    }

    /** Découpe un texte. La somme des « text » redonne exactement le texte d'origine. */
    fun split(text: String): List<Part> {
        val idx = index
        if (idx.isEmpty() || text.none { it.code >= 0x203C || it.code == 0xA9 || it.code == 0xAE }) {
            return listOf(Part(text, null))
        }
        val out = ArrayList<Part>()
        val plain = StringBuilder()
        var i = 0
        while (i < text.length) {
            val first = text.codePointAt(i)
            var bestEnd = -1
            var bestFile: String? = null
            if (first != 0xFE0F) {
                val key = StringBuilder()
                var n = 0
                var j = i
                while (j < text.length && n < maxLen) {
                    val cp = text.codePointAt(j)
                    j += Character.charCount(cp)
                    if (cp != 0xFE0F) {
                        if (n > 0) key.append('-')
                        key.append(String.format(Locale.US, "%04x", cp))
                        n++
                    }
                    val file = idx[key.toString()] ?: continue
                    val end = if (j < text.length && text[j] == '\uFE0F') j + 1 else j
                    // ©, ™, ↔… restent du texte, sauf si l'emoji est demandé explicitement
                    if (n == 1 && first < 0x231A && text.indexOf('\uFE0F', i).let { it < 0 || it >= end }) continue
                    bestEnd = end
                    bestFile = file
                }
            }
            if (bestFile != null) {
                if (plain.isNotEmpty()) {
                    out += Part(plain.toString(), null)
                    plain.setLength(0)
                }
                out += Part(text.substring(i, bestEnd), bestFile)
                i = bestEnd
            } else {
                plain.appendCodePoint(first)
                i += Character.charCount(first)
            }
        }
        if (plain.isNotEmpty()) out += Part(plain.toString(), null)
        return out
    }

    fun fileFor(emoji: String): String? = split(emoji).singleOrNull()?.file

    fun bitmap(context: Context, file: String): ImageBitmap? = cache.get(file) ?: try {
        context.assets.open("$DIR/$file.webp").use { BitmapFactory.decodeStream(it) }
            ?.asImageBitmap()?.also { cache.put(file, it) }
    } catch (_: Exception) {
        null
    }

    fun androidBitmapForEmoji(context: Context, emoji: String): android.graphics.Bitmap? =
        fileFor(emoji)?.let { bitmap(context, it)?.asAndroidBitmap() }
}

/** Ajoute du texte en remplaçant les emojis. Les positions (liens, recherche) ne changent pas. */
fun AnnotatedString.Builder.appendWithAppleEmoji(text: String) {
    AppleEmoji.split(text).forEach { p ->
        if (p.file == null) append(p.text) else appendInlineContent(p.file, p.text)
    }
}

@Composable
fun rememberAppleInline(text: String): Map<String, InlineTextContent> {
    val context = LocalContext.current
    return remember(text) {
        AppleEmoji.split(text).mapNotNull { it.file }.distinct().associateWith { file ->
            InlineTextContent(Placeholder(1.22.em, 1.22.em, PlaceholderVerticalAlign.TextCenter)) {
                AppleEmoji.bitmap(context, file)?.let {
                    Image(it, contentDescription = null, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

/** Un emoji seul : sélecteur, réactions. */
@Composable
fun EmojiGlyph(emoji: String, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bmp = remember(emoji) { AppleEmoji.fileFor(emoji)?.let { AppleEmoji.bitmap(context, it) } }
    if (bmp != null) {
        Image(bmp, contentDescription = emoji, modifier = modifier.size(size))
    } else {
        Text(emoji, fontSize = with(LocalDensity.current) { size.toSp() }, modifier = modifier)
    }
}
