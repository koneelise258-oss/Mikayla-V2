package com.example.mikayala.ui.components

import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.theme.MikayalaColors
import kotlinx.coroutines.delay
import java.io.File

/**
 * Lecteur audio de note vocale façon WhatsApp avec waveform interactive :
 * - Tap ou glissement horizontal (scrubbing) sur la waveform avec curseur rond animé
 * - Coordination globale : une seule lecture active à la fois dans l'application
 * - Maintien du MediaPlayer lors de la pause pour reprise exacte
 * - Libération rigoureuse des ressources (onDispose, erreurs, changement d'URL)
 * - Vitesse de lecture dynamique (1x, 1.5x, 2x)
 * - Badge avatar/micro et emplacement méta (heure + accusés) intégrables dans la bulle
 */
@Composable
fun VoicePlayerWaveform(
    durationSeconds: Int,
    isSender: Boolean,
    audioUrl: String? = null,
    amplitudes: List<Float>? = null,
    onRetryFetch: (() -> Unit)? = null,
    onOutgoingBubble: Boolean = false,
    senderAvatarUrl: String = "",
    showAvatarBadge: Boolean = false,
    metaContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var isPlaying by remember { mutableStateOf(false) }
    var isPrepared by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var hasError by remember { mutableStateOf(false) }

    var currentPositionMs by remember { mutableIntStateOf(0) }
    var actualDurationMs by remember(durationSeconds) { mutableIntStateOf((durationSeconds.coerceAtLeast(1)) * 1000) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    var activeMediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    val speeds = listOf(1.0f, 1.5f, 2.0f)

    val currentlyPlayingGlobal by VoicePlaybackCoordinator.currentlyPlayingUrl.collectAsState()
    LaunchedEffect(currentlyPlayingGlobal) {
        val activeGlobal = currentlyPlayingGlobal
        if (activeGlobal != null && activeGlobal != audioUrl && isPlaying) {
            try {
                activeMediaPlayer?.pause()
                currentPositionMs = activeMediaPlayer?.currentPosition ?: currentPositionMs
            } catch (_: Exception) {}
            isPlaying = false
        }
    }

    DisposableEffect(audioUrl) {
        onDispose {
            val playerToRelease = activeMediaPlayer
            activeMediaPlayer = null
            isPrepared = false
            isPlaying = false
            isLoading = false
            currentPositionMs = 0

            audioUrl?.let { VoicePlaybackCoordinator.notifyStopped(it) }

            if (playerToRelease != null) {
                try {
                    if (playerToRelease.isPlaying) {
                        playerToRelease.stop()
                    }
                } catch (_: Exception) {}
                try {
                    playerToRelease.reset()
                    playerToRelease.release()
                } catch (_: Exception) {}
            }
        }
    }

    fun pausePlayback() {
        val player = activeMediaPlayer
        try {
            player?.pause()
            currentPositionMs = player?.currentPosition ?: currentPositionMs
        } catch (_: Exception) {}
        isPlaying = false
        audioUrl?.let { VoicePlaybackCoordinator.notifyStopped(it) }
    }

    fun seekToPosition(targetMs: Int) {
        val clamped = targetMs.coerceIn(0, actualDurationMs)
        currentPositionMs = clamped
        val player = activeMediaPlayer
        if (player != null && isPrepared) {
            try {
                player.seekTo(clamped)
            } catch (_: Exception) {}
        }
    }

    fun startOrResumePlayback() {
        if (isLoading) return

        val urlStr = audioUrl?.trim()
        if (urlStr.isNullOrEmpty()) {
            hasError = true
            onRetryFetch?.invoke()
            return
        }

        VoicePlaybackCoordinator.requestPlay(urlStr)

        val existing = activeMediaPlayer
        if (existing != null && isPrepared) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    try {
                        existing.playbackParams = existing.playbackParams.setSpeed(playbackSpeed)
                    } catch (e: Exception) {
                        Log.w("VoicePlayer", "Failed to update speed: ${e.message}")
                    }
                }
                if (currentPositionMs > 0 && currentPositionMs < actualDurationMs) {
                    existing.seekTo(currentPositionMs)
                }
                existing.start()
                isPlaying = true
                hasError = false
            } catch (e: Exception) {
                Log.e("VoicePlayer", "Resume error: ${e.message}")
                hasError = true
                VoicePlaybackCoordinator.notifyStopped(urlStr)
            }
            return
        }

        try {
            isLoading = true
            hasError = false

            existing?.let { old ->
                try { old.reset(); old.release() } catch (_: Exception) {}
            }
            activeMediaPlayer = null

            val player = MediaPlayer()

            if (urlStr.startsWith("http://") || urlStr.startsWith("https://") ||
                urlStr.startsWith("content://") || urlStr.startsWith("file://")
            ) {
                player.setDataSource(context, Uri.parse(urlStr))
            } else {
                val file = File(urlStr)
                if (file.exists()) {
                    player.setDataSource(file.absolutePath)
                } else {
                    player.setDataSource(context, Uri.parse(urlStr))
                }
            }

            player.setOnPreparedListener { mp ->
                if (activeMediaPlayer !== mp) {
                    try { mp.release() } catch (_: Exception) {}
                    return@setOnPreparedListener
                }
                isPrepared = true
                isLoading = false
                val dur = mp.duration
                if (dur > 0) {
                    actualDurationMs = dur
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    try {
                        mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
                    } catch (e: Exception) {
                        Log.w("VoicePlayer", "Failed to set initial speed: ${e.message}")
                    }
                }
                if (currentPositionMs > 0 && currentPositionMs < actualDurationMs) {
                    mp.seekTo(currentPositionMs)
                }
                mp.start()
                isPlaying = true
            }

            player.setOnCompletionListener {
                isPlaying = false
                currentPositionMs = 0
                try {
                    it.seekTo(0)
                } catch (_: Exception) {}
                VoicePlaybackCoordinator.notifyStopped(urlStr)
            }

            player.setOnErrorListener { mp, what, extra ->
                Log.e("VoicePlayer", "MediaPlayer playback error: what=$what, extra=$extra")
                isPlaying = false
                isLoading = false
                isPrepared = false
                hasError = true
                try {
                    mp.reset()
                    mp.release()
                } catch (_: Exception) {}
                if (activeMediaPlayer === mp) {
                    activeMediaPlayer = null
                }
                VoicePlaybackCoordinator.notifyStopped(urlStr)
                onRetryFetch?.invoke()
                true
            }

            activeMediaPlayer = player
            player.prepareAsync()
        } catch (e: Exception) {
            Log.e("VoicePlayer", "Init MediaPlayer failed for $urlStr: ${e.message}", e)
            isLoading = false
            isPlaying = false
            hasError = true
            activeMediaPlayer?.let { try { it.release() } catch (_: Exception) {} }
            activeMediaPlayer = null
            VoicePlaybackCoordinator.notifyStopped(urlStr)
            onRetryFetch?.invoke()
        }
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (isPlaying) {
                val player = activeMediaPlayer
                if (player != null && isPrepared && !isDragging) {
                    try {
                        if (player.isPlaying) {
                            currentPositionMs = player.currentPosition
                        }
                    } catch (_: Exception) {}
                }
                delay(50)
            }
        }
    }

    val barCount = 30
    val waveHeights: List<Dp> = remember(amplitudes, durationSeconds) {
        if (!amplitudes.isNullOrEmpty()) {
            val src = amplitudes
            List(barCount) { i ->
                val srcIdx = ((i.toFloat() / barCount.toFloat()) * src.size).toInt().coerceIn(0, src.size - 1)
                val amp = src[srcIdx].coerceIn(0f, 1f)
                (5 + (amp * 17)).toInt().dp
            }
        } else {
            val basePattern = listOf(
                0.28f, 0.48f, 0.76f, 0.54f, 0.92f, 0.60f, 0.98f, 0.72f,
                0.44f, 0.68f, 0.84f, 0.94f, 0.56f, 0.78f, 0.88f, 0.48f,
                0.70f, 0.94f, 0.62f, 0.82f, 0.52f, 0.74f, 0.96f, 0.58f,
                0.80f, 0.46f, 0.64f, 0.50f, 0.36f, 0.26f
            )
            List(barCount) { i ->
                val factor = basePattern.getOrElse(i) { 0.5f }
                (5 + (factor * 17)).toInt().dp
            }
        }
    }

    val c = MikayalaColors
    val activeAccent = when {
        hasError -> c.danger
        onOutgoingBubble -> Color.White
        else -> c.secondary
    }
    val playBtnBg = when {
        hasError -> c.danger
        onOutgoingBubble -> Color.White.copy(alpha = 0.22f)
        else -> c.secondary
    }
    val playBtnIconTint = Color.White
    val barInactive = when {
        onOutgoingBubble -> Color.White.copy(alpha = 0.32f)
        else -> c.textMuted.copy(alpha = 0.34f)
    }
    val barActive = when {
        onOutgoingBubble -> Color.White
        else -> c.secondary
    }
    val thumbColor = when {
        onOutgoingBubble -> Color(0xFF6EE7B7)
        else -> c.secondary
    }
    val timerColor = if (onOutgoingBubble) Color.White.copy(alpha = 0.84f) else c.textMuted
    val speedBg = if (onOutgoingBubble) Color.White.copy(alpha = 0.18f) else c.accentSoft
    val speedText = if (onOutgoingBubble) Color.White else c.accent

    val rawProgress = if (actualDurationMs > 0) {
        (currentPositionMs.toFloat() / actualDurationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val displayedProgress = if (isDragging) dragFraction else rawProgress

    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.38f else if (isPlaying) 1.1f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "voice_thumb_scale"
    )
    val playScale by animateFloatAsState(
        targetValue = if (isPlaying) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 350f),
        label = "voice_play_scale"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Optional WhatsApp Avatar + Mic Badge on incoming / outgoing voice bubble
        if (showAvatarBadge) {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (onOutgoingBubble) Color.White.copy(alpha = 0.18f) else c.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    var avatarLoadFailed by remember(senderAvatarUrl) { mutableStateOf(false) }
                    if (senderAvatarUrl.isNotBlank() && !avatarLoadFailed) {
                        coil.compose.AsyncImage(
                            model = senderAvatarUrl,
                            contentDescription = "Avatar",
                            contentScale = ContentScale.Crop,
                            onError = { avatarLoadFailed = true },
                            onSuccess = { avatarLoadFailed = false },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = if (isSender) "Moi" else "💞",
                            fontSize = if (isSender) 11.sp else 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (onOutgoingBubble) Color.White else c.accent
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(if (isPlaying) thumbColor else c.accent)
                        .border(1.5.dp, if (onOutgoingBubble) Color(0xFF5A37B8) else c.surfaceElevated, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
        }

        // Play / Pause / Loading / Retry Circle
        Box(
            modifier = Modifier
                .size(40.dp)
                .graphicsLayer {
                    scaleX = playScale
                    scaleY = playScale
                }
                .clip(CircleShape)
                .background(playBtnBg)
                .clickable {
                    when {
                        hasError -> {
                            hasError = false
                            onRetryFetch?.invoke()
                            startOrResumePlayback()
                        }
                        isPlaying -> pausePlayback()
                        else -> startOrResumePlayback()
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = playBtnIconTint,
                        strokeWidth = 2.dp
                    )
                }
                hasError -> {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Réessayer la lecture",
                        tint = playBtnIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                else -> {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            (fadeIn(tween(120)) + scaleIn(tween(140), initialScale = 0.78f)) togetherWith
                                (fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.78f))
                        },
                        label = "voice_play_pause_anim"
                    ) { playing ->
                        Icon(
                            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Mettre en pause" else "Lire la note vocale",
                            tint = playBtnIconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        // Interactive Waveform + Scrubber Dot + Timer / Speed / Meta
        Column(modifier = Modifier.weight(1f)) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .pointerInput(actualDurationMs) {
                        detectTapGestures { offset ->
                            val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val targetMs = (fraction * actualDurationMs).toInt()
                            seekToPosition(targetMs)
                        }
                    }
                    .pointerInput(actualDurationMs) {
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                isDragging = true
                                dragFraction = (startOffset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                val targetMs = (dragFraction * actualDurationMs).toInt()
                                seekToPosition(targetMs)
                                isDragging = false
                            },
                            onDragCancel = {
                                isDragging = false
                            }
                        )
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                val trackWidthPx = with(density) { maxWidth.toPx() }
                val thumbSizePx = with(density) { 10.dp.toPx() }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0 until barCount) {
                        val barFraction = i.toFloat() / barCount.toFloat()
                        val isPast = barFraction <= displayedProgress
                        val renderedHeight = waveHeights[i]

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(renderedHeight)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (isPast) barActive else barInactive)
                        )
                    }
                }

                // WhatsApp-style sliding scrubber dot
                val thumbX = ((trackWidthPx - thumbSizePx) * displayedProgress).coerceAtLeast(0f)
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = thumbX
                            scaleX = thumbScale
                            scaleY = thumbScale
                        }
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(thumbColor)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val previewMs = if (isDragging) (dragFraction * actualDurationMs).toInt() else currentPositionMs
                val currentSecs = previewMs / 1000
                val totalSecs = (actualDurationMs / 1000).coerceAtLeast(durationSeconds).coerceAtLeast(1)

                val displayTime = if (isPlaying || currentPositionMs > 0 || isDragging) {
                    String.format("%02d:%02d", currentSecs / 60, currentSecs % 60)
                } else {
                    String.format("%02d:%02d", totalSecs / 60, totalSecs % 60)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayTime,
                        fontSize = 11.sp,
                        color = timerColor,
                        fontWeight = FontWeight.Medium,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )

                    // Compact Speed Chip (1x, 1.5x, 2x)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = speedBg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val nextIdx = (speeds.indexOf(playbackSpeed) + 1) % speeds.size
                                val newSpeed = speeds[nextIdx]
                                playbackSpeed = newSpeed
                                val player = activeMediaPlayer
                                if (player != null && isPrepared && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    try {
                                        player.playbackParams = player.playbackParams.setSpeed(newSpeed)
                                    } catch (_: Exception) {
                                        try {
                                            player.playbackParams = PlaybackParams().setSpeed(newSpeed)
                                        } catch (_: Exception) {}
                                    }
                                }
                            }
                    ) {
                        Text(
                            text = "${if (playbackSpeed == 1.0f) "1" else if (playbackSpeed == 1.5f) "1.5" else "2"}x",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = speedText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                if (metaContent != null) {
                    metaContent()
                }
            }
        }
    }
}
