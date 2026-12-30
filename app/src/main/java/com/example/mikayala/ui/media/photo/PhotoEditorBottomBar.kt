package com.example.mikayala.ui.media.photo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.ui.chat.StickerCatalog
import com.example.mikayala.ui.components.EmojiGlyph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PhotoEditorBottomBar(
    state: PhotoEditorState,
    viewModel: PhotoEditorViewModel,
    showViewOnce: Boolean = true,
    onSend: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f), Color.Black)
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (state.activeTab == PhotoEditorActiveTab.DRAW) {
            DrawToolPanel(state, viewModel)
            return@Column
        }

        AnimatedVisibility(
            visible = state.activeTab == PhotoEditorActiveTab.FILTERS ||
                state.activeTab == PhotoEditorActiveTab.TEXT ||
                state.activeTab == PhotoEditorActiveTab.STICKERS
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xE6141923),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
            ) {
                when (state.activeTab) {
                    PhotoEditorActiveTab.FILTERS -> FiltersAndAdjustPanel(state, viewModel)
                    PhotoEditorActiveTab.TEXT -> TextToolPanel(viewModel)
                    PhotoEditorActiveTab.STICKERS -> StickersToolPanel(viewModel)
                    else -> {}
                }
            }
        }

        // Ligne du bas : petit bouton Filtres, légende, vue unique "1", envoyer (un seul appui)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { viewModel.setActiveTab(PhotoEditorActiveTab.FILTERS) },
                modifier = Modifier
                    .background(
                        if (state.activeTab == PhotoEditorActiveTab.FILTERS) accent.copy(alpha = 0.25f) else Color(0x55000000),
                        CircleShape
                    )
                    .testTag("photo_filters_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = "Filtres",
                    tint = if (state.activeTab == PhotoEditorActiveTab.FILTERS) accent else Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            OutlinedTextField(
                value = state.caption,
                onValueChange = { viewModel.updateCaption(it) },
                placeholder = { Text("Ajouter une légende...", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                    focusedContainerColor = Color(0x66000000),
                    unfocusedContainerColor = Color(0x44000000)
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f),
                maxLines = 3
            )

            if (showViewOnce) {
                Spacer(modifier = Modifier.width(6.dp))
                IconButton(
                    onClick = { viewModel.toggleViewOnce() },
                    modifier = Modifier
                        .background(
                            if (state.isViewOnce) accent.copy(alpha = 0.28f) else Color(0x55000000),
                            CircleShape
                        )
                        .border(
                            1.dp,
                            if (state.isViewOnce) accent else Color.White.copy(alpha = 0.25f),
                            CircleShape
                        )
                        .testTag("photo_view_once_button")
                ) {
                    Text(
                        text = "1",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = if (state.isViewOnce) accent else Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            FilledIconButton(
                onClick = onSend,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("photo_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Envoyer",
                    tint = Color.Black
                )
            }
        }
    }
}

@Composable
private fun FiltersAndAdjustPanel(state: PhotoEditorState, viewModel: PhotoEditorViewModel) {
    val accent = MaterialTheme.colorScheme.primary
    val thumbBitmap = remember(state.workingBitmap) {
        val src = state.workingBitmap ?: return@remember null
        val k = 128f / maxOf(src.width, src.height).coerceAtLeast(1)
        val w = (src.width * k).toInt().coerceAtLeast(2)
        val h = (src.height * k).toInt().coerceAtLeast(2)
        runCatching { Bitmap.createScaledBitmap(src, w, h, true).asImageBitmap() }.getOrNull()
    }

    Column(modifier = Modifier.padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Filtres", "Réglages").forEachIndexed { idx, label ->
                FilterChip(
                    selected = state.filterSubTab == idx,
                    onClick = { viewModel.setFilterSubTab(idx) },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        if (state.filterSubTab == 0) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(PhotoFilterType.entries) { filter ->
                    val selected = state.activeFilter == filter
                    val cm = remember(filter, state.adjustments) {
                        ColorMatrix(PhotoRenderer.createAdjustedColorMatrix(state.adjustments, filter).array)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.setFilter(filter) }
                            .padding(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    width = if (selected) 2.dp else 0.5.dp,
                                    color = if (selected) accent else Color.White.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .background(Color.DarkGray),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbBitmap != null) {
                                Image(
                                    bitmap = thumbBitmap,
                                    contentDescription = filter.label,
                                    colorFilter = ColorFilter.colorMatrix(cm),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = filter.label,
                            color = if (selected) accent else Color.White,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        } else {
            var sliderSnapshotTaken by remember { mutableStateOf(false) }

            Text(
                text = "Lumière (${state.adjustments.brightness.toInt()}) — double appui pour réinitialiser",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { viewModel.resetBrightness() })
                }
            )
            Slider(
                value = state.adjustments.brightness,
                onValueChange = {
                    if (!sliderSnapshotTaken) {
                        sliderSnapshotTaken = true
                        viewModel.beginAdjustmentEdit()
                    }
                    viewModel.updateBrightness(it)
                },
                onValueChangeFinished = { sliderSnapshotTaken = false },
                valueRange = -100f..100f
            )

            Text(
                text = "Contraste (${String.format("%.1f", state.adjustments.contrast)}) — double appui",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { viewModel.resetContrast() })
                }
            )
            Slider(
                value = state.adjustments.contrast,
                onValueChange = {
                    if (!sliderSnapshotTaken) {
                        sliderSnapshotTaken = true
                        viewModel.beginAdjustmentEdit()
                    }
                    viewModel.updateContrast(it)
                },
                onValueChangeFinished = { sliderSnapshotTaken = false },
                valueRange = 0.5f..2.0f
            )

            Text(
                text = "Couleur (${String.format("%.1f", state.adjustments.saturation)}) — double appui",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { viewModel.resetSaturation() })
                }
            )
            Slider(
                value = state.adjustments.saturation,
                onValueChange = {
                    if (!sliderSnapshotTaken) {
                        sliderSnapshotTaken = true
                        viewModel.beginAdjustmentEdit()
                    }
                    viewModel.updateSaturation(it)
                },
                onValueChangeFinished = { sliderSnapshotTaken = false },
                valueRange = 0.0f..2.0f
            )
        }
    }
}

