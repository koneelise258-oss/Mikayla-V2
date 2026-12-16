package com.example.mikayala.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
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
import com.example.mikayala.ui.icons.AppleSvgIcons
import com.example.mikayala.utils.VoiceNoteManager
import com.example.mikayala.utils.VoiceNoteState
import java.io.File

/**
 * Barre de saisie et enregistreur de note vocale reproduisant fidèlement
 * l'ergonomie et les animations de WhatsApp :
 * 1. Appui long sur le micro pour démarrer instantanément (zoom élastique + halo)
 * 2. Glisser vers la gauche pour annuler avec glissière et chevrons animés
 * 3. Glisser vers le haut pour verrouiller en mode mains libres (Pause, Aperçu, Supprimer, Envoyer)
 * 4. Relâcher pour envoyer automatiquement
 * 5. Waveform animée en temps réel sur GPU via graphicsLayer
 */
@Composable
fun VoiceNoteRecorder(
    manager: VoiceNoteManager,
    textInput: String,
    onTextInputChange: (String) -> Unit,
    onSendText: () -> Unit,
    onSendVoiceNote: (File, Int) -> Unit,
    onRequestRecordPermission: () -> Unit,
    hasRecordPermission: () -> Boolean,
    onAttachmentClick: () -> Unit,
    onCameraClick: () -> Unit,
    onEmojiClick: () -> Unit,
    showEmojiBar: Boolean,
    modifier: Modifier = Modifier,
    /** Paramètres > Discussions > « Touche Entrée pour envoyer ». */
    enterIsSend: Boolean = false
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

    val infiniteTransition = rememberInfiniteTransition(label = "mic_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )
    val slideCueOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -8f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "slide_cancel_cue"
    )
    val lockArrowBob by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -4f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lock_arrow_bob"
    )

    val micButtonScale by animateFloatAsState(
        targetValue = if (recordingState == VoiceNoteState.RECORDING) 1.24f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "mic_button_scale"
    )

    val currentOnSendVoiceNote by rememberUpdatedState(onSendVoiceNote)
    val currentOnSendText by rememberUpdatedState(onSendText)
    val currentHasRecordPermission by rememberUpdatedState(hasRecordPermission)
    val currentOnRequestRecordPermission by rememberUpdatedState(onRequestRecordPermission)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        // Capsule principale (Saisie texte OU Enregistrement fluide OU Panneau verrouillé mains libres)
        Surface(
            color = c.surfaceElevated,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(
                1.dp,
                when (recordingState) {
                    VoiceNoteState.RECORDING -> c.danger.copy(alpha = 0.5f)
                    VoiceNoteState.LOCKED, VoiceNoteState.PAUSED -> c.secondary.copy(alpha = 0.45f)
                    else -> c.border
                }
            ),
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
                    (fadeIn(tween(150)) + slideInVertically(tween(160)) { it / 6 }) togetherWith
                        (fadeOut(tween(110)))
                },
                label = "recorder_bar_state"
            ) { mode ->
                when (mode) {
                    0 -> {
                        // ==========================================
                        // 1. ÉTAT NORMAL (Saisie de message texte)
                        // ==========================================
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onEmojiClick,
                                modifier = Modifier
                                    .size(42.dp)
                                    .testTag("chat_emoji_button")
                            ) {
                                Icon(
                                    imageVector = AppleSvgIcons.Emoji,
                                    contentDescription = "Emojis",
                                    tint = if (showEmojiBar) c.secondary else c.textSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            TextField(
                                value = textInput,
                                onValueChange = onTextInputChange,
                                placeholder = { Text("Message", color = c.textMuted, fontSize = 15.sp) },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = if (enterIsSend) ImeAction.Send else ImeAction.Default
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = { if (textInput.isNotBlank()) currentOnSendText() }
                                ),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    focusedTextColor = c.textPrimary,
                                    unfocusedTextColor = c.textPrimary,
                                    cursorColor = c.accent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chat_message_input"),
                                maxLines = 4
                            )

                            IconButton(
                                onClick = onAttachmentClick,
                                modifier = Modifier
                                    .size(42.dp)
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
                                    .size(42.dp)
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
                        // ==========================================
                        // 2. ENREGISTREMENT ACTIF (Style WhatsApp)
                        // ==========================================
                        val cancelProgress = (-dragOffsetX / cancelThresholdPx).coerceIn(0f, 1f)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .graphicsLayer {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                        alpha = pulseAlpha
                                    }
                                    .clip(CircleShape)
                                    .background(c.danger)
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            Text(
                                text = String.format("%02d:%02d", durationSeconds / 60, durationSeconds % 60),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.textPrimary,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            // Live smooth GPU-scaled amplitude bars
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(22.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val bars = liveAmplitudes.takeLast(16)
                                bars.forEach { amp ->
                                    val animatedRatio by animateFloatAsState(
                                        targetValue = (0.22f + amp * 0.78f).coerceIn(0.18f, 1f),
                                        animationSpec = tween(75),
                                        label = "rec_bar"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(22.dp)
                                            .graphicsLayer {
                                                scaleY = animatedRatio
                                            }
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(c.danger.copy(alpha = 0.88f))
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            // Glisser pour annuler (flèche animée + retour au doigt)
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

                    else -> {
                        // ==========================================
                        // 3. ÉTAT VERROUILLÉ / PAUSE (Panneau WhatsApp)
                        // ==========================================
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Ligne du haut : Timer + Waveform live OU lecteur de préécoute en pause
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (recordingState == VoiceNoteState.PAUSED) {
                                    VoicePlayerWaveform(
                                        durationSeconds = durationSeconds.coerceAtLeast(1),
                                        isSender = true,
                                        audioUrl = manager.getCurrentFilePath(),
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .graphicsLayer {
                                                scaleX = pulseScale
                                                scaleY = pulseScale
                                                alpha = pulseAlpha
                                            }
                                            .clip(CircleShape)
                                            .background(c.danger)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = String.format("%02d:%02d", durationSeconds / 60, durationSeconds % 60),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = c.textPrimary,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(22.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val bars = liveAmplitudes.takeLast(20)
                                        bars.forEach { amp ->
                                            val animatedRatio by animateFloatAsState(
                                                targetValue = (0.22f + amp * 0.78f).coerceIn(0.18f, 1f),
                                                animationSpec = tween(75),
                                                label = "locked_bar"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(22.dp)
                                                    .graphicsLayer { scaleY = animatedRatio }
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(c.secondary)
                                            )
                                        }
                                    }
                                }
                            }

                            // Ligne du bas : Supprimer · Pause/Reprendre · Statut
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(
                                    onClick = {
                                        manager.cancelRecording()
                                        Toast.makeText(context, "Enregistrement annulé", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(38.dp)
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
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (recordingState == VoiceNoteState.PAUSED) {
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

        // ==========================================
        // 4. BOUTON D'ACTION PRINCIPAL & CADENAS
        // ==========================================
        Box(contentAlignment = Alignment.BottomCenter) {
            val isLockThresholdMet = dragOffsetY < -lockThresholdPx
            val lockProgress = (-dragOffsetY / lockThresholdPx).coerceIn(0f, 1f)

            // Cadenas flottant WhatsApp au-dessus du micro pendant l'appui
            androidx.compose.animation.AnimatedVisibility(
                visible = recordingState == VoiceNoteState.RECORDING,
                enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { it / 3 },
                exit = fadeOut(tween(120)) + slideOutVertically(tween(150)) { it / 3 }
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = c.modal,
                    border = BorderStroke(
                        0.75.dp,
                        if (isLockThresholdMet) c.accent else c.borderStrong
                    ),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            val baseUp = with(density) { (-66).dp.toPx() }
                            val dragPull = -lockProgress * with(density) { 12.dp.toPx() }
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
                            modifier = Modifier
                                .size(17.dp)
                                .graphicsLayer {
                                    val s = if (isLockThresholdMet) 1.18f else 1f
                                    scaleX = s
                                    scaleY = s
                                }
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
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isLockThresholdMet) c.accent else c.textSecondary
                        )
                    }
                }
            }

            // Bouton Circulaire (Micro ou Envoyer) avec zoom tactile fluide
            Surface(
                shape = CircleShape,
                color = Color.Transparent,
                shadowElevation = if (recordingState == VoiceNoteState.RECORDING) 6.dp else 2.dp,
                modifier = Modifier
                    .size(48.dp)
                    .graphicsLayer {
                        scaleX = micButtonScale
                        scaleY = micButtonScale
                    }
                    .testTag("chat_send_or_mic_button")
                    .then(
                        if (textInput.isBlank()) {
                            Modifier.pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val state = manager.recordingState.value

                                    // 1. Si en mode verrouillé ou en pause : tap simple = Envoyer
                                    if (state == VoiceNoteState.LOCKED || state == VoiceNoteState.PAUSED) {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) {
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

                                    if (state != VoiceNoteState.IDLE) {
                                        return@awaitEachGesture
                                    }

                                    // 2. Permission micro
                                    if (!currentHasRecordPermission()) {
                                        currentOnRequestRecordPermission()
                                        return@awaitEachGesture
                                    }

                                    // 3. Démarrage immédiat de l'enregistrement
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

                                    // 4. Suivi continu du doigt
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            break
                                        }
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
                        } else {
                            Modifier
                        }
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
                        .clickable(
                            enabled = textInput.isNotBlank()
                        ) {
                            if (textInput.isNotBlank()) {
                                currentOnSendText()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = textInput.isNotBlank() || recordingState == VoiceNoteState.LOCKED || recordingState == VoiceNoteState.PAUSED,
                        transitionSpec = {
                            (fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.82f)) togetherWith
                                (fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.82f))
                        },
                        label = "send_mic_icon"
                    ) { isSend ->
                        Icon(
                            imageVector = if (isSend) AppleSvgIcons.Send else AppleSvgIcons.Mic,
                            contentDescription = if (isSend) "Envoyer" else "Note vocale",
                            tint = Color.White,
                            modifier = Modifier
                                .size(21.dp)
                                .graphicsLayer {
                                    if (!isSend && recordingState == VoiceNoteState.RECORDING) {
                                        scaleX = 1.08f
                                        scaleY = 1.08f
                                    }
                                }
                        )
                    }
                }
            }
        }
    }
}
