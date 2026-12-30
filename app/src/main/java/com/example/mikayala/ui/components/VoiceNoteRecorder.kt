package com.example.mikayala.ui.components

import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.ui.chat.AutoCapitalize
import com.example.mikayala.ui.chat.ChatInputState
import com.example.mikayala.ui.icons.AppleSvgIcons
import com.example.mikayala.util.VoicePlayer
import com.example.mikayala.utils.VoiceNoteManager
import com.example.mikayala.utils.VoiceNoteState
import java.io.File

/**
 * Barre de saisie et enregistreur de note vocale façon WhatsApp :
 * - Aucune animation infinie créée au repos (uniquement pendant l'enregistrement).
 * - Support TextFieldValue pour insertion au curseur et suppression d'émoji entier.
 * - Pause automatique du VoicePlayer au démarrage de l'enregistrement.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VoiceNoteRecorder(
    manager: VoiceNoteManager,
    input: ChatInputState,
    onKeyboardMedia: (Uri, String, Any) -> Unit,
    inputFocusRequester: FocusRequester,
    onSendText: () -> Unit,
    onSendVoiceNote: (File, Int) -> Unit,
    onRequestRecordPermission: () -> Unit,
    hasRecordPermission: () -> Boolean,
    onAttachmentClick: () -> Unit,
    onCameraClick: () -> Unit,
    onEmojiClick: () -> Unit,
    showEmojiBar: Boolean,
    onInputFocused: () -> Unit = {},
    modifier: Modifier = Modifier,
    enterIsSend: Boolean = false,
    onSendTextLongClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val c = MikayalaColors

    val recordingState by manager.recordingState.collectAsState()
    val durationSeconds by manager.durationSeconds.collectAsState()
    val liveAmplitudes by manager.liveAmplitudes.collectAsState()

    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val cancelThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }
    val lockThresholdPx = remember(density) { with(density) { 85.dp.toPx() } }

    val micButtonScale by animateFloatAsState(
        targetValue = if (recordingState == VoiceNoteState.RECORDING) 1.24f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "mic_button_scale"
    )
    val capsuleBorderColor by animateColorAsState(
        targetValue = when (recordingState) {
            VoiceNoteState.RECORDING -> c.danger.copy(alpha = 0.62f)
            VoiceNoteState.LOCKED, VoiceNoteState.PAUSED -> c.secondary.copy(alpha = 0.58f)
            else -> c.borderStrong.copy(alpha = 0.72f)
        },
        animationSpec = tween(220),
        label = "capsule_border"
    )

    val hasText by remember(input) { derivedStateOf { input.field.text.isNotBlank() } }

    val currentOnSendVoiceNote by rememberUpdatedState(onSendVoiceNote)
    val currentOnSendText by rememberUpdatedState(onSendText)
    val currentOnMedia by rememberUpdatedState(onKeyboardMedia)
    val currentHasRecordPermission by rememberUpdatedState(hasRecordPermission)
    val currentOnRequestRecordPermission by rememberUpdatedState(onRequestRecordPermission)

    val receiver = remember {
        ReceiveContentListener { content ->
            if (!content.hasMediaType(MediaType.Image)) content
            else {
                val desc = content.clipMetadata.clipDescription
                val mime = if (desc.mimeTypeCount > 0) desc.getMimeType(0) else "image/webp"
                content.consume { item ->
                    val uri = item.uri
                    // « content » est transmis pour garder l'autorisation de lecture pendant la copie
                    if (uri != null) {
                        currentOnMedia(uri, mime, content)
                        true
                    } else {
                        false
                    }
                }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Surface(
            color = c.surfaceElevated,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(if (recordingState != VoiceNoteState.IDLE) 1.dp else 0.5.dp, capsuleBorderColor),
            shadowElevation = if (recordingState != VoiceNoteState.IDLE) 4.dp else 1.dp,
            modifier = Modifier.weight(1f)
        ) {
            AnimatedContent(
                targetState = when (recordingState) {
                    VoiceNoteState.IDLE -> 0
                    VoiceNoteState.RECORDING -> 1
                    VoiceNoteState.LOCKED, VoiceNoteState.PAUSED -> 2
                },
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(AppleMotion.snappySpring(), initialScale = 0.96f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.97f))
                },
                label = "recorder_bar_state"
            ) { mode ->
                when (mode) {
                    0 -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            IconButton(
                                onClick = onEmojiClick,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("chat_emoji_button")
                            ) {
                                Icon(
                                    imageVector = if (showEmojiBar) Icons.Rounded.Keyboard else AppleSvgIcons.Emoji,
                                    contentDescription = if (showEmojiBar) "Clavier" else "Émojis et stickers",
                                    tint = if (showEmojiBar) c.secondary else c.textSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            BasicTextField(
                                state = input.field,
                                inputTransformation = AutoCapitalize,
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(inputFocusRequester)
                                    .contentReceiver(receiver)
                                    .onFocusChanged { if (it.isFocused) onInputFocused() }
                                    .testTag("chat_message_input"),
                                textStyle = LocalTextStyle.current.copy(
                                    fontSize = 16.sp,
                                    lineHeight = 21.sp,
                                    color = c.textPrimary
                                ),
                                cursorBrush = SolidColor(c.accent),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = if (enterIsSend) ImeAction.Send else ImeAction.Default
                                ),
                                onKeyboardAction = { default ->
                                    if (enterIsSend) {
                                        if (input.text.isNotBlank()) currentOnSendText()
                                    } else {
                                        default()
                                    }
                                },
                                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 6),
                                decorator = { inner ->
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .padding(horizontal = 4.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (input.field.text.isEmpty()) Text("Message", color = c.textMuted, fontSize = 16.sp)
                                        inner()
                                    }
                                }
                            )

                            IconButton(
                                onClick = onAttachmentClick,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("chat_attachment_trombone_button")
                            ) {
                                Icon(
                                    imageVector = AppleSvgIcons.Paperclip,
                                    contentDescription = "Pièces jointes et jeux",
                                    tint = c.textSecondary,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .rotate(-35f)
                                )
                            }

                            IconButton(
                                onClick = onCameraClick,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("chat_camera_quick_button")
                            ) {
                                Icon(
                                    imageVector = AppleSvgIcons.Camera,
                                    contentDescription = "Caméra",
                                    tint = c.accent,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    1 -> {
                        val cancelProgress = (-dragOffsetX / cancelThresholdPx).coerceIn(0f, 1f)
                        ActiveRecordingBar(
                            durationSeconds = durationSeconds,
                            liveAmplitudes = liveAmplitudes,
                            dragOffsetX = dragOffsetX,
                            cancelThresholdPx = cancelThresholdPx,
                            cancelProgress = cancelProgress
                        )
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (recordingState == VoiceNoteState.PAUSED) {
                                    VoicePlayerWaveform(
                                        durationSeconds = durationSeconds.coerceAtLeast(1),
                                        isSender = true,
                                        messageId = "voice_preview_local",
                                        audioUrl = manager.getCurrentFilePath(),
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    RecordingDotPulse(sizeDp = 8f)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = String.format("%02d:%02d", durationSeconds / 60, durationSeconds % 60),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = c.textPrimary,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    VoiceLiveWaveformCanvas(
                                        amplitudes = liveAmplitudes,
                                        barCount = 24,
                                        barColor = c.secondary,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(24.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(
                                    onClick = {
                                        VoicePlayer.stop()
                                        manager.cancelRecording()
                                        Toast.makeText(context, "Enregistrement annulé", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = AppleSvgIcons.Trash,
                                        contentDescription = "Supprimer",
                                        tint = c.danger,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = if (recordingState == VoiceNoteState.PAUSED) c.secondarySoft else c.danger.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (recordingState == VoiceNoteState.PAUSED) {
                                                VoicePlayer.pause()
                                                manager.resumeRecording()
                                            } else {
                                                manager.pauseRecording()
                                            }
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (recordingState == VoiceNoteState.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                            contentDescription = if (recordingState == VoiceNoteState.PAUSED) "Reprendre" else "Pause",
                                            tint = if (recordingState == VoiceNoteState.PAUSED) c.secondary else c.danger,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = if (recordingState == VoiceNoteState.PAUSED) "En pause" else "Mains libres",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.textMuted,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(contentAlignment = Alignment.BottomCenter) {
            val isLockThresholdMet = dragOffsetY < -lockThresholdPx
            val rawLockProgress = (-dragOffsetY / lockThresholdPx).coerceIn(0f, 1f)
            val lockProgress by animateFloatAsState(
                targetValue = rawLockProgress,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
                label = "lock_progress"
            )
            val latestLevel = (liveAmplitudes.lastOrNull() ?: 0.25f).coerceIn(0.1f, 1f)
            val smoothMicLevel by animateFloatAsState(
                targetValue = latestLevel,
                animationSpec = tween(90),
                label = "mic_ring_level"
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = recordingState == VoiceNoteState.RECORDING,
                enter = fadeIn(tween(160)) + slideInVertically(AppleMotion.bouncySpring()) { it / 2 } + scaleIn(AppleMotion.bouncySpring(), initialScale = 0.85f),
                exit = fadeOut(tween(120)) + slideOutVertically(tween(140)) { it / 3 }
            ) {
                LockPillOverlay(isLockThresholdMet = isLockThresholdMet, lockProgress = lockProgress)
            }

            if (recordingState == VoiceNoteState.RECORDING) {
                RecordingMicHalos(smoothMicLevel = smoothMicLevel)
            }

            Surface(
                shape = CircleShape,
                color = Color.Transparent,
                shadowElevation = if (recordingState == VoiceNoteState.RECORDING) 8.dp else 2.dp,
                modifier = Modifier
                    .size(48.dp)
                    .graphicsLayer {
                        scaleX = micButtonScale
                        scaleY = micButtonScale
                    }
                    .testTag("chat_send_or_mic_button")
                    .then(
                        if (!hasText) {
                            Modifier.pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val state = manager.recordingState.value

                                    if (state == VoiceNoteState.LOCKED || state == VoiceNoteState.PAUSED) {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
                                                VoicePlayer.stop()
                                                val (file, secs) = manager.stopAndGetResult()
                                                if (file != null && file.length() > 0) {
                                                    currentOnSendVoiceNote(file, secs)
                                                } else {
                                                    Toast.makeText(context, "Erreur d'enregistrement", Toast.LENGTH_SHORT).show()
                                                }
                                                break
                                            }
                                        }
                                        return@awaitEachGesture
                                    }

                                    if (state != VoiceNoteState.IDLE) return@awaitEachGesture

                                    if (!currentHasRecordPermission()) {
                                        currentOnRequestRecordPermission()
                                        return@awaitEachGesture
                                    }

                                    // Met en pause la lecture audio avant d'enregistrer
                                    VoicePlayer.pause()

                                    val downTime = System.currentTimeMillis()
                                    val started = manager.startRecording()
                                    if (!started) {
                                        Toast.makeText(context, "Impossible de démarrer le micro", Toast.LENGTH_SHORT).show()
                                        return@awaitEachGesture
                                    }

                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    dragOffsetX = 0f
                                    dragOffsetY = 0f
                                    var isCancelled = false
                                    var isLocked = false

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        change.consume()

                                        val dx = change.position.x - down.position.x
                                        val dy = change.position.y - down.position.y

                                        dragOffsetX = dx.coerceAtMost(0f)
                                        dragOffsetY = dy.coerceAtMost(0f)

                                        if (dx < -cancelThresholdPx && !isLocked && !isCancelled) {
                                            isCancelled = true
                                            manager.cancelRecording()
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            Toast.makeText(context, "Enregistrement annulé", Toast.LENGTH_SHORT).show()
                                            break
                                        }

                                        if (dy < -lockThresholdPx && !isLocked && !isCancelled) {
                                            isLocked = true
                                            manager.lockRecording()
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            break
                                        }
                                    }

                                    dragOffsetX = 0f
                                    dragOffsetY = 0f

                                    if (!isCancelled && !isLocked && manager.recordingState.value != VoiceNoteState.LOCKED) {
                                        val durationMs = System.currentTimeMillis() - downTime
                                        if (durationMs >= 800) {
                                            val (file, secs) = manager.stopAndGetResult()
                                            if (file != null && file.length() > 0) {
                                                currentOnSendVoiceNote(file, secs)
                                            } else {
                                                Toast.makeText(context, "Erreur d'enregistrement", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            manager.cancelRecording()
                                            Toast.makeText(context, "Maintenez le micro pour enregistrer", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        } else Modifier
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            when {
                                recordingState == VoiceNoteState.RECORDING -> SolidColor(c.danger)
                                recordingState == VoiceNoteState.LOCKED || recordingState == VoiceNoteState.PAUSED -> SolidColor(c.accent)
                                else -> SolidColor(c.secondary)
                            }
                        )
                        .then(
                            if (hasText) {
                                Modifier.combinedClickable(
                                    onClick = { currentOnSendText() },
                                    onLongClick = onSendTextLongClick?.let { cb ->
                                        {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            cb()
                                        }
                                    }
                                )
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = hasText || recordingState == VoiceNoteState.LOCKED || recordingState == VoiceNoteState.PAUSED,
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(AppleMotion.bouncySpring(), initialScale = 0.72f)) togetherWith
                                (fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.78f))
                        },
                        label = "send_mic_icon"
                    ) { isSend ->
                        Icon(
                            imageVector = if (isSend) AppleSvgIcons.Send else AppleSvgIcons.Mic,
                            contentDescription = if (isSend) "Envoyer" else "Note vocale",
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingDotPulse(sizeDp: Float) {
    val c = MikayalaColors
    val transition = rememberInfiniteTransition(label = "rec_dot_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(tween(550, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse_scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse_alpha"
    )
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .graphicsLayer {
                scaleX = pulseScale
                scaleY = pulseScale
                alpha = pulseAlpha
            }
            .clip(CircleShape)
            .background(c.danger)
    )
}

@Composable
private fun ActiveRecordingBar(
    durationSeconds: Int,
    liveAmplitudes: List<Float>,
    dragOffsetX: Float,
    cancelThresholdPx: Float,
    cancelProgress: Float
) {
    val c = MikayalaColors
    val transition = rememberInfiniteTransition(label = "rec_slide_cue")
    val slideCueOffset by transition.animateFloat(
        initialValue = 0f,
        targetValue = -8f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "slide_cancel_cue"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RecordingDotPulse(sizeDp = 10f)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = String.format("%02d:%02d", durationSeconds / 60, durationSeconds % 60),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = c.textPrimary,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
        Spacer(modifier = Modifier.width(10.dp))
        VoiceLiveWaveformCanvas(
            amplitudes = liveAmplitudes,
            barCount = 18,
            barColor = c.danger,
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.graphicsLayer {
                translationX = dragOffsetX.coerceIn(-cancelThresholdPx, 0f) + slideCueOffset * (1f - cancelProgress)
                alpha = (1f - cancelProgress * 0.7f).coerceIn(0.25f, 1f)
            }
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = null,
                tint = if (cancelProgress > 0.65f) c.danger else c.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (cancelProgress > 0.75f) "Relâcher" else "Glisser pour annuler",
                fontSize = 11.sp,
                color = if (cancelProgress > 0.65f) c.danger else c.textSecondary,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LockPillOverlay(isLockThresholdMet: Boolean, lockProgress: Float) {
    val c = MikayalaColors
    val density = LocalDensity.current
    val transition = rememberInfiniteTransition(label = "lock_arrow_bob")
    val lockArrowBob by transition.animateFloat(
        initialValue = 0f,
        targetValue = -4f,
        animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob"
    )
    AppleGlassSurface(
        shape = RoundedCornerShape(22.dp),
        tintColor = c.modal,
        alpha = if (c.isDark) 0.86f else 0.94f,
        borderColor = if (isLockThresholdMet) c.accent else null,
        borderWidth = if (isLockThresholdMet) 1.dp else 0.65.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
            .graphicsLayer {
                val baseUp = with(density) { (-68).dp.toPx() }
                val dragPull = -lockProgress * with(density) { 14.dp.toPx() }
                translationY = baseUp + dragPull
            }
            .padding(bottom = 6.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = if (isLockThresholdMet) AppleSvgIcons.LockOpen else AppleSvgIcons.Lock,
                contentDescription = "Verrouiller",
                tint = if (isLockThresholdMet) c.accent else c.secondary,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = null,
                tint = if (isLockThresholdMet) c.accent else c.textMuted,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { translationY = lockArrowBob }
            )
            Text(
                text = if (isLockThresholdMet) "Relâcher" else "Verrouiller",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isLockThresholdMet) c.accent else c.textSecondary
            )
        }
    }
}

@Composable
private fun RecordingMicHalos(smoothMicLevel: Float) {
    val c = MikayalaColors
    val transition = rememberInfiniteTransition(label = "mic_halo_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(tween(550, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550, easing = LinearEasing), RepeatMode.Reverse),
        label = "alpha"
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                val s = 1.48f + smoothMicLevel * 0.48f + (pulseScale - 1f) * 0.35f
                scaleX = s
                scaleY = s
                alpha = (0.28f * pulseAlpha).coerceIn(0f, 0.4f)
            }
            .clip(CircleShape)
            .background(c.danger)
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                val s = 1.28f + smoothMicLevel * 0.28f
                scaleX = s
                scaleY = s
                alpha = 0.24f
            }
            .clip(CircleShape)
            .background(c.danger)
    )
}

@Composable
private fun VoiceLiveWaveformCanvas(
    amplitudes: List<Float>,
    barCount: Int,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    val smoothed = remember(barCount) { FloatArray(barCount) { 0.20f } }
    val renderTick = remember { mutableFloatStateOf(0f) }
    val latestAmps by rememberUpdatedState(amplitudes)

    LaunchedEffect(barCount) {
        var lastMs = 0L
        while (true) {
            withFrameMillis { frameMs ->
                val dt = if (lastMs == 0L) 16f else (frameMs - lastMs).coerceIn(4L, 50L).toFloat()
                lastMs = frameMs
                val factor = (dt / 75f).coerceIn(0.12f, 0.55f)
                val targetList = latestAmps.takeLast(barCount)
                val offset = barCount - targetList.size
                for (i in 0 until barCount) {
                    val raw = if (i >= offset) targetList[i - offset] else 0.16f
                    val target = (0.20f + raw * 0.80f).coerceIn(0.16f, 1f)
                    smoothed[i] = smoothed[i] + (target - smoothed[i]) * factor
                }
                renderTick.floatValue = frameMs.toFloat()
            }
        }
    }

    Canvas(modifier = modifier) {
        @Suppress("UNUSED_VARIABLE")
        val tick = renderTick.floatValue
        val gap = 2.5.dp.toPx()
        val totalGap = gap * (barCount - 1)
        val barWidth = ((size.width - totalGap) / barCount).coerceAtLeast(2.dp.toPx())
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val centerY = size.height / 2f

        for (i in 0 until barCount) {
            val ratio = smoothed[i]
            val barH = (size.height * ratio).coerceAtLeast(barWidth)
            val x = i * (barWidth + gap)
            val isTrailing = i >= barCount - 3
            val alpha = if (isTrailing) 0.95f else (0.48f + 0.42f * ratio)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        barColor.copy(alpha = alpha),
                        barColor.copy(alpha = alpha * 0.72f)
                    )
                ),
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(barWidth, barH),
                cornerRadius = radius
            )
        }
    }
}