@Composable
private fun DrawToolPanel(state: PhotoEditorState, viewModel: PhotoEditorViewModel) {
    val accent = MaterialTheme.colorScheme.primary
    val colors = listOf(
        Color.Red, Color.Yellow, Color.Green, Color(0xFF00D1FF),
        Color.Blue, Color.Magenta, Color.White, Color.Black
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xE6141923),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(colors) { col ->
                    val selected = state.brushMode == DrawBrushMode.COLOR && state.currentBrushColor == col
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(col)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) accent else Color.White.copy(alpha = 0.4f),
                                shape = CircleShape
                            )
                            .clickable { viewModel.setBrushColor(col) }
                    )
                }

                // Pinceau Flou
                item {
                    val isBlur = state.brushMode == DrawBrushMode.BLUR
                    IconButton(
                        onClick = { viewModel.selectBlurBrush() },
                        modifier = Modifier
                            .background(
                                if (isBlur) accent.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.1f),
                                CircleShape
                            )
                            .testTag("photo_draw_blur_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BlurOn,
                            contentDescription = "Pinceau flou",
                            tint = if (isBlur) accent else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Gomme
                item {
                    val isEraser = state.brushMode == DrawBrushMode.ERASER
                    IconButton(
                        onClick = { viewModel.selectEraser() },
                        modifier = Modifier
                            .background(
                                if (isEraser) accent.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.1f),
                                CircleShape
                            )
                            .testTag("photo_draw_eraser_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CleaningServices,
                            contentDescription = "Gomme",
                            tint = if (isEraser) accent else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // 3 épaisseurs + Terminé
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(10.dp to "Fin", 16.dp to "Moyen", 24.dp to "Épais").forEachIndexed { idx, (dotSize, label) ->
                        val selected = state.brushSizeIndex == idx
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (selected) accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
                                .border(
                                    1.dp,
                                    if (selected) accent else Color.White.copy(alpha = 0.2f),
                                    CircleShape
                                )
                                .clickable { viewModel.setBrushSizeIndex(idx) },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(dotSize)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                }

                FilledTonalButton(
                    onClick = { viewModel.closePanel() },
                    modifier = Modifier.testTag("photo_draw_done_button")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Terminé", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun TextToolPanel(viewModel: PhotoEditorViewModel) {
    var textInput by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(Color.White) }
    val accent = MaterialTheme.colorScheme.primary
    val colors = listOf(Color.White, Color.Yellow, Color.Red, Color(0xFF00D1FF), Color.Green, Color.Black)

    Column(modifier = Modifier.padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = textInput,
                onValueChange = { textInput = it },
                placeholder = { Text("Texte à ajouter...", color = Color.White.copy(alpha = 0.6f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
                ),
                modifier = Modifier.weight(1f),
                maxLines = 3
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    if (textInput.isNotBlank()) {
                        viewModel.addTextOverlay(textInput, selectedColor)
                        textInput = ""
                    }
                }
            ) {
                Text("Ajouter", fontSize = 13.sp)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(colors) { col ->
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(col)
                        .border(
                            2.dp,
                            if (selectedColor == col) accent else Color.White.copy(alpha = 0.35f),
                            CircleShape
                        )
                        .clickable { selectedColor = col }
                )
            }
        }
    }
}

@Composable
private fun StickersToolPanel(viewModel: PhotoEditorViewModel) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0 = Emojis Apple, 1 = Mes stickers
    var myStickers by remember { mutableStateOf(emptyList<java.io.File>()) }
    LaunchedEffect(Unit) {
        myStickers = withContext(Dispatchers.IO) { StickerCatalog.listMyStickers(context) }
    }

    val emojis = remember {
        listOf(
            "❤️", "💖", "🔥", "✨", "😍", "😘", "🥰", "💋",
            "😂", "🥹", "😭", "😮", "🙏", "👍", "👏", "🎉",
            "👑", "🌹", "🦋", "💍", "💌", "🌟", "🌙", "🥂"
        )
    }

    Column(modifier = Modifier.padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = tab == 0,
                onClick = { tab = 0 },
                label = { Text("Emojis", fontSize = 12.sp) }
            )
            FilterChip(
                selected = tab == 1,
                onClick = { tab = 1 },
                label = { Text("Mes stickers (${myStickers.size})", fontSize = 12.sp) }
            )
        }
        Spacer(modifier = Modifier.height(8.dp))

        if (tab == 0) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(48.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 170.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(emojis) { emoji ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { viewModel.addEmojiSticker(emoji) },
                        contentAlignment = Alignment.Center
                    ) {
                        EmojiGlyph(emoji = emoji, size = 28.dp)
                    }
                }
            }
        } else if (myStickers.isEmpty()) {
            Text(
                text = "Aucun sticker personnalisé pour l'instant",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 18.dp)
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(60.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(myStickers, key = { it.absolutePath }) { file ->
                    val thumb = remember(file.absolutePath) {
                        runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
                    }
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { viewModel.addFileSticker(file.absolutePath) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (thumb != null) {
                            Image(
                                bitmap = thumb,
                                contentDescription = "Mon sticker",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
