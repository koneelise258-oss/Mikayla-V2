package com.example.mikayala.ui.media.video

import android.net.Uri
import android.view.TextureView
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.mikayala.ui.media.SendQuality
import com.example.mikayala.ui.media.crop.CropScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun VideoEditorScreen(
    videoUri: Uri,
    initialQuality: SendQuality = SendQuality.HD,
    initialCaption: String = "",
    showViewOnce: Boolean = true,
    onDismiss: () -> Unit,
    onComplete: (exportedFile: File, caption: String, isViewOnce: Boolean) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModel: VideoEditorViewModel = viewModel()
    val state by viewModel.state.collectAsState()

    var exportJob by remember { mutableStateOf<Job?>(null) }
    var exportProgress by remember { mutableIntStateOf(0) }
    var showCropScreen by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }

    LaunchedEffect(videoUri) {
        viewModel.loadVideo(context, videoUri, initialQuality, initialCaption)
    }

    val previewFrame = state.previewFrame
    if (showCropScreen && previewFrame != null) {
        CropScreen(
            source = previewFrame,
            allowMirror = false,
            onCancel = { showCropScreen = false },
            onDone = { result ->
                showCropScreen = false
                viewModel.setCrop(result)
            }
        )
        return
    }

    val exoPlayer = remember(videoUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUri))
            repeatMode = Player.REPEAT_MODE_ALL
            prepare()
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    viewModel.setPlaying(isPlaying)
                }
            })
        }
    }

    LaunchedEffect(state.isMuted) {
        exoPlayer.volume = if (state.isMuted) 0f else 1f
    }

    LaunchedEffect(state.isPlaying, state.trimStartMs, state.trimEndMs) {
        while (state.isPlaying) {
            val pos = exoPlayer.currentPosition
            viewModel.updateCurrentPosition(pos)
            if (state.trimEndMs > state.trimStartMs && (pos >= state.trimEndMs || pos < state.trimStartMs - 150)) {
                exoPlayer.seekTo(state.trimStartMs)
            }
            delay(150)
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exportJob?.cancel()
            runCatching {
                exoPlayer.stop()
                exoPlayer.release()
            }
        }
    }

    val accent = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Barre du haut : Fermer, HD, Recadrer (avec pivoter), Couper le son
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        .testTag("video_editor_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val clipDur = (state.trimEndMs - state.trimStartMs).coerceAtLeast(1000L)
                    Box {
                        TextButton(
                            onClick = { showQualityMenu = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_editor_quality_button")
                        ) {
                            Text(
                                text = when (state.quality) {
                                    SendQuality.LOW -> "480p"
                                    SendQuality.STANDARD -> "720p"
                                    SendQuality.HD -> "HD"
                                },
                                color = if (state.quality == SendQuality.HD) accent else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        DropdownMenu(
                            expanded = showQualityMenu,
                            onDismissRequest = { showQualityMenu = false }
                        ) {
                            SendQuality.entries.forEach { q ->
                                val mb = VideoTranscoder.estimatedSizeMb(q, clipDur, state.isMuted)
                                val label = when (q) {
                                    SendQuality.LOW -> "Économie (480p, environ $mb Mo)"
                                    SendQuality.STANDARD -> "Standard (720p, environ $mb Mo)"
                                    SendQuality.HD -> "HD (1080p, environ $mb Mo)"
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = label,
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
                        enabled = previewFrame != null,
                        onClick = {
                            exoPlayer.pause()
                            showCropScreen = true
                        },
                        modifier = Modifier.testTag("video_editor_crop_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Crop,
                            contentDescription = "Recadrer et pivoter",
                            tint = if (state.crop != null && !VideoTranscoder.isIdentityCrop(state.crop)) accent else Color.White
                        )
                    }

                    IconButton(
                        onClick = { viewModel.toggleMute() },
                        modifier = Modifier
                            .background(
                                if (state.isMuted) MaterialTheme.colorScheme.error.copy(alpha = 0.25f) else Color.Transparent,
                                CircleShape
                            )
                            .testTag("video_editor_mute_button")
                    ) {
                        Icon(
                            imageVector = if (state.isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            contentDescription = if (state.isMuted) "Son coupé" else "Couper le son",
                            tint = if (state.isMuted) MaterialTheme.colorScheme.error else Color.White
                        )
                    }
                }
            }

            // Bande d'images en haut avec deux poignées pour couper
            if (state.durationMs > 0L) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                ) {
                    val clipDurationSec = ((state.trimEndMs - state.trimStartMs) / 1000f).coerceAtLeast(0.1f)
                    val mbEst = VideoTranscoder.estimatedSizeMb(state.quality, (state.trimEndMs - state.trimStartMs).coerceAtLeast(1000L), state.isMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${formatSeconds(state.trimStartMs)} – ${formatSeconds(state.trimEndMs)} (${clipDurationSec.toInt()} s)",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp
                        )
                        Text(
                            text = "environ $mbEst Mo",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1A1E26))
                    ) {
                        if (state.filmstripFrames.isNotEmpty()) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                state.filmstripFrames.forEach { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                    )
                                }
                            }
                        }
                        val durF = state.durationMs.coerceAtLeast(1L).toFloat()
                        val startFrac = (state.trimStartMs / durF).coerceIn(0f, 1f)
                        val endFrac = (state.trimEndMs / durF).coerceIn(startFrac, 1f)
                        Row(modifier = Modifier.fillMaxSize()) {
                            if (startFrac > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(startFrac)
                                        .fillMaxHeight()
                                        .background(Color.Black.copy(alpha = 0.65f))
                                )
                            }
                            if (endFrac - startFrac > 0.001f) {
                                Box(
                                    modifier = Modifier
                                        .weight(endFrac - startFrac)
                                        .fillMaxHeight()
                                        .border(2.dp, accent, RoundedCornerShape(4.dp))
                                )
                            }
                            if (1f - endFrac > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f - endFrac)
                                        .fillMaxHeight()
                                        .background(Color.Black.copy(alpha = 0.65f))
                                )
                            }
                        }
                    }

                    RangeSlider(
                        value = state.trimStartMs.toFloat()..state.trimEndMs.coerceAtLeast(state.trimStartMs + 250L).toFloat(),
                        onValueChange = { range ->
                            viewModel.updateTrim(range.start.toLong(), range.endInclusive.toLong())
                            exoPlayer.seekTo(range.start.toLong())
                        },
                        valueRange = 0f..state.durationMs.coerceAtLeast(1000L).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                    )
                }
            }

            // Lecteur au centre avec les vraies proportions (et recadrage/rotation en direct)
            val turns = (state.crop?.quarterTurns ?: 0) % 4
            val cropRect = state.crop?.rect ?: Rect(0f, 0f, 1f, 1f)
            val rotW = if (turns % 2 == 0) state.videoWidth else state.videoHeight
            val rotH = if (turns % 2 == 0) state.videoHeight else state.videoWidth
            val croppedW = (rotW * cropRect.width).coerceAtLeast(1f)
            val croppedH = (rotH * cropRect.height).coerceAtLeast(1f)
            val targetAspect = (croppedW / croppedH).coerceIn(0.25f, 4f)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .aspectRatio(targetAspect)
                        .clip(RoundedCornerShape(14.dp))
                        .clipToBounds()
                        .background(Color(0xFF101318))
                        .clickable {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val density = LocalDensity.current
                    val boxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val boxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                    val fullRotW = boxW / cropRect.width.coerceAtLeast(0.05f)
                    val fullRotH = boxH / cropRect.height.coerceAtLeast(0.05f)
                    val origDrawW = if (turns % 2 == 0) fullRotW else fullRotH
                    val origDrawH = if (turns % 2 == 0) fullRotH else fullRotW
                    val centerOffsetX = (0.5f - (cropRect.left + cropRect.right) / 2f) * fullRotW
                    val centerOffsetY = (0.5f - (cropRect.top + cropRect.bottom) / 2f) * fullRotH

                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).also { tv ->
                                exoPlayer.setVideoTextureView(tv)
                            }
                        },
                        update = { tv ->
                            tv.keepScreenOn = state.isPlaying
                        },
                        modifier = Modifier
                            .requiredSize(
                                width = with(density) { origDrawW.toDp() },
                                height = with(density) { origDrawH.toDp() }
                            )
                            .graphicsLayer {
                                translationX = centerOffsetX
                                translationY = centerOffsetY
                                rotationZ = turns * 90f
                            }
                    )

                    if (!state.isPlaying) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Lire",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }
            }

            // Barre du bas : légende, vue unique "1", envoyer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                    maxLines = 2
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
                            .testTag("video_view_once_button")
                    ) {
                        Text(
                            text = "1",
                            color = if (state.isViewOnce) accent else Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                FilledIconButton(
                    enabled = exportJob == null && !state.isLoading,
                    onClick = {
                        exoPlayer.pause()
                        exportProgress = 0
                        exportJob = coroutineScope.launch {
                            try {
                                val unmodified = state.trimStartMs <= 100L &&
                                    state.trimEndMs >= (state.durationMs - 200L) &&
                                    !state.isMuted &&
                                    VideoTranscoder.isIdentityCrop(state.crop)

                                val copyAsIs = unmodified &&
                                    state.quality == SendQuality.HD &&
                                    state.sourceMime == "video/mp4" &&
                                    state.sourceSizeBytes in 1..VideoTranscoder.SERVER_LIMIT_BYTES

                                val exported: File? = if (copyAsIs) {
                                    withContext(Dispatchers.IO) {
                                        val dst = File(context.cacheDir, "video_${UUID.randomUUID()}.mp4")
                                        val copied = context.contentResolver.openInputStream(videoUri)?.use { input ->
                                            dst.outputStream().use { output -> input.copyTo(output) }
                                            true
                                        } ?: false
                                        if (copied && dst.length() > 0L) dst else {
                                            dst.delete(); null
                                        }
                                    }
                                } else {
                                    val transcoded = VideoTranscoder.export(
                                        context = context,
                                        input = videoUri,
                                        startMs = state.trimStartMs,
                                        endMs = state.trimEndMs,
                                        mute = state.isMuted,
                                        crop = state.crop,
                                        width = state.videoWidth,
                                        height = state.videoHeight,
                                        quality = state.quality,
                                        onProgress = { exportProgress = it }
                                    )
                                    val noCropOrRotate = VideoTranscoder.isIdentityCrop(state.crop)
                                    if (transcoded != null) {
                                        transcoded
                                    } else if (noCropOrRotate) {
                                        val legacy = VideoExporter.exportVideo(
                                            context = context,
                                            inputUri = videoUri,
                                            startMs = state.trimStartMs,
                                            endMs = state.trimEndMs,
                                            isMuted = state.isMuted
                                        )
                                        if (legacy != null && legacy.length() in 1..VideoTranscoder.SERVER_LIMIT_BYTES) {
                                            legacy
                                        } else {
                                            legacy?.delete()
                                            null
                                        }
                                    } else {
                                        null
                                    }
                                }

                                exportJob = null
                                if (exported != null && exported.exists() && exported.length() > 0L) {
                                    onComplete(exported, state.caption, state.isViewOnce)
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Export impossible (limite 50 Mo ou recadrage non supporté). Essaie de couper la vidéo.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                exportJob = null
                            }
                        }
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Envoyer",
                        tint = Color.Black
                    )
                }
            }
        }

        if (exportJob != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF1A1F2A),
                    modifier = Modifier.padding(32.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = accent)
                        Text(
                            text = if (exportProgress > 0) "Préparation de la vidéo… $exportProgress %" else "Préparation de la vidéo…",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        TextButton(
                            onClick = {
                                exportJob?.cancel()
                                exportJob = null
                            }
                        ) {
                            Text("Annuler", color = accent)
                        }
                    }
                }
            }
        }
    }
}

private fun formatSeconds(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(total / 60L, total % 60L)
}
