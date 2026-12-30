package com.example.mikayala.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.mikayala.call.CallForegroundService
import com.example.mikayala.call.CallSignaling
import com.example.mikayala.call.WebRtcCall
import kotlinx.coroutines.delay
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import kotlin.math.roundToInt

/**
 * Écran d'appel avec VRAI son et vidéo (WebRTC pair à pair).
 * - Se rattache automatiquement à l'appel en cours conservé par [CallForegroundService].
 * - Permet de passer d'un appel vocal à un appel vidéo en un seul appui.
 */
@Composable
fun ActiveCallOverlay(
    partnerName: String = "Mon partenaire",
    partnerAvatarUrl: String = "",
    isVideo: Boolean = true,
    isIncoming: Boolean = false,
    autoAccept: Boolean = false,
    resolveCallId: suspend () -> String? = { null },
    signaling: CallSignaling? = null,
    onDecline: (callId: String?) -> Unit = {},
    /** Refuser en envoyant un petit message au partenaire (comme WhatsApp). */
    onQuickReply: ((String) -> Unit)? = null,
    /** Partenaire connecté : « Ça sonne… », sinon « Appel… » (comme WhatsApp). */
    partnerOnline: Boolean = false,
    onEndCall: (durationSeconds: Int, outcome: String, callId: String?, finalIsVideo: Boolean) -> Unit
) {
    val context = LocalContext.current
    val latestOnEnd by rememberUpdatedState(onEndCall)

    val existingLive = remember { CallForegroundService.activeCall?.takeIf { !it.isFinished() } }
    var accepted by remember { mutableStateOf(existingLive != null || !isIncoming || autoAccept) }
    var callId by remember { mutableStateOf(existingLive?.callId) }
    var callIdResolved by remember { mutableStateOf(existingLive != null) }
    var call by remember { mutableStateOf(existingLive) }
    var closing by remember { mutableStateOf(false) }

    val currentCall = call
    val videoActive = currentCall?.videoActive?.collectAsState()?.value ?: isVideo

    fun close(duration: Int, outcome: String) {
        if (closing) return
        closing = true
        latestOnEnd(duration, outcome, callId, videoActive)
    }

    // Appel réduit : petite fenêtre flottante, le reste de l'application reste utilisable
    var minimized by remember { mutableStateOf(false) }
    val expandRequest by CallForegroundService.expandRequest.collectAsState()
    LaunchedEffect(expandRequest) {
        if (expandRequest > 0) minimized = false
    }

    // « Retour » réduit l'appel en cours (il ne se termine qu'avec le bouton rouge)
    BackHandler(enabled = !minimized) { if (accepted) minimized = true }

    LaunchedEffect(accepted) {
        if (accepted && isIncoming) {
            try { com.example.mikayala.util.NotificationHelper.dismissIncomingCallNotification(context) } catch (_: Exception) {}
        }
    }

    LaunchedEffect(Unit) {
        if (callId != null) {
            callIdResolved = true
            return@LaunchedEffect
        }
        callId = resolveCallId()
        callIdResolved = true
        if (callId == null) {
            Toast.makeText(context, "Appel impossible : vérifiez la connexion", Toast.LENGTH_LONG).show()
            delay(800)
            close(0, "failed")
        }
    }

    // Appel entrant pas encore décroché : se ferme si l'appelant raccroche
    LaunchedEffect(callId, accepted) {
        val id = callId ?: return@LaunchedEffect
        if (accepted || signaling == null) return@LaunchedEffect
        while (true) {
            delay(2000)
            val status = signaling.fetch(id)?.optString("status").orEmpty()
            if (status.isNotEmpty() && status != "ringing") {
                close(0, "missed")
                break
            }
        }
    }

    val needed = remember(isVideo) {
        if (isVideo) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
    }
    var permissionsAsked by remember { mutableStateOf(false) }
    var audioGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        audioGranted = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!audioGranted) {
            Toast.makeText(context, "Autorise le micro pour pouvoir appeler", Toast.LENGTH_LONG).show()
            call?.hangUp() ?: run {
                if (isIncoming) onDecline(callId)
                close(0, if (isIncoming) "missed" else "cancelled")
            }
        }
    }

    // Permission caméra à la demande pour passer d'un appel vocal à un appel vidéo en 1 clic
    val cameraUpgradeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            currentCall?.upgradeToVideo { ok ->
                if (!ok) Toast.makeText(context, "Caméra indisponible", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Autorise la caméra pour passer en vidéo", Toast.LENGTH_SHORT).show()
        }
    }

    val requestSwitchToVideo: () -> Unit = {
        val c = currentCall
        if (c == null) {
            Toast.makeText(context, "Patiente un instant…", Toast.LENGTH_SHORT).show()
        } else {
            val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (hasCam) {
                c.upgradeToVideo { ok ->
                    if (!ok) Toast.makeText(context, "Impossible d'activer la caméra", Toast.LENGTH_SHORT).show()
                }
            } else {
                cameraUpgradeLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    // Démarrage de l'appel réel (ou rattachement à l'appel déjà actif en arrière-plan)
    LaunchedEffect(accepted, callId, audioGranted) {
        val id = callId ?: return@LaunchedEffect
        if (!accepted || call != null || signaling == null) return@LaunchedEffect
        val live = CallForegroundService.activeCall?.takeIf { !it.isFinished() && it.callId == id }
        if (live != null) {
            call = live
            return@LaunchedEffect
        }
        val missing = needed.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty() && !permissionsAsked) {
            permissionsAsked = true
            permissionLauncher.launch(missing.toTypedArray())
            return@LaunchedEffect
        }
        if (!audioGranted) return@LaunchedEffect
        val c = WebRtcCall(
            context = context,
            callId = id,
            isCaller = !isIncoming,
            isVideo = isVideo,
            signaling = signaling,
            partnerName = partnerName,
            partnerAvatarUrl = partnerAvatarUrl
        )
        call = c
        c.start()
    }

    // L'écran reste allumé pendant l'appel sans raccrocher à la destruction temporaire de la vue
    DisposableEffect(Unit) {
        val window = (context as? android.app.Activity)?.window
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val state = currentCall?.state?.collectAsState()?.value
    val remoteVideo = currentCall?.remoteVideo?.collectAsState()?.value
    val localVideo = currentCall?.localVideo?.collectAsState()?.value
    val micOn = currentCall?.micOn?.collectAsState()?.value ?: true
    val speakerOn = currentCall?.speakerOn?.collectAsState()?.value ?: videoActive
    val cameraOn = currentCall?.cameraOn?.collectAsState()?.value ?: false
    val frontCamera = currentCall?.frontCamera?.collectAsState()?.value ?: true
    val upgradingVideo = currentCall?.upgradingVideo?.collectAsState()?.value ?: false

    // Met en pause toute note vocale en cours dès le début d'un appel
    LaunchedEffect(Unit) {
        com.example.mikayala.util.VoicePlayer.pause()
    }

    // Éteint l'écran quand le téléphone est contre l'oreille pendant un appel vocal
    val proximityWakeLock = remember {
        try {
            val pm = context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
            if (pm.isWakeLockLevelSupported(android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
                pm.newWakeLock(android.os.PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "mikayla:appel_oreille")
                    .apply { setReferenceCounted(false) }
            else null
        } catch (_: Exception) { null }
    }
    val useProximity = !videoActive && accepted && !speakerOn && !minimized && call != null &&
        state != WebRtcCall.State.ENDED && state != WebRtcCall.State.FAILED
    LaunchedEffect(useProximity) {
        try {
            if (useProximity) {
                if (proximityWakeLock?.isHeld == false) proximityWakeLock.acquire(3 * 60 * 60 * 1000L)
            } else if (proximityWakeLock?.isHeld == true) {
                proximityWakeLock.release()
            }
        } catch (_: Exception) {}
    }
    DisposableEffect(Unit) {
        onDispose {
            try { if (proximityWakeLock?.isHeld == true) proximityWakeLock.release() } catch (_: Exception) {}
        }
    }

    var seconds by remember { mutableIntStateOf(currentCall?.durationSeconds() ?: 0) }
    LaunchedEffect(state) {
        if (state == WebRtcCall.State.CONNECTED) {
            while (true) {
                seconds = currentCall?.durationSeconds() ?: 0
                delay(1000)
            }
        }
        if (state == WebRtcCall.State.ENDED || state == WebRtcCall.State.FAILED) {
            val reason = currentCall?.endReason.orEmpty()
            if (reason.isNotBlank() && reason != "Appel terminé") {
                Toast.makeText(context, reason, Toast.LENGTH_SHORT).show()
            }
            val duration = currentCall?.durationSeconds() ?: seconds
            val outcome = when {
                reason == "Appel refusé" -> "declined"
                reason == "Pas de réponse" -> "no_answer"
                (currentCall?.connectedAt ?: 0L) > 0L -> "ended"
                state == WebRtcCall.State.FAILED -> "failed"
                isIncoming -> "ended"
                else -> "cancelled"
            }
            delay(500)
            close(duration, outcome)
        }
    }

    val statusText = when {
        isIncoming && !accepted -> if (videoActive) "Appel vidéo entrant…" else "Appel vocal entrant…"
        upgradingVideo -> "Passage en vidéo…"
        !callIdResolved || state == null || state == WebRtcCall.State.PREPARING -> "Appel…"
        state == WebRtcCall.State.RINGING -> if (partnerOnline) "Ça sonne…" else "Appel…"
        state == WebRtcCall.State.CONNECTING -> "Connexion…"
        state == WebRtcCall.State.CONNECTED -> formatDuration(seconds)
        state == WebRtcCall.State.FAILED -> "Connexion impossible"
        else -> "Appel terminé"
    }

    val bg = Color(0xFF15131A)
    if (minimized) {
        MinimizedCallBubble(
            showVideo = (videoActive || remoteVideo != null) && remoteVideo != null && currentCall?.eglBase != null,
            remoteVideo = remoteVideo,
            egl = currentCall?.eglBase,
            partnerName = partnerName,
            partnerAvatarUrl = partnerAvatarUrl,
            statusText = statusText,
            onExpand = { minimized = false },
            onHangUp = {
                val c = currentCall
                if (c != null) c.hangUp() else close(0, if (isIncoming) "missed" else "cancelled")
            }
        )
        return
    }
    val ringing = (isIncoming && !accepted) || state == WebRtcCall.State.RINGING ||
        state == WebRtcCall.State.PREPARING || state == null
    var showQuickReplies by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        val density = LocalDensity.current
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }
        val egl = currentCall?.eglBase
        val deviceProfile = remember(context) { com.example.mikayala.util.DeviceProfile.current(context) }
        val showRemoteVideo = remoteVideo != null && egl != null
        if (!showRemoteVideo) {
            if (partnerAvatarUrl.isNotBlank()) {
                val bgModifier = if (deviceProfile.supportsRealtimeBlur) {
                    Modifier.fillMaxSize().blur(40.dp).alpha(0.55f)
                } else {
                    Modifier.fillMaxSize().alpha(0.28f)
                }
                coil.compose.AsyncImage(
                    model = partnerAvatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = bgModifier
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color(0xE63B1F66), Color(0xF015131A), Color(0xF00E2A1E))
                    )
                )
            )
        }
        if (showRemoteVideo) {
            VideoRenderer(track = remoteVideo!!, egl = egl!!, mirror = false, overlay = false, modifier = Modifier.fillMaxSize())
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = if (showRemoteVideo) 16.dp else 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (videoActive || showRemoteVideo) "Appel vidéo Mikayla" else "Appel vocal Mikayla",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(if (showRemoteVideo) 8.dp else 28.dp))
            if (!showRemoteVideo) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(190.dp)) {
                    if (ringing) {
                        val transition = rememberInfiniteTransition(label = "ondes")
                        val waveDelays = when (deviceProfile.callRingWaveCount) {
                            1 -> listOf(0)
                            2 -> listOf(0, 1050)
                            else -> listOf(0, 700, 1400)
                        }
                        waveDelays.forEach { startDelay ->
                            val progress by transition.animateFloat(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(2100, delayMillis = startDelay, easing = LinearEasing),
                                    repeatMode = RepeatMode.Restart
                                ),
                                label = "onde$startDelay"
                            )
                            Box(
                                Modifier
                                    .size(124.dp)
                                    .scale(1f + progress * 0.55f)
                                    .alpha((1f - progress) * 0.6f)
                                    .border(2.dp, if (startDelay == 700 || startDelay == 1050) Color(0xFF2FB463) else Color(0xFFB9A6E8), CircleShape)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2D2538))
                            .border(3.dp, Brush.linearGradient(listOf(Color(0xFF9B6BFF), Color(0xFF2FB463))), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        ProfileAvatar(
                            url = partnerAvatarUrl,
                            contentDescription = "Photo de $partnerName",
                            tint = Color(0xFFB9A6E8),
                            iconSize = 60.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Text(partnerName, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(
                statusText,
                fontSize = 16.sp,
                color = if (state == WebRtcCall.State.CONNECTED) Color(0xFF7FE3A6) else Color.White.copy(alpha = 0.75f)
            )
            if (state == WebRtcCall.State.CONNECTED && !micOn) {
                Spacer(Modifier.height(6.dp))
                Text("Votre micro est coupé", fontSize = 13.sp, color = Color(0xFFFFB4B4))
            }
        }

        // Réduire l'appel pour continuer à utiliser l'application
        if (accepted) {
            IconButton(
                onClick = { minimized = true },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 12.dp, top = 8.dp)
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .testTag("call_minimize_button")
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Réduire l'appel", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }

        // Ma caméra en petit : se déplace avec le doigt n'importe où sur l'écran
        if (localVideo != null && egl != null && cameraOn) {
            val pipW = with(density) { 104.dp.toPx() }
            val pipH = with(density) { 150.dp.toPx() }
            val margin = with(density) { 12.dp.toPx() }
            var pipOffset by remember { mutableStateOf(Offset(maxWpx - pipW - margin * 1.4f, with(density) { 110.dp.toPx() })) }
            Box(
                modifier = Modifier
                    .offset { IntOffset(pipOffset.x.roundToInt(), pipOffset.y.roundToInt()) }
                    .size(width = 104.dp, height = 150.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .pointerInput(maxWpx, maxHpx) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            pipOffset = Offset(
                                (pipOffset.x + drag.x).coerceIn(margin, maxWpx - pipW - margin),
                                (pipOffset.y + drag.y).coerceIn(margin, maxHpx - pipH - margin)
                            )
                        }
                    }
            ) {
                VideoRenderer(track = localVideo, egl = egl, mirror = frontCamera, overlay = true, modifier = Modifier.fillMaxSize())
            }
        }

        // Commandes façon WhatsApp
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isIncoming && !accepted) {
                if (showQuickReplies && onQuickReply != null) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .widthIn(max = 380.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xF0221E2A))
                            .padding(vertical = 6.dp)
                    ) {
                        listOf(
                            "Je ne peux pas répondre, je te rappelle 💜",
                            "Je suis occupé(e), écris-moi 💬",
                            "Je te rappelle dans 5 minutes ⏱️",
                            "Je suis en route 🚗"
                        ).forEach { text ->
                            Text(
                                text,
                                fontSize = 15.sp,
                                color = Color.White,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onQuickReply(text)
                                        onDecline(callId)
                                        close(0, "declined")
                                    }
                                    .padding(horizontal = 18.dp, vertical = 13.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(if (onQuickReply != null) 40.dp else 72.dp), verticalAlignment = Alignment.Top) {
                    RoundCallButton(Icons.Rounded.CallEnd, "Refuser", Color(0xFFE5484D), "call_decline_button") {
                        onDecline(callId)
                        close(0, "declined")
                    }
                    if (onQuickReply != null) {
                        RoundCallButton(Icons.Rounded.Sms, "Message", Color.White.copy(alpha = 0.18f), "call_quick_reply_button") {
                            showQuickReplies = !showQuickReplies
                        }
                    }
                    RoundCallButton(if (videoActive) Icons.Rounded.Videocam else Icons.Rounded.Call, "Décrocher", Color(0xFF2FB463), "call_accept_button") {
                        accepted = true
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallCallButton(
                        icon = if (micOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                        label = if (micOn) "Micro" else "Muet",
                        active = !micOn,
                        testTag = "call_mic_button"
                    ) {
                        currentCall?.toggleMic()
                    }
                    SmallCallButton(
                        icon = if (speakerOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeDown,
                        label = if (speakerOn) "Haut-parleur" else "Écouteur",
                        active = speakerOn,
                        testTag = "call_speaker_button"
                    ) {
                        currentCall?.toggleSpeaker()
                    }
                    if (localVideo != null) {
                        SmallCallButton(
                            icon = if (cameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            label = if (cameraOn) "Caméra" else "Cam. off",
                            active = !cameraOn,
                            testTag = "call_camera_toggle_button"
                        ) {
                            currentCall?.toggleCamera()
                        }
                        SmallCallButton(
                            icon = Icons.Rounded.Cameraswitch,
                            label = "Retourner",
                            active = false,
                            testTag = "call_switch_camera_button"
                        ) {
                            currentCall?.switchCamera()
                        }
                    } else {
                        // Bouton direct façon WhatsApp pour passer d'un appel vocal à un appel vidéo en 1 clic
                        SmallCallButton(
                            icon = Icons.Rounded.Videocam,
                            label = if (upgradingVideo) "Vidéo…" else "Vidéo",
                            active = false,
                            testTag = "call_upgrade_video_button",
                            onClick = requestSwitchToVideo
                        )
                    }
                }
                Spacer(Modifier.height(28.dp))
                RoundCallButton(Icons.Rounded.CallEnd, "Raccrocher", Color(0xFFE5484D), "call_hangup_button") {
                    val c = currentCall
                    if (c != null) c.hangUp() else close(0, if (isIncoming) "missed" else "cancelled")
                }
            }
        }
    }
}

/** Appel réduit : bulle flottante déplaçable (vidéo du partenaire ou photo + durée). Toucher = agrandir. */
@Composable
private fun MinimizedCallBubble(
    showVideo: Boolean,
    remoteVideo: VideoTrack?,
    egl: EglBase?,
    partnerName: String,
    partnerAvatarUrl: String,
    statusText: String,
    onExpand: () -> Unit,
    onHangUp: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }
        val w = if (showVideo) 124.dp else 206.dp
        val h = if (showVideo) 182.dp else 68.dp
        val wPx = with(density) { w.toPx() }
        val hPx = with(density) { h.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        var offset by remember { mutableStateOf(Offset(maxWpx - wPx - margin, with(density) { 120.dp.toPx() })) }
        Box(
            modifier = Modifier
                .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                .size(width = w, height = h)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF15131A))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                .pointerInput(maxWpx, maxHpx) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        offset = Offset(
                            (offset.x + drag.x).coerceIn(margin, maxWpx - wPx - margin),
                            (offset.y + drag.y).coerceIn(margin, maxHpx - hPx - margin)
                        )
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { onExpand() }) }
        ) {
            if (showVideo && remoteVideo != null && egl != null) {
                VideoRenderer(track = remoteVideo, egl = egl, mirror = false, overlay = true, modifier = Modifier.fillMaxSize())
                Text(
                    statusText,
                    fontSize = 11.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF2D2538)),
                        contentAlignment = Alignment.Center
                    ) {
                        ProfileAvatar(
                            url = partnerAvatarUrl,
                            contentDescription = "Photo de $partnerName",
                            tint = Color(0xFFB9A6E8),
                            iconSize = 24.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f).padding(end = 44.dp)) {
                        Text(partnerName, fontSize = 12.sp, color = Color.White, maxLines = 1, fontWeight = FontWeight.SemiBold)
                        Text(statusText, fontSize = 11.sp, color = Color(0xFF2FB463), maxLines = 1)
                    }
                }
            }
            // Raccrocher sans agrandir (cible tactile >= 48dp)
            IconButton(
                onClick = onHangUp,
                modifier = Modifier
                    .align(if (showVideo) Alignment.BottomCenter else Alignment.CenterEnd)
                    .padding(if (showVideo) 4.dp else 0.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("call_mini_hangup_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE5484D)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = "Raccrocher", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun RoundCallButton(
    icon: ImageVector,
    label: String,
    color: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(color)
                .testTag(testTag)
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f))
    }
}

@Composable
private fun SmallCallButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(74.dp)) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (active) Color.White else Color.White.copy(alpha = 0.16f))
                .testTag(testTag)
        ) {
            Icon(icon, contentDescription = label, tint = if (active) Color(0xFF15131A) else Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 11.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
    }
}

@Composable
private fun VideoRenderer(track: VideoTrack, egl: EglBase, mirror: Boolean, overlay: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val renderer = remember(egl) {
        SurfaceViewRenderer(context).apply {
            init(egl.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
            setMirror(mirror)
            if (overlay) setZOrderMediaOverlay(true)
        }
    }
    DisposableEffect(track, renderer) {
        try { track.addSink(renderer) } catch (_: Exception) {}
        onDispose { try { track.removeSink(renderer) } catch (_: Exception) {} }
    }
    LaunchedEffect(renderer, mirror) { try { renderer.setMirror(mirror) } catch (_: Exception) {} }
    DisposableEffect(renderer) {
        onDispose { try { renderer.release() } catch (_: Exception) {} }
    }
    AndroidView(factory = { renderer }, modifier = modifier)
}

private fun formatDuration(totalSeconds: Int): String {
    val m = totalSeconds / 60
    val s = totalSeconds % 60
    return "%02d:%02d".format(m, s)
}
