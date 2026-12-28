package com.example.mikayala.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.mikayala.data.model.MessageEntity
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.MediaShareSave
import com.example.mikayala.util.mediaRequest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaViewerDialog(
    items: List<MessageEntity>,
    initialMessageId: String,
    partnerNickname: String,
    isFromMe: (MessageEntity) -> Boolean,
    onRetryMedia: (MessageEntity) -> Unit,
    onReply: (MessageEntity) -> Unit,
    onReactHeart: (MessageEntity) -> Unit,
    onSaveToVault: (MessageEntity) -> Unit,
    onDismiss: () -> Unit
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = MikayalaColors
    val initialIndex = remember(items, initialMessageId) {
        items.indexOfFirst { it.id == initialMessageId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex) { items.size }
    val currentMessage = items[pagerState.currentPage.coerceIn(0, items.lastIndex)]
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE) }

    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var dismissDragY by remember { mutableFloatStateOf(0f) }
    var busyAction by remember { mutableStateOf(false) }
    var pendingSaveMessage by remember { mutableStateOf<MessageEntity?>(null) }

    fun performSave(msg: MessageEntity) {
        val url = msg.mediaUrl.orEmpty()
        if (url.isBlank()) {
            Toast.makeText(context, "Média indisponible", Toast.LENGTH_SHORT).show()
            return
        }
        if (busyAction) return
        busyAction = true
        scope.launch {
            val ok = MediaShareSave.saveMediaToGallery(context, url, msg.type, msg.storagePath)
            busyAction = false
            Toast.makeText(
                context,
                if (ok) "Enregistré dans l’album Mikayla" else "Impossible d’enregistrer ce média",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val writeStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingSaveMessage
        pendingSaveMessage = null
        if (granted && pending != null) {
            performSave(pending)
        } else if (!granted) {
            Toast.makeText(context, "Autorisation stockage refusée", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestSave(msg: MessageEntity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) {
                pendingSaveMessage = msg
                writeStorageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        performSave(msg)
    }

    fun performShare(msg: MessageEntity) {
        val url = msg.mediaUrl.orEmpty()
        if (url.isBlank()) {
            Toast.makeText(context, "Média indisponible", Toast.LENGTH_SHORT).show()
            return
        }
        if (busyAction) return
        busyAction = true
        scope.launch {
            val ok = MediaShareSave.shareMediaFile(
                context = context,
                urlOrPath = url,
                type = msg.type,
                storagePath = msg.storagePath,
                baseName = "mikayla_${msg.id.take(8)}"
            )
            busyAction = false
            if (!ok) {
                Toast.makeText(context, "Impossible de partager ce fichier", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val bgAlpha = (1f - (dismissDragY / 600f).coerceIn(0f, 0.55f))

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = bgAlpha))
                .pointerInput(isCurrentPageZoomed) {
                    if (!isCurrentPageZoomed) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dismissDragY > 180f) {
                                    onDismiss()
                                } else {
                                    dismissDragY = 0f
                                }
                            },
                            onDragCancel = { dismissDragY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                val next = (dismissDragY + dragAmount).coerceAtLeast(0f)
                                dismissDragY = next
                            }
                        )
                    }
                }
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isCurrentPageZoomed,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = dismissDragY }
            ) { page ->
                val msg = items[page]
                val isCurrent = page == pagerState.currentPage
                if (msg.type == "video") {
                    ViewerVideoPage(
                        videoUrl = msg.mediaUrl,
                        isCurrentPage = isCurrent,
                        onRetry = { onRetryMedia(msg) }
                    )
                } else {
                    ViewerImagePage(
                        imageUrl = msg.mediaUrl,
                        storagePath = msg.storagePath,
                        isCurrentPage = isCurrent,
                        onZoomed = { zoomed ->
                            if (isCurrent) isCurrentPageZoomed = zoomed
                        },
                        onRetry = { onRetryMedia(msg) }
                    )
                }
            }

            // Bandeau supérieur
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("viewer_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Fermer",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = if (isFromMe(currentMessage)) "Vous" else partnerNickname.ifBlank { "Partenaire" },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        Text(
                            text = dateFormat.format(Date(currentMessage.createdAt)),
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.45f)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${items.size}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Barre d'actions inférieure
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ViewerActionButton(
                        icon = Icons.Rounded.Reply,
                        label = "Répondre",
                        onClick = {
                            onReply(currentMessage)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("viewer_reply_button")
                    )
                    ViewerActionButton(
                        icon = Icons.Rounded.Favorite,
                        label = "Réagir",
                        tint = palette.accent,
                        onClick = {
                            onReactHeart(currentMessage)
                            Toast.makeText(context, "Réaction ❤️ envoyée", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("viewer_react_button")
                    )
                    ViewerActionButton(
                        icon = Icons.Rounded.Download,
                        label = "Enregistrer",
                        enabled = !busyAction,
                        onClick = { requestSave(currentMessage) },
                        modifier = Modifier.testTag("viewer_save_button")
                    )
                    ViewerActionButton(
                        icon = Icons.Rounded.Share,
                        label = "Partager",
                        enabled = !busyAction,
                        onClick = { performShare(currentMessage) },
                        modifier = Modifier.testTag("viewer_share_button")
                    )
                    ViewerActionButton(
                        icon = Icons.Rounded.Lock,
                        label = "Coffre",
                        onClick = { onSaveToVault(currentMessage) },
                        modifier = Modifier.testTag("viewer_vault_button")
                    )
                }
            }

            if (busyAction) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = palette.secondary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerActionButton(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .size(48.dp)
                .background(Color.White.copy(alpha = 0.14f), CircleShape)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) tint else tint.copy(alpha = 0.45f),
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = if (enabled) 0.92f else 0.45f),
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun ViewerImagePage(
    imageUrl: String?,
    storagePath: String?,
    isCurrentPage: Boolean,
    onZoomed: (Boolean) -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val palette = MikayalaColors
    var loadError by remember(imageUrl) { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!imageUrl.isNullOrBlank()) {
            ZoomableImage(
                model = mediaRequest(context, imageUrl, storagePath),
                isCurrentPage = isCurrentPage,
                onZoomed = onZoomed,
                onError = { loadError = true },
                onSuccess = { loadError = false }
            )
        } else {
            CircularProgressIndicator(color = palette.secondary, strokeWidth = 2.dp)
        }

        if (loadError) {
            Column(
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.BrokenImage, contentDescription = null, tint = palette.accent, modifier = Modifier.size(36.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("Impossible de charger la photo", color = Color.White, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        loadError = false
                        onRetry()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.secondary)
                ) {
                    Text("Réessayer", color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(
    model: Any?,
    isCurrentPage: Boolean,
    onZoomed: (Boolean) -> Unit,
    onError: () -> Unit,
    onSuccess: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(nextScale: Float, candidate: Offset): Offset {
        if (nextScale <= 1f || containerSize.width <= 0 || containerSize.height <= 0) return Offset.Zero
        val maxX = ((containerSize.width * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((containerSize.height * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY)
        )
    }

    fun setZoom(newScale: Float, newOffset: Offset) {
        val clampedScale = newScale.coerceIn(1f, 4f)
        scale = clampedScale
        offset = clampOffset(clampedScale, newOffset)
        onZoomed(clampedScale > 1.02f)
    }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            scale = 1f
            offset = Offset.Zero
        } else {
            onZoomed(scale > 1.02f)
        }
    }

    val transformState = rememberTransformableState { zoom, pan, _ ->
        setZoom(scale * zoom, offset + pan)
    }

    AsyncImage(
        model = model,
        contentDescription = "Photo",
        contentScale = ContentScale.Fit,
        onError = { onError() },
        onSuccess = { onSuccess() },
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .transformable(transformState, canPan = { scale > 1.02f })
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        setZoom(if (scale > 1.2f) 1f else 2.5f, Offset.Zero)
                    }
                )
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ViewerVideoPage(
    videoUrl: String?,
    isCurrentPage: Boolean,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val palette = MikayalaColors

    if (videoUrl.isNullOrBlank()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = palette.secondary, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Préparation de la vidéo…", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
            }
        }
        return
    }

    if (!isCurrentPage) {
        // Un seul lecteur vidéo actif à la fois : libéré dès qu'on quitte cette page
        Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        return
    }

    var hasError by remember(videoUrl) { mutableStateOf(false) }
    var errorMessage by remember(videoUrl) { mutableStateOf("") }

    val exoPlayer = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUrl))
            prepare()
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    hasError = true
                    errorMessage = error.localizedMessage ?: "Erreur de lecture"
                    Log.e("MediaViewerDialog", "Video playback error for $videoUrl: ${error.message}", error)
                }
            })
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            runCatching {
                exoPlayer.stop()
                exoPlayer.release()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (hasError) {
            Column(
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Rounded.VideocamOff, contentDescription = null, tint = palette.accent, modifier = Modifier.size(36.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Text("Impossible de lire cette vidéo", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(errorMessage, color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        hasError = false
                        onRetry()
                        exoPlayer.prepare()
                        exoPlayer.play()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.secondary)
                ) {
                    Text("Réessayer", color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}
