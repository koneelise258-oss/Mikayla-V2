package com.example.mikayala.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.VoiceFiles
import com.example.mikayala.util.VoicePlayer
import kotlinx.coroutines.launch

private const val BAR_COUNT = 44

/**
 * Lecteur audio de note vocale façon WhatsApp (ExoPlayer unique + vraies ondes dans un Canvas) :
 * - Photo ronde 44 dp avec micro qui se change en pastille de vitesse pendant la lecture
 * - Bouton lecture/pause 44 dp
 * - 44 barres arrondies de 3 dp dessinées dans un seul Canvas
 * - Curseur rond (ou petit cœur sur le thème love)
 * - Point / micro "secondary" tant que non écouté, puis "accent"
 */
@Composable
fun VoicePlayerWaveform(
    durationSeconds: Int,
    isSender: Boolean,
    audioUrl: String? = null,
    messageId: String = audioUrl ?: "preview",
    amplitudes: List<Float>? = null,
    onRetryFetch: (() -> Unit)? = null,
    onOutgoingBubble: Boolean = false,
    senderAvatarUrl: String = "",
    showAvatarBadge: Boolean = false,
    isListened: Boolean = false,
    isLoveTheme: Boolean = false,
    initialSpeed: Float = 1f,
    onSpeedChanged: ((Float) -> Unit)? = null,
    onStartedPlaying: (() -> Unit)? = null,
    metaContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val c = MikayalaColors

    val playerState by VoicePlayer.state.collectAsState()
    val isThisActive = playerState.id == messageId
    val isPlaying = isThisActive && playerState.isPlaying
    val hasError = isThisActive && playerState.error
    val currentPositionMs = if (isThisActive) playerState.positionMs else 0L
    val actualDurationMs = (if (isThisActive && playerState.durationMs > 0L) playerState.durationMs
        else (durationSeconds.coerceAtLeast(1)) * 1000L)

    var isDownloading by remember(messageId) { mutableStateOf(false) }
    var downloadError by remember(messageId) { mutableStateOf(false) }
    var isDragging by remember(messageId) { mutableStateOf(false) }
    var dragFraction by remember(messageId) { mutableFloatStateOf(0f) }

    // Ondes réelles extraites et mises en cache
    var extractedBars by remember(messageId) { mutableStateOf<List<Float>>(emptyList()) }
    LaunchedEffect(messageId, audioUrl) {
        if (!amplitudes.isNullOrEmpty()) {
            extractedBars = amplitudes
            return@LaunchedEffect
        }
        val localCached = VoiceFiles.cachedAudioFile(context, messageId)
        val raw = audioUrl?.trim().orEmpty()
        val candidate = when {
            raw.isNotEmpty() && !raw.startsWith("http://") && !raw.startsWith("https://") -> {
                java.io.File(raw.removePrefix("file://")).takeIf { it.exists() && it.length() > 0L }
            }
            localCached.exists() && localCached.length() > 0L -> localCached
            else -> null
        }
        if (candidate != null) {
            val bars = VoiceFiles.loadOrExtractBars(context, messageId, candidate, BAR_COUNT)
            if (bars.isNotEmpty()) extractedBars = bars
        } else {
            val barsFile = VoiceFiles.cachedBarsFile(context, messageId)
            if (barsFile.exists()) {
                val parsed = runCatching {
                    barsFile.readText().trim().split(',')
                        .mapNotNull { it.toFloatOrNull()?.coerceIn(0.08f, 1f) }
                }.getOrNull()
                if (!parsed.isNullOrEmpty() && parsed.size == BAR_COUNT) {
                    extractedBars = parsed
                }
            }
        }
    }

    val bars: List<Float> = remember(extractedBars, amplitudes) {
        val src = when {
            !amplitudes.isNullOrEmpty() -> amplitudes
            extractedBars.isNotEmpty() -> extractedBars
            else -> null
        }
        if (src != null) {
            List(BAR_COUNT) { i ->
                val idx = ((i.toFloat() / BAR_COUNT) * src.size).toInt().coerceIn(0, src.size - 1)
                src[idx].coerceIn(0.08f, 1f)
            }
        } else {
            // Forme neutre discrète tant que le fichier n'a pas encore été analysé
            List(BAR_COUNT) { 0.24f }
        }
    }

    val speeds = remember { listOf(1.0f, 1.5f, 2.0f) }
    val currentSpeed = if (playerState.speed in speeds) playerState.speed else initialSpeed

    fun startOrToggle() {
        if (isDownloading) return
        if (isThisActive && !hasError) {
            val localFile = VoiceFiles.cachedAudioFile(context, messageId)
            if (localFile.exists() && localFile.length() > 0L) {
                VoicePlayer.toggle(context, messageId, localFile)
                if (!isPlaying) onStartedPlaying?.invoke()
                return
            }
            val raw = audioUrl?.trim().orEmpty()
            if (raw.isNotEmpty() && !raw.startsWith("http")) {
                val f = java.io.File(raw.removePrefix("file://"))
                if (f.exists()) {
                    VoicePlayer.toggle(context, messageId, f)
                    if (!isPlaying) onStartedPlaying?.invoke()
                    return
                }
            }
        }

        scope.launch {
            isDownloading = true
            downloadError = false
            val file = VoiceFiles.ensureLocalFile(context, messageId, audioUrl)
            isDownloading = false
            if (file == null) {
                downloadError = true
                onRetryFetch?.invoke()
                return@launch
            }
            if (extractedBars.isEmpty()) {
                val b = VoiceFiles.loadOrExtractBars(context, messageId, file, BAR_COUNT)
                if (b.isNotEmpty()) extractedBars = b
            }
            VoicePlayer.setSpeed(currentSpeed)
            val startMs = if (isDragging) (dragFraction * actualDurationMs).toLong() else 0L
            VoicePlayer.toggle(context, messageId, file, startMs)
            onStartedPlaying?.invoke()
        }
    }

    val showError = hasError || downloadError
    val barActiveColor = if (onOutgoingBubble) Color.White else c.secondary
    val barInactiveColor = if (onOutgoingBubble) Color.White.copy(alpha = 0.35f) else c.textMuted.copy(alpha = 0.35f)
    val playBg = when {
        showError -> c.danger
        onOutgoingBubble -> Color.White.copy(alpha = 0.22f)
        else -> c.secondary
    }
    val listenedColor = if (isListened) c.accent else c.secondary
    val thumbColor = when {
        onOutgoingBubble -> Color.White
        isLoveTheme -> c.accent
        else -> c.secondary
    }
    val timerColor = if (onOutgoingBubble) Color.White.copy(alpha = 0.88f) else c.textMuted
    val speedBg = if (onOutgoingBubble) Color.White.copy(alpha = 0.22f) else c.accentSoft
    val speedText = if (onOutgoingBubble) Color.White else c.accent

    val rawProgress = if (actualDurationMs > 0L) {
        (currentPositionMs.toFloat() / actualDurationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val displayedProgress = if (isDragging) dragFraction else rawProgress

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showAvatarBadge) {
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        (fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.8f)) togetherWith
                            (fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.8f))
                    },
                    label = "voice_avatar_speed_swap"
                ) { playing ->
                    if (playing) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(speedBg)
                                .clickable {
                                    val next = speeds[(speeds.indexOf(currentSpeed) + 1) % speeds.size]
                                    VoicePlayer.setSpeed(next)
                                    onSpeedChanged?.invoke(next)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when (currentSpeed) {
                                    1.5f -> "1,5x"
                                    2.0f -> "2x"
                                    else -> "1x"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = speedText
                            )
                        }
                    } else {
                        Box(modifier = Modifier.size(44.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .align(Alignment.Center)
                                    .clip(CircleShape)
                                    .background(if (onOutgoingBubble) Color.White.copy(alpha = 0.2f) else c.accentSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                var avatarFailed by remember(senderAvatarUrl) { mutableStateOf(false) }
                                if (senderAvatarUrl.isNotBlank() && !avatarFailed) {
                                    coil.compose.AsyncImage(
                                        model = senderAvatarUrl,
                                        contentDescription = "Photo de l'expéditeur",
                                        contentScale = ContentScale.Crop,
                                        onError = { avatarFailed = true },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = if (isSender) "Moi" else "❤",
                                        fontSize = if (isSender) 11.sp else 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (onOutgoingBubble) Color.White else c.accent
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(listenedColor)
                                    .border(1.5.dp, if (onOutgoingBubble) Color(0xFF5A37B8) else c.surfaceElevated, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = if (isListened) "Vocal écouté" else "Vocal non écouté",
                                    tint = Color.White,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        // Bouton Lecture / Pause 44 dp (zone tactile >= 48 dp)
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(44.dp)
                .clip(CircleShape)
                .background(playBg)
                .clickable { startOrToggle() },
            contentAlignment = Alignment.Center
        ) {
            when {
                isDownloading -> CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
                showError -> Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Réessayer la lecture",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                else -> Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Mettre en pause" else "Lire la note vocale",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // 44 barres dessinées dans un seul Canvas + curseur + durée/heure
        Column(modifier = Modifier.weight(1f)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .pointerInput(messageId, actualDurationMs) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            if (isThisActive) {
                                VoicePlayer.seekTo((frac * actualDurationMs).toLong())
                            } else {
                                dragFraction = frac
                            }
                        }
                    }
                    .pointerInput(messageId, actualDurationMs) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                dragFraction = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                dragFraction = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                if (isThisActive) {
                                    VoicePlayer.seekTo((dragFraction * actualDurationMs).toLong())
                                }
                                isDragging = false
                            },
                            onDragCancel = { isDragging = false }
                        )
                    }
            ) {
                val barW = 3.dp.toPx().coerceAtMost(size.width / (BAR_COUNT * 1.3f))
                val step = if (BAR_COUNT > 1) (size.width - barW) / (BAR_COUNT - 1) else 0f
                val corner = CornerRadius(barW / 2f, barW / 2f)
                val centerY = size.height / 2f

                for (i in 0 until BAR_COUNT) {
                    val frac = i.toFloat() / (BAR_COUNT - 1).coerceAtLeast(1)
                    val amp = bars[i]
                    val h = (size.height * 0.86f * amp).coerceAtLeast(barW * 1.2f)
                    val x = i * step
                    drawRoundRect(
                        color = if (frac <= displayedProgress) barActiveColor else barInactiveColor,
                        topLeft = Offset(x, centerY - h / 2f),
                        size = Size(barW, h),
                        cornerRadius = corner
                    )
                }

                // Curseur de lecture (rond ou petit cœur sur thème love)
                val thumbX = (displayedProgress * size.width).coerceIn(5.dp.toPx(), size.width - 5.dp.toPx())
                if (isLoveTheme) {
                    val s = 11.dp.toPx()
                    val top = centerY - s * 0.22f
                    val heart = Path().apply {
                        moveTo(thumbX, centerY + s * 0.45f)
                        cubicTo(thumbX - s * 0.75f, centerY - s * 0.02f, thumbX - s * 0.45f, centerY - s * 0.62f, thumbX, top)
                        cubicTo(thumbX + s * 0.45f, centerY - s * 0.62f, thumbX + s * 0.75f, centerY - s * 0.02f, thumbX, centerY + s * 0.45f)
                        close()
                    }
                    drawPath(heart, color = thumbColor)
                } else {
                    drawCircle(
                        color = thumbColor,
                        radius = 5.dp.toPx(),
                        center = Offset(thumbX, centerY)
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val previewMs = if (isDragging) (dragFraction * actualDurationMs).toLong() else currentPositionMs
                val shownSecs = if (isPlaying || currentPositionMs > 0L || isDragging) {
                    (previewMs / 1000L).toInt()
                } else {
                    (actualDurationMs / 1000L).toInt().coerceAtLeast(1)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(listenedColor)
                    )
                    Text(
                        text = String.format("%d:%02d", shownSecs / 60, shownSecs % 60),
                        fontSize = 11.sp,
                        color = timerColor,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                if (metaContent != null) {
                    metaContent()
                }
            }
        }
    }
}
