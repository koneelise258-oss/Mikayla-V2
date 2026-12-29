package com.example.mikayala.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.theme.SoftChatStyles
import com.example.mikayala.ui.components.ChatWallpaperImage
import com.example.mikayala.ui.components.ChatWallpaperPatternOverlay
import com.example.mikayala.util.ImageDecode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Écran plein écran « Fond d'écran » (accessible depuis le menu du chat ET Paramètres).
 * - Aperçu en direct avec vraies bulles (reçue, envoyée, vocale)
 * - Onglets : Love, Couleurs, Motifs, Ma photo
 * - Recadrage (zoom + déplacement), flou, assombrir, visibilité et bouton « Lisible »
 * - Enregistrement du fichier recadré dans filesDir/wallpapers/
 */
@Composable
fun WallpaperScreen(
    repository: MikayalaRepository,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = MikayalaColors
    val settings by repository.userSettings.collectAsStateWithLifecycle()

    var selectedTheme by remember { mutableStateOf(settings.chatTheme) }
    var selectedPattern by remember { mutableStateOf(settings.chatWallpaperPattern) }
    var selectedBubbleStyle by remember { mutableStateOf(settings.bubbleStyle) }
    var customUri by remember { mutableStateOf(settings.customWallpaperUri) }
    var blur by remember { mutableFloatStateOf(settings.wallpaperBlur.coerceIn(0f, 25f)) }
    var dim by remember { mutableFloatStateOf(settings.wallpaperDim.coerceIn(0f, 0.85f)) }
    var opacity by remember { mutableFloatStateOf(settings.wallpaperOpacity.coerceIn(0.25f, 1f)) }
    var photoScale by remember { mutableFloatStateOf(1f) }
    var photoOffsetX by remember { mutableFloatStateOf(0f) }
    var photoOffsetY by remember { mutableFloatStateOf(0f) }
    var pendingPickedUri by remember { mutableStateOf<Uri?>(null) }
    var saving by remember { mutableStateOf(false) }

    var activeTab by remember { mutableIntStateOf(if (settings.customWallpaperUri.isNotBlank()) 3 else 0) }
    val tabs = listOf("Love", "Couleurs", "Motifs", "Ma photo")

    val loveThemes = remember {
        listOf(
            "love_blush" to "Rosée d'amour",
            "love_sunset" to "Coucher rose",
            "love_starry" to "Nuit étoilée",
            "love_lavender" to "Lavande douce"
        )
    }
    val colorThemes = remember {
        listOf(
            "twilight" to "Violet nuit",
            "cyber_cyan" to "Émeraude brume",
            "sunset" to "Aurore violet-vert",
            "rose_gold" to "Prune velours",
            "matte_black" to "Noir profond"
        )
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingPickedUri = uri
            customUri = uri.toString()
            photoScale = 1f
            photoOffsetX = 0f
            photoOffsetY = 0f
            activeTab = 3
        }
    }

    BackHandler { onClose() }

    val incomingBubble = SoftChatStyles.bubble(selectedBubbleStyle, palette, isSender = false)
    val outgoingBubble = SoftChatStyles.bubble(selectedBubbleStyle, palette, isSender = true)
    val previewBrush = remember(selectedTheme, palette) { SoftChatStyles.wallpaper(selectedTheme, palette) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // En-tête
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Annuler", tint = palette.textPrimary)
                }
                Text("Fond d'écran", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
            }
            TextButton(
                onClick = {
                    selectedTheme = "twilight"
                    selectedPattern = "whatsapp_doodle"
                    customUri = ""
                    pendingPickedUri = null
                    blur = 0f
                    dim = 0.25f
                    opacity = 0.85f
                    photoScale = 1f
                    photoOffsetX = 0f
                    photoOffsetY = 0f
                },
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Par défaut", fontSize = 12.sp)
            }
        }

        // Aperçu réel en haut (zoom/pan actif sur l'onglet Ma photo)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(250.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, palette.borderStrong, RoundedCornerShape(24.dp))
                .background(previewBrush)
                .then(
                    if (customUri.isNotBlank() && activeTab == 3) {
                        Modifier.pointerInput(customUri) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                photoScale = (photoScale * zoom).coerceIn(1f, 3.5f)
                                val maxX = size.width * (photoScale - 1f) * 0.5f
                                val maxY = size.height * (photoScale - 1f) * 0.5f
                                photoOffsetX = (photoOffsetX + pan.x).coerceIn(-maxX, maxX)
                                photoOffsetY = (photoOffsetY + pan.y).coerceIn(-maxY, maxY)
                            }
                        }
                    } else Modifier
                )
        ) {
            if (customUri.isNotBlank()) {
                ChatWallpaperImage(
                    uri = customUri,
                    blur = blur,
                    alpha = opacity,
                    dim = dim,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = photoScale
                            scaleY = photoScale
                            translationX = photoOffsetX
                            translationY = photoOffsetY
                        }
                )
            }
            if (selectedPattern != "none") {
                ChatWallpaperPatternOverlay(
                    pattern = selectedPattern,
                    primaryColor = palette.accent,
                    secondaryColor = palette.secondary,
                    isDark = palette.isDark,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Vraies bulles d'aperçu : reçue, envoyée, vocale
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
            ) {
                Surface(
                    shape = RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp),
                    color = incomingBubble.background,
                    border = if (incomingBubble.outlined) BorderStroke(0.5.dp, palette.borderStrong) else null,
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Text(
                        "Coucou mon cœur 💜",
                        fontSize = 14.sp,
                        color = incomingBubble.text,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp))
                        .then(
                            if (outgoingBubble.brush != null) Modifier.background(outgoingBubble.brush)
                            else Modifier.background(outgoingBubble.background)
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("Tu me manques tellement ✨", fontSize = 14.sp, color = outgoingBubble.text)
                }

                Surface(
                    shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 18.dp),
                    color = incomingBubble.background,
                    border = if (incomingBubble.outlined) BorderStroke(0.5.dp, palette.borderStrong) else null,
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(28.dp).clip(CircleShape).background(palette.secondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf(8, 16, 22, 14, 24, 18, 10, 20, 12, 16, 9, 14).forEach { h ->
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(h.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(palette.secondary.copy(alpha = 0.7f))
                                )
                            }
                        }
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        TabRow(
            selectedTabIndex = activeTab,
            containerColor = palette.surface,
            contentColor = palette.accent
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = activeTab == idx,
                    onClick = { activeTab = idx },
                    text = { Text(label, fontSize = 12.sp, fontWeight = if (activeTab == idx) FontWeight.Bold else FontWeight.Medium) }
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTab) {
                0 -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(loveThemes, key = { it.first }) { (id, label) ->
                            ThemeThumbnailCard(
                                label = label,
                                selected = selectedTheme == id && customUri.isBlank(),
                                brush = SoftChatStyles.wallpaper(id, palette),
                                onClick = {
                                    selectedTheme = id
                                    customUri = ""
                                    pendingPickedUri = null
                                }
                            )
                        }
                    }
                }
                1 -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(colorThemes, key = { it.first }) { (id, label) ->
                            ThemeThumbnailCard(
                                label = label,
                                selected = selectedTheme == id && customUri.isBlank(),
                                brush = SoftChatStyles.wallpaper(id, palette),
                                onClick = {
                                    selectedTheme = id
                                    customUri = ""
                                    pendingPickedUri = null
                                }
                            )
                        }
                    }
                }
                2 -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(SoftChatStyles.PATTERNS, key = { it.first }) { (id, label) ->
                            val isSelected = selectedPattern == id
                            Surface(
                                onClick = { selectedPattern = id },
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(if (isSelected) 2.dp else 0.5.dp, if (isSelected) palette.accent else palette.border),
                                color = palette.surfaceElevated,
                                modifier = Modifier.aspectRatio(1.35f)
                            ) {
                                Box(Modifier.fillMaxSize().background(previewBrush)) {
                                    if (id != "none") {
                                        ChatWallpaperPatternOverlay(
                                            pattern = id,
                                            primaryColor = palette.accent,
                                            secondaryColor = palette.secondary,
                                            isDark = palette.isDark,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .background(Color.Black.copy(alpha = 0.45f))
                                            .padding(6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(label, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                                    }
                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).clip(CircleShape).background(palette.accent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (customUri.isBlank()) "Choisir une photo" else "Changer", fontSize = 13.sp)
                            }
                            if (customUri.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val autoDim = computeAutoDim(context, customUri)
                                            dim = autoDim
                                            Toast.makeText(context, "Assombrissement ajusté (${(autoDim * 100).roundToInt()} %)", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Lisible", fontSize = 13.sp)
                                }
                            }
                        }

                        if (customUri.isNotBlank()) {
                            Text("Pincez ou glissez l'aperçu pour cadrer la photo.", fontSize = 12.sp, color = palette.textMuted)
                            Text("Flou : ${blur.roundToInt()}", fontSize = 13.sp, color = palette.textPrimary)
                            Slider(
                                value = blur,
                                onValueChange = { blur = it },
                                valueRange = 0f..25f,
                                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                            )
                            Text("Assombrir : ${(dim * 100).roundToInt()} %", fontSize = 13.sp, color = palette.textPrimary)
                            Slider(
                                value = dim,
                                onValueChange = { dim = it },
                                valueRange = 0f..0.85f,
                                colors = SliderDefaults.colors(thumbColor = palette.secondary, activeTrackColor = palette.secondary)
                            )
                            Text("Visibilité : ${(opacity * 100).roundToInt()} %", fontSize = 13.sp, color = palette.textPrimary)
                            Slider(
                                value = opacity,
                                onValueChange = { opacity = it },
                                valueRange = 0.25f..1f
                            )
                            TextButton(
                                onClick = {
                                    customUri = ""
                                    pendingPickedUri = null
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Retirer la photo", color = palette.danger)
                            }
                        }
                    }
                }
            }
        }

        // Actions bas : Annuler / Appliquer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surface)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onClose,
                enabled = !saving,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f).height(50.dp)
            ) {
                Text("Annuler", color = palette.textPrimary)
            }
            Button(
                enabled = !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        val mustSave = customUri.isNotBlank() &&
                            (pendingPickedUri != null || photoScale != 1f || photoOffsetX != 0f || photoOffsetY != 0f)
                        val finalUri = if (mustSave) saveCroppedWallpaper(
                            context = context,
                            source = pendingPickedUri ?: Uri.parse(customUri.substringBefore('?')),
                            scale = photoScale,
                            offsetX = photoOffsetX,
                            offsetY = photoOffsetY
                        ) else customUri
                        if (finalUri == null) {
                            saving = false
                            Toast.makeText(context, "Photo illisible : choisissez-en une autre.", Toast.LENGTH_LONG).show()
                            return@launch
                        }
                        val finalTheme = when {
                            finalUri.isNotBlank() -> "custom_image"
                            selectedTheme == "custom_image" -> "twilight"
                            else -> selectedTheme
                        }
                        repository.updateUiSettings {
                            it.copy(
                                chatTheme = finalTheme,
                                chatWallpaperPattern = selectedPattern,
                                bubbleStyle = selectedBubbleStyle,
                                customWallpaperUri = finalUri,
                                wallpaperBlur = blur,
                                wallpaperDim = dim,
                                wallpaperOpacity = opacity
                            )
                        }
                        saving = false
                        onClose()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f).height(50.dp)
            ) {
                Text(if (saving) "Enregistrement…" else "Appliquer", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ThemeThumbnailCard(
    label: String,
    selected: Boolean,
    brush: androidx.compose.ui.graphics.Brush,
    onClick: () -> Unit
) {
    val c = MikayalaColors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(if (selected) 2.5.dp else 0.5.dp, if (selected) c.accent else c.border),
        modifier = Modifier.aspectRatio(1.35f)
    ) {
        Box(Modifier.fillMaxSize().background(brush)) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .padding(vertical = 6.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
            if (selected) {
                Box(
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).clip(CircleShape).background(c.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private suspend fun computeAutoDim(context: Context, uriStr: String): Float = withContext(Dispatchers.IO) {
    val bmp = ImageDecode.decodeOriented(context, Uri.parse(uriStr.substringBefore('?')), 128) ?: return@withContext 0.35f
    try {
        var total = 0.0
        var count = 0
        for (y in 0 until bmp.height step 4) {
            for (x in 0 until bmp.width step 4) {
                val p = bmp.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                total += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
                count++
            }
        }
        val avg = if (count > 0) total / count else 0.5
        when {
            avg > 0.72 -> 0.58f
            avg > 0.52 -> 0.42f
            avg > 0.32 -> 0.28f
            else -> 0.15f
        }
    } finally {
        if (!bmp.isRecycled) bmp.recycle()
    }
}

private suspend fun saveCroppedWallpaper(
    context: Context,
    source: Uri,
    scale: Float,
    offsetX: Float,
    offsetY: Float
): String? = withContext(Dispatchers.IO) {
    val decoded = ImageDecode.decodeOriented(context, source, 1600) ?: return@withContext null
    try {
        val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
        // Nettoie les anciens fichiers temporaires
        dir.listFiles()?.forEach { if (it.isFile && it.name.startsWith("wp_")) it.delete() }
        val outFile = File(dir, "wp_${System.currentTimeMillis()}.jpg")

        val outW = 1080
        val outH = 1920
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val baseScale = maxOf(outW.toFloat() / decoded.width, outH.toFloat() / decoded.height) * scale
        val dx = (outW - decoded.width * baseScale) / 2f + offsetX * 1.5f
        val dy = (outH - decoded.height * baseScale) / 2f + offsetY * 1.5f
        canvas.drawBitmap(decoded, Matrix().apply {
            postScale(baseScale, baseScale)
            postTranslate(dx, dy)
        }, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG))

        FileOutputStream(outFile).use { fos -> out.compress(Bitmap.CompressFormat.JPEG, 90, fos) }
        out.recycle()
        Uri.fromFile(outFile).toString()
    } catch (_: Exception) {
        null
    } finally {
        if (!decoded.isRecycled) decoded.recycle()
    }
}
