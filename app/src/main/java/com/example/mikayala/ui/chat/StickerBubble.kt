package com.example.mikayala.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.mikayala.data.model.MessageEntity
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.mediaRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

private val seenAnimatedStickers = mutableSetOf<String>()

/**
 * Affichage sans bulle d'un sticker (150 dp) :
 * - Modèle intégré de l'appli (hors ligne)
 * - Sticker photo WebP distant ou local
 * - Texte de secours si le modèle n'est pas reconnu
 */
@Composable
fun StickerMessageItem(
    message: MessageEntity,
    isSender: Boolean,
    timeFormatted: String,
    metaContent: @Composable () -> Unit,
    onSavedToMyStickers: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MikayalaColors

    val (stickerId, fallbackText) = remember(message.content) { decodeSticker(message.content) }
    val builtIn = remember(stickerId) { StickerCatalog.findById(stickerId) }
    val isPhotoSticker = stickerId == "photo" || !message.mediaUrl.isNullOrBlank() || !message.storagePath.isNullOrBlank()

    val isLowEnd = remember(context) { com.example.mikayala.util.DeviceProfile.isLowEnd(context) }

    // Petit rebond à la première apparition seulement (léger / instantané sur Android Go)
    val scale = remember(message.id, isLowEnd) {
        if (!isLowEnd && seenAnimatedStickers.add(message.id)) Animatable(0.72f) else Animatable(1f)
    }
    LaunchedEffect(message.id) {
        if (scale.value < 1f) {
            scale.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium))
        }
    }

    var showSaveDialog by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
        horizontalAlignment = if (isSender) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(150.dp)
                .then(
                    if (!isSender && isPhotoSticker) {
                        Modifier.clickable { showSaveDialog = true }
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                isPhotoSticker && (!message.mediaUrl.isNullOrBlank() || !message.storagePath.isNullOrBlank()) -> {
                    val req = remember(message.mediaUrl, message.storagePath) {
                        mediaRequest(context, message.mediaUrl, message.storagePath, animated = true)
                    }
                    AsyncImage(
                        model = req,
                        contentDescription = "Sticker",
                        contentScale = ContentScale.Fit,
                        onSuccess = { state ->
                            (state.result.drawable as? android.graphics.drawable.Animatable)?.start()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                builtIn != null -> {
                    StickerCardVisual(
                        sticker = builtIn,
                        compact = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = c.surfaceElevated,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = fallbackText.ifBlank { "Sticker" },
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // Petite pilule heure et coches
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.Black.copy(alpha = 0.42f),
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                metaContent()
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { if (!saving) showSaveDialog = false },
            title = { Text("Sticker reçu") },
            text = { Text("Voulez-vous ajouter ce sticker à « Mes stickers » ?") },
            confirmButton = {
                Button(
                    enabled = !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            val saved = withContext(Dispatchers.IO) {
                                val src = message.mediaUrl.orEmpty()
                                if (src.startsWith("http://") || src.startsWith("https://")) {
                                    val tmp = File(context.cacheDir, "tmp_stk_${System.currentTimeMillis()}.webp")
                                    runCatching {
                                        URL(src).openStream().use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                                        val dest = StickerCatalog.saveReceivedStickerFile(context, tmp)
                                        tmp.delete()
                                        dest
                                    }.getOrNull()
                                } else if (src.isNotBlank()) {
                                    StickerCatalog.saveReceivedStickerFile(context, File(src.removePrefix("file://")))
                                } else null
                            }
                            saving = false
                            showSaveDialog = false
                            if (saved != null) onSavedToMyStickers()
                        }
                    }
                ) { Text(if (saving) "Ajout…" else "Ajouter à mes stickers") }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { showSaveDialog = false }) { Text("Fermer") }
            }
        )
    }
}
