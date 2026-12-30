package com.example.mikayala.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Reply
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.mikayala.data.model.MessageEntity
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.ImageDecode
import com.example.mikayala.util.MediaShareSave
import com.example.mikayala.util.mediaRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Stable
class PhotoZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    var box by mutableStateOf(Size.Zero)
    var image by mutableStateOf(Size.Zero)
    val zoomed get() = scale > 1.02f

    private fun clamp(o: Offset, s: Float): Offset {
        if (box.width <= 0f || image.width <= 0f || image.height <= 0f) return Offset.Zero
        val fit = minOf(box.width / image.width, box.height / image.height)
        val mx = ((image.width * fit * s - box.width) / 2f).coerceAtLeast(0f)
        val my = ((image.height * fit * s - box.height) / 2f).coerceAtLeast(0f)
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    /** Le point entre les doigts reste sous les doigts. */
    fun zoomBy(centroid: Offset, pan: Offset, zoom: Float) {
        if (!centroid.isSpecified || scale <= 0f) return
        val next = (scale * zoom).coerceIn(1f, 5f)
        val c = centroid - Offset(box.width / 2f, box.height / 2f)
        offset = clamp(c - (c - offset) * (next / scale) + pan, next)
        scale = next
    }

    /** false = bord atteint : le geste passe à la photo suivante. */
    fun panBy(pan: Offset): Boolean {
        val next = clamp(offset + pan, scale)
        val moved = next - offset
        offset = next
        return abs(pan.x) <= abs(pan.y) || abs(moved.x) >= abs(pan.x) * 0.5f
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    suspend fun toggle(tap: Offset) {
        val s0 = scale
        val o0 = offset
        val s1 = if (zoomed) 1f else 2.5f
        val c = tap - Offset(box.width / 2f, box.height / 2f)
        val o1 = if (s1 == 1f) Offset.Zero else clamp(c - (c - o0) * (s1 / s0), s1)
        animate(0f, 1f, animationSpec = tween(220, easing = FastOutSlowInEasing)) { t, _ ->
            scale = s0 + (s1 - s0) * t
            offset = o0 + (o1 - o0) * t
        }
    }
}

@Composable
internal fun ZoomablePhoto(
    model: Any?,
    isCurrentPage: Boolean,
    onTap: () -> Unit,
    onZoomed: (Boolean) -> Unit,
    onError: () -> Unit,
    onSuccess: () -> Unit
) {
    val z = remember { PhotoZoomState() }
    val scope = rememberCoroutineScope()
    val tap by rememberUpdatedState(onTap)
    LaunchedEffect(isCurrentPage) { if (!isCurrentPage) z.reset() }
    LaunchedEffect(z.zoomed, isCurrentPage) { if (isCurrentPage) onZoomed(z.zoomed) }
    AsyncImage(
        model = model,
        contentDescription = "Photo",
        contentScale = ContentScale.Fit,
        onError = { onError() },
        onSuccess = { st ->
            z.image = st.painter.intrinsicSize
            onSuccess()
        },
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { z.box = Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tap() },
                    onDoubleTap = { p -> scope.launch { z.toggle(p) } }
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        if (e.changes.count { it.pressed } >= 2) {
                            val centroid = e.calculateCentroid(useCurrent = false)
                            if (centroid.isSpecified) {
                                z.zoomBy(centroid, e.calculatePan(), e.calculateZoom())
                            }
                            e.changes.forEach { it.consume() }
                        } else if (z.zoomed && z.panBy(e.calculatePan())) {
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = z.scale
                scaleY = z.scale
                translationX = z.offset.x
                translationY = z.offset.y
            }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaViewerDialog(
    items: List<MessageEntity>,
    initialMessageId: String,
    partnerNickname: String,
    isFromMe: (MessageEntity) -> Boolean,
    thumbnailUrls: Map<String, String> = emptyMap(),
    onRequestThumbnail: ((MessageEntity) -> Unit)? = null,
    onRetryMedia: (MessageEntity) -> Unit,
    onReply: (MessageEntity) -> Unit,
    onReactHeart: (MessageEntity) -> Unit,
    onSaveToVault: (MessageEntity) -> Unit,
    onEdit: ((MessageEntity) -> Unit)? = null,
    onShowInChat: ((MessageEntity) -> Unit)? = null,
    onDelete: ((MessageEntity) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = MikayalaColors
    val density = LocalDensity.current
    val initialIndex = remember(items, initialMessageId) {
        items.indexOfFirst { it.id == initialMessageId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex) { items.size }
    val currentMessage = items[pagerState.currentPage.coerceIn(0, items.lastIndex)]
    val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE) }

    var chromeVisible by remember { mutableStateOf(false) }
    var captionExpanded by remember(currentMessage.id) { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var confirmDeleteMessage by remember { mutableStateOf<MessageEntity?>(null) }

    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    val dismissDragY = remember { Animatable(0f) }
    var busyAction by remember { mutableStateOf(false) }
    var pendingSaveMessage by remember { mutableStateOf<MessageEntity?>(null) }

    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val openProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            openProgress.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
        }
    }

    val thumbListState = rememberLazyListState()
    LaunchedEffect(pagerState.currentPage, chromeVisible) {
        if (chromeVisible && items.size > 1) {
            runCatching { thumbListState.animateScrollToItem(pagerState.currentPage) }
        }
    }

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

    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dragFraction = (abs(dismissDragY.value) / 600f).coerceIn(0f, 0.72f)
    val bgAlpha = (1f - dragFraction) * openProgress.value
    val contentScale = (0.92f + 0.08f * openProgress.value) * (1f - (abs(dismissDragY.value) / 1400f).coerceIn(0f, 0.16f))

    val displayCaption = remember(currentMessage.id, currentMessage.content) {
        val c = currentMessage.content.trim()
        val generic = setOf(
            "Photo partagée 🖼️",
            "Photo éphémère 📸",
            "Photo instantanée 📸",
            "Vidéo partagée 🎬",
            "Vidéo éphémère 🎬"
        )
        if (c.isBlank() || c in generic) "" else c
    }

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
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onDragEnd = {
                                val velocityY = tracker.calculateVelocity().y
                                scope.launch {
                                    if (abs(dismissDragY.value) > dismissThresholdPx || abs(velocityY) > 900f) {
                                        onDismiss()
                                    } else {
                                        dismissDragY.animateTo(0f, spring())
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch { dismissDragY.animateTo(0f, spring()) }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                scope.launch { dismissDragY.snapTo(dismissDragY.value + dragAmount) }
                            }
                        )
                    }
                }
        ) {
            HorizontalPager(
                state = pagerState,
                key = { idx -> items[idx].id },
                beyondViewportPageCount = 1,
                pageSpacing = 16.dp,
                userScrollEnabled = true,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = dismissDragY.value
                        scaleX = contentScale
                        scaleY = contentScale
                        alpha = openProgress.value
                    }
            ) { page ->
                val msg = items[page]
                val isCurrent = page == pagerState.currentPage
                if (msg.type == "video") {
                    LaunchedEffect(msg.id) {
                        onRequestThumbnail?.invoke(msg)
                    }
                    val thumbUrl = thumbnailUrls[msg.id]
                    val thumbKey = if (msg.coupleId.isNotBlank()) {
                        ImageDecode.videoThumbnailPath(msg.coupleId, msg.id)
                    } else null
                    val controlsPadding = if (items.size > 1) 128.dp else 72.dp
                    ViewerVideoPage(
                        videoUrl = msg.mediaUrl,
                        thumbnailUrl = thumbUrl,
                        thumbnailCacheKey = thumbKey,
                        isCurrentPage = isCurrent,
                        chromeVisible = chromeVisible,
                        controlsBottomPadding = controlsPadding,
                        onToggleChrome = { chromeVisible = !chromeVisible },
                        onRetry = { onRetryMedia(msg) }
                    )
                } else {
                    ViewerImagePage(
                        imageUrl = msg.mediaUrl,
                        storagePath = msg.storagePath,
                        isCurrentPage = isCurrent,
                        onTap = { chromeVisible = !chromeVisible },
                        onZoomed = { zoomed ->
                            if (isCurrent) isCurrentPageZoomed = zoomed
                        },
                        onRetry = { onRetryMedia(msg) }
                    )
                }
            }

            // Bandeau supérieur
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("viewer_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Retour",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                        ) {
                            Text(
                                text = if (isFromMe(currentMessage)) "Vous" else partnerNickname.ifBlank { "Partenaire" },
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = dateFormat.format(Date(currentMessage.createdAt)),
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = "${pagerState.currentPage + 1} / ${items.size}",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("viewer_more_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Plus d'options",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                    text = { Text("Enregistrer dans la galerie") },
                                    onClick = {
                                        menuExpanded = false
                                        requestSave(currentMessage)
                                    }
                                )
                                if (!currentMessage.isViewOnce) {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                        text = { Text("Mettre dans le coffre") },
                                        onClick = {
                                            menuExpanded = false
                                            onSaveToVault(currentMessage)
                                        }
                                    )
                                }
                                if (currentMessage.type != "video" && onEdit != null) {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        text = { Text("Modifier et renvoyer") },
                                        onClick = {
                                            menuExpanded = false
                                            onEdit(currentMessage)
                                            onDismiss()
                                        }
                                    )
                                }
                                if (onShowInChat != null) {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Rounded.Forum, contentDescription = null) },
                                        text = { Text("Voir dans la discussion") },
                                        onClick = {
                                            menuExpanded = false
                                            onShowInChat(currentMessage)
                                            onDismiss()
                                        }
                                    )
                                }
                                if (onDelete != null) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = null,
                                                tint = palette.danger
                                            )
                                        },
                                        text = { Text("Supprimer", color = palette.danger) },
                                        onClick = {
                                            menuExpanded = false
                                            confirmDeleteMessage = currentMessage
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Barre inférieure : miniatures + légende + 3 actions essentielles
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(bottom = 8.dp, top = 12.dp)
                ) {
                    if (displayCaption.isNotEmpty()) {
                        Text(
                            text = displayCaption,
                            color = Color.White,
                            fontSize = 14.sp,
                            maxLines = if (captionExpanded) 8 else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { captionExpanded = !captionExpanded }
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    if (items.size > 1) {
                        LazyRow(
                            state = thumbListState,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            itemsIndexed(items, key = { _, m -> "thumb_${m.id}" }) { idx, item ->
                                val selected = idx == pagerState.currentPage
                                val isVid = item.type == "video"
                                if (isVid) {
                                    LaunchedEffect(item.id) { onRequestThumbnail?.invoke(item) }
                                }
                                val url = if (isVid) thumbnailUrls[item.id] else item.mediaUrl
                                val key = if (isVid && item.coupleId.isNotBlank()) {
                                    ImageDecode.videoThumbnailPath(item.coupleId, item.id)
                                } else {
                                    item.storagePath
                                }
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .border(
                                            width = if (selected) 2.dp else 0.5.dp,
                                            color = if (selected) Color.White else Color.White.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(idx) }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!url.isNullOrBlank()) {
                                        AsyncImage(
                                            model = mediaRequest(context, url, key),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else if (isVid) {
                                        Icon(
                                            Icons.Rounded.Videocam,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.8f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (isVid && !url.isNullOrBlank()) {
                                        Icon(
                                            Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                onReply(currentMessage)
                                onDismiss()
                            },
                            modifier = Modifier.testTag("viewer_reply_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Reply,
                                contentDescription = "Répondre",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                onReactHeart(currentMessage)
                                Toast.makeText(context, "Réaction envoyée", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("viewer_react_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = "Réagir avec un cœur",
                                tint = palette.accent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        IconButton(
                            enabled = !busyAction,
                            onClick = { performShare(currentMessage) },
                            modifier = Modifier.testTag("viewer_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Partager",
                                tint = if (busyAction) Color.White.copy(alpha = 0.45f) else Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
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

    confirmDeleteMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { confirmDeleteMessage = null },
            containerColor = palette.modal,
            title = { Text("Supprimer ce média ?", color = palette.textPrimary, fontWeight = FontWeight.SemiBold) },
            text = { Text("Il sera retiré de ta conversation.", color = palette.textSecondary, fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteMessage = null
                    onDelete?.invoke(msg)
                    if (items.size <= 1) onDismiss()
                }) {
                    Text("Supprimer", color = palette.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteMessage = null }) {
                    Text("Annuler", color = palette.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ViewerImagePage(
    imageUrl: String?,
    storagePath: String?,
    isCurrentPage: Boolean,
    onTap: () -> Unit,
    onZoomed: (Boolean) -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val palette = MikayalaColors
    var loadError by remember(imageUrl) { mutableStateOf(false) }

    val fullRequest = remember(imageUrl, storagePath) {
        ImageRequest.Builder(context)
            .data(imageUrl)
            .size(2560)
            .apply {
                if (!storagePath.isNullOrBlank()) {
                    placeholderMemoryCacheKey(storagePath)
                    memoryCacheKey("$storagePath#full")
                    diskCacheKey(storagePath)
                }
            }
            .build()
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!imageUrl.isNullOrBlank()) {
            ZoomablePhoto(
                model = fullRequest,
                isCurrentPage = isCurrentPage,
                onTap = onTap,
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

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun ViewerVideoPage(
    videoUrl: String?,
    thumbnailUrl: String? = null,
    thumbnailCacheKey: String? = null,
    isCurrentPage: Boolean,
    chromeVisible: Boolean = true,
    controlsBottomPadding: Dp = 20.dp,
    loadFailed: Boolean = false,
    onToggleChrome: () -> Unit = {},
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val palette = MikayalaColors
    val lifecycleOwner = LocalLifecycleOwner.current

    if (!isCurrentPage) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (!thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = mediaRequest(context, thumbnailUrl, thumbnailCacheKey),
                    contentDescription = "Miniature vidéo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
        return
    }

    if (videoUrl.isNullOrBlank()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (!thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = mediaRequest(context, thumbnailUrl, thumbnailCacheKey),
                    contentDescription = "Miniature vidéo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Column(
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (loadFailed) {
                    Icon(Icons.Rounded.VideocamOff, contentDescription = null, tint = palette.accent, modifier = Modifier.size(34.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Fichier indisponible", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.secondary)
                    ) {
                        Text("Réessayer", color = Color.White, fontSize = 12.sp)
                    }
                } else {
                    CircularProgressIndicator(color = palette.secondary, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Préparation de la vidéo…", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                }
            }
        }
        return
    }

    var hasError by remember(videoUrl) { mutableStateOf(false) }
    var errorMessage by remember(videoUrl) { mutableStateOf("") }
    var isPlaying by remember(videoUrl) { mutableStateOf(true) }
    var isMuted by remember(videoUrl) { mutableStateOf(false) }
    var durationMs by remember(videoUrl) { mutableLongStateOf(0L) }
    var positionMs by remember(videoUrl) { mutableLongStateOf(0L) }
    var seekBadge by remember(videoUrl) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUrl))
            prepare()
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    val dur = duration
                    if (dur > 0L) durationMs = dur
                }

                override fun onPlayerError(error: PlaybackException) {
                    hasError = true
                    errorMessage = error.localizedMessage ?: "Erreur de lecture"
                    Log.e("MediaViewerDialog", "Video playback error for $videoUrl: ${error.message}", error)
                }
            })
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val d = exoPlayer.duration
            if (d > 0L) durationMs = d
            delay(250)
        }
    }

    LaunchedEffect(seekBadge) {
        if (seekBadge != null) {
            delay(650)
            seekBadge = null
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
            runCatching {
                exoPlayer.stop()
                exoPlayer.release()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        var boxWidthPx by remember { mutableFloatStateOf(0f) }
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                    keepScreenOn = isPlaying
                }
            },
            update = { view ->
                view.keepScreenOn = isPlaying
            },
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { boxWidthPx = it.width.toFloat() }
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(exoPlayer, boxWidthPx) {
                    detectTapGestures(
                        onTap = { onToggleChrome() },
                        onDoubleTap = { pos ->
                            val third = boxWidthPx / 3f
                            when {
                                pos.x < third -> {
                                    val next = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(next)
                                    positionMs = next
                                    seekBadge = "-10 s"
                                }
                                pos.x > third * 2f -> {
                                    val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                    val next = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxPos)
                                    exoPlayer.seekTo(next)
                                    positionMs = next
                                    seekBadge = "+10 s"
                                }
                                else -> {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
                            }
                        }
                    )
                }
        )

        seekBadge?.let { badge ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.7f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(
                    text = badge,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = chromeVisible && !hasError,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.56f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    IconButton(
                        onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Lecture",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 12.dp, end = 8.dp, bottom = controlsBottomPadding),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatVideoTime(positionMs),
                        color = Color.White,
                        fontSize = 12.sp
                    )
                    Slider(
                        value = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        onValueChange = { frac ->
                            if (durationMs > 0L) {
                                val target = (frac * durationMs).toLong()
                                positionMs = target
                                exoPlayer.seekTo(target)
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    Text(
                        text = formatVideoTime(durationMs),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 12.sp
                    )
                    IconButton(
                        onClick = {
                            isMuted = !isMuted
                            exoPlayer.volume = if (isMuted) 0f else 1f
                        }
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            contentDescription = if (isMuted) "Activer le son" else "Couper le son",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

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

private fun formatVideoTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
