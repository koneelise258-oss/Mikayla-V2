package com.example.mikayala.ui.media.photo

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mikayala.ui.media.SendQuality
import com.example.mikayala.ui.media.crop.CropScreen
import kotlinx.coroutines.launch

@Composable
fun PhotoEditorScreen(
    imageUri: Uri? = null,
    bitmap: Bitmap? = null,
    imageUrl: String? = null,
    initialCaption: String = "",
    initialQuality: SendQuality = SendQuality.HD,
    showViewOnce: Boolean = true,
    onDismiss: () -> Unit,
    onComplete: (webpBytes: ByteArray, caption: String, isViewOnce: Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val viewModel: PhotoEditorViewModel = viewModel()
    val state by viewModel.state.collectAsState()

    var isRendering by remember { mutableStateOf(false) }
    var showCropScreen by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }

    LaunchedEffect(imageUri, bitmap, imageUrl) {
        viewModel.loadMedia(
            context = context,
            uri = imageUri,
            bitmap = bitmap,
            url = imageUrl,
            initialQuality = initialQuality
        )
        if (initialCaption.isNotBlank()) viewModel.updateCaption(initialCaption)
    }

    val working = state.workingBitmap
    if (showCropScreen && working != null) {
        CropScreen(
            source = working,
            allowMirror = true,
            onCancel = { showCropScreen = false },
            onDone = { result ->
                showCropScreen = false
                viewModel.applyCrop(result)
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
    ) {
        if (state.isLoading || isRendering || working == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (state.isLoading || isRendering) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Impossible de charger la photo", color = Color.White, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(onClick = onDismiss) {
                            Text("Fermer", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            return@Column
        }

        // Barre du haut : Fermer, Annuler (si historique non vide), puis HD, Recadrer, Stickers, Texte, Dessin
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        .testTag("photo_editor_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                }

                if (state.undoStack.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = { viewModel.undo() },
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .testTag("photo_editor_undo_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Annuler la dernière action", tint = Color.White)
                    }
                }
            }

            if (state.activeTab != PhotoEditorActiveTab.DRAW) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box {
                        TextButton(
                            onClick = { showQualityMenu = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("photo_editor_quality_button")
                        ) {
                            Text(
                                text = when (state.quality) {
                                    SendQuality.LOW -> "Éco"
                                    SendQuality.STANDARD -> "Std"
                                    SendQuality.HD -> "HD"
                                },
                                color = if (state.quality == SendQuality.HD) MaterialTheme.colorScheme.primary else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        DropdownMenu(
                            expanded = showQualityMenu,
                            onDismissRequest = { showQualityMenu = false }
                        ) {
                            SendQuality.entries.forEach { q ->
                                DropdownMenuItem(
                                    text = {
                                        val desc = when (q) {
                                            SendQuality.LOW -> "Économie (1280 px)"
                                            SendQuality.STANDARD -> "Standard (1600 px)"
                                            SendQuality.HD -> "HD (2560 px)"
                                        }
                                        Text(
                                            text = desc,
                                            fontWeight = if (state.quality == q) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        showQualityMenu = false
                                        viewModel.setQuality(q)
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { showCropScreen = true },
                        modifier = Modifier.testTag("photo_editor_crop_button")
                    ) {
                        Icon(Icons.Rounded.Crop, contentDescription = "Recadrer", tint = Color.White)
                    }
                    IconButton(
                        onClick = { viewModel.setActiveTab(PhotoEditorActiveTab.STICKERS) },
                        modifier = Modifier.testTag("photo_editor_stickers_button")
                    ) {
                        Icon(
                            Icons.Rounded.EmojiEmotions,
                            contentDescription = "Stickers",
                            tint = if (state.activeTab == PhotoEditorActiveTab.STICKERS) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setActiveTab(PhotoEditorActiveTab.TEXT) },
                        modifier = Modifier.testTag("photo_editor_text_button")
                    ) {
                        Icon(
                            Icons.Rounded.TextFields,
                            contentDescription = "Texte",
                            tint = if (state.activeTab == PhotoEditorActiveTab.TEXT) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                    IconButton(
                        onClick = { viewModel.setActiveTab(PhotoEditorActiveTab.DRAW) },
                        modifier = Modifier.testTag("photo_editor_draw_button")
                    ) {
                        Icon(
                            Icons.Rounded.Brush,
                            contentDescription = "Dessin",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        // Centre : photo entière jamais cachée par les barres
        val composeColorMatrix = remember(state.adjustments, state.activeFilter) {
            val androidMatrix = PhotoRenderer.createAdjustedColorMatrix(state.adjustments, state.activeFilter)
            ColorMatrix(androidMatrix.array)
        }
        val aspectRatio = (working.width.toFloat() / working.height.coerceAtLeast(1)).coerceIn(0.2f, 5f)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .aspectRatio(aspectRatio)
                    .onGloballyPositioned { coordinates ->
                        viewModel.updateViewDimensions(
                            coordinates.size.width.toFloat(),
                            coordinates.size.height.toFloat()
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = working.asImageBitmap(),
                    contentDescription = "Aperçu photo",
                    colorFilter = ColorFilter.colorMatrix(composeColorMatrix),
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
                PhotoEditorCanvas(
                    state = state,
                    viewModel = viewModel,
                    onSwipeUpFilters = { viewModel.setActiveTab(PhotoEditorActiveTab.FILTERS) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Barre du bas
        PhotoEditorBottomBar(
            state = state,
            viewModel = viewModel,
            showViewOnce = showViewOnce,
            onSend = {
                coroutineScope.launch {
                    isRendering = true
                    val webpBytes = PhotoRenderer.renderToWebpBytes(
                        context = context,
                        state = state,
                        quality = state.quality
                    )
                    isRendering = false
                    if (webpBytes != null && webpBytes.isNotEmpty()) {
                        onComplete(webpBytes, state.caption, state.isViewOnce)
                    } else {
                        Toast.makeText(context, "Erreur lors du traitement de l'image", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }
}
