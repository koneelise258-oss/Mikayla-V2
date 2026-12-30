package com.example.mikayala.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.mikayala.theme.AccentRose
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class CameraCaptureMode {
    PHOTO,
    VIDEO
}

enum class CameraFlashMode {
    OFF,
    ON,
    AUTO
}

private const val MAX_VIDEO_SECONDS = 180

@Composable
fun InAppCameraCaptureDialog(
    initialMode: CameraCaptureMode = CameraCaptureMode.PHOTO,
    onDismiss: () -> Unit,
    onOpenGallery: () -> Unit = {},
    onPhotoCaptured: (Uri) -> Unit,
    onVideoCaptured: (Uri) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val primaryColor = MaterialTheme.colorScheme.primary

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasCameraPermission = perms[Manifest.permission.CAMERA] == true
        hasAudioPermission = perms[Manifest.permission.RECORD_AUDIO] == true
        if (!hasCameraPermission) {
            Toast.makeText(context, "Permission caméra requise pour capturer des médias", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission || !hasAudioPermission) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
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
                .background(Color.Black)
        ) {
            if (!hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoCamera,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Autorisation de la caméra",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Pour prendre des photos et des vidéos dans Mikayla, autorise l'accès à la caméra.",
                        color = Color.LightGray,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = {
                            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) {
                        Text("Autoriser la caméra", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(onClick = onDismiss) {
                        Text("Annuler", color = Color.Gray)
                    }
                }
            } else {
                var captureMode by remember { mutableStateOf(initialMode) }
                var bindMode by remember { mutableStateOf(initialMode) }
                var flashMode by remember { mutableStateOf(CameraFlashMode.OFF) }
                var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }

                var isRecordingVideo by remember { mutableStateOf(false) }
                var videoTimerSeconds by remember { mutableIntStateOf(0) }
                var isCapturingPhoto by remember { mutableStateOf(false) }
                var closing by remember { mutableStateOf(false) }
                var pendingHoldToRecord by remember { mutableStateOf(false) }

                var cameraControl by remember { mutableStateOf<CameraControl?>(null) }
                var cameraInfo by remember { mutableStateOf<CameraInfo?>(null) }
                var imageCaptureUseCase by remember { mutableStateOf<ImageCapture?>(null) }
                var videoCaptureUseCase by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
                var activeRecording by remember { mutableStateOf<Recording?>(null) }
                var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
                var focusPoint by remember { mutableStateOf<Offset?>(null) }

                val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

                @SuppressLint("MissingPermission")
                fun startRecording(videoCap: VideoCapture<Recorder>) {
                    if (isRecordingVideo || activeRecording != null || closing) return
                    val file = File(context.cacheDir, "camera_${System.currentTimeMillis()}.mp4")
                    val prepared = videoCap.output.prepareRecording(context, FileOutputOptions.Builder(file).build())
                    activeRecording = (if (hasAudioPermission) prepared.withAudioEnabled() else prepared)
                        .start(ContextCompat.getMainExecutor(context)) { event ->
                            when (event) {
                                is VideoRecordEvent.Start -> {
                                    isRecordingVideo = true
                                    videoTimerSeconds = 0
                                }
                                is VideoRecordEvent.Status -> {
                                    val sec = (event.recordingStats.recordedDurationNanos / 1_000_000_000L).toInt()
                                    videoTimerSeconds = sec
                                    if (sec >= MAX_VIDEO_SECONDS) {
                                        activeRecording?.stop()
                                    }
                                }
                                is VideoRecordEvent.Finalize -> {
                                    isRecordingVideo = false
                                    activeRecording = null
                                    if (!closing && file.length() > 0L && !event.hasError()) {
                                        onVideoCaptured(Uri.fromFile(file))
                                    } else {
                                        file.delete()
                                        if (!closing) {
                                            Toast.makeText(context, "Vidéo non enregistrée", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    if (captureMode == CameraCaptureMode.PHOTO) {
                                        bindMode = CameraCaptureMode.PHOTO
                                    }
                                }
                            }
                        }
                }

                fun stopRecording() {
                    activeRecording?.stop()
                }

                fun closeCamera() {
                    closing = true
                    runCatching { activeRecording?.stop() }
                    runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
                    onDismiss()
                }

                // La lampe torche n'est allumée QUE pendant une vidéo avec flash activé
                LaunchedEffect(isRecordingVideo, flashMode, cameraControl, cameraInfo) {
                    val info = cameraInfo
                    val ctrl = cameraControl
                    if (ctrl != null && info != null && info.hasFlashUnit()) {
                        ctrl.enableTorch(isRecordingVideo && flashMode == CameraFlashMode.ON)
                    }
                }

                LaunchedEffect(focusPoint) {
                    if (focusPoint != null) {
                        delay(800)
                        focusPoint = null
                    }
                }

                DisposableEffect(Unit) {
                    onDispose {
                        closing = true
                        runCatching { activeRecording?.stop() }
                        runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
                        cameraExecutor.shutdown()
                    }
                }

                LaunchedEffect(previewViewRef, lensFacing, bindMode) {
                    val previewView = previewViewRef ?: return@LaunchedEffect
                    val ctx = previewView.context
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        if (closing) return@addListener
                        val provider = cameraProviderFuture.get()
                        val wanted = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                        val selector = when {
                            try { provider.hasCamera(wanted) } catch (_: Exception) { false } -> wanted
                            lensFacing == CameraSelector.LENS_FACING_FRONT -> CameraSelector.DEFAULT_BACK_CAMERA
                            else -> CameraSelector.DEFAULT_FRONT_CAMERA
                        }
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        try {
                            provider.unbindAll()
                            val cam = if (bindMode == CameraCaptureMode.VIDEO) {
                                imageCaptureUseCase = null
                                val recorder = Recorder.Builder()
                                    .setQualitySelector(
                                        QualitySelector.fromOrderedList(
                                            listOf(Quality.HD, Quality.SD),
                                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                                        )
                                    )
                                    .build()
                                val vc = VideoCapture.withOutput(recorder)
                                videoCaptureUseCase = vc
                                provider.bindToLifecycle(lifecycleOwner, selector, preview, vc)
                            } else {
                                videoCaptureUseCase = null
                                val imgCap = ImageCapture.Builder()
                                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                    .setFlashMode(
                                        when (flashMode) {
                                            CameraFlashMode.ON -> ImageCapture.FLASH_MODE_ON
                                            CameraFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
                                            CameraFlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
                                        }
                                    )
                                    .build()
                                imageCaptureUseCase = imgCap
                                provider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap)
                            }
                            cameraControl = cam.cameraControl
                            cameraInfo = cam.cameraInfo
                            if (pendingHoldToRecord && bindMode == CameraCaptureMode.VIDEO) {
                                pendingHoldToRecord = false
                                videoCaptureUseCase?.let { startRecording(it) }
                            }
                        } catch (e: Exception) {
                            Log.e("InAppCamera", "Use case binding failed", e)
                            Toast.makeText(ctx, "Cette caméra n'est pas disponible", Toast.LENGTH_SHORT).show()
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                }

                // Aperçu caméra + zoom pincement + mise au point au toucher + double appui pour changer de caméra
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.count { it.pressed } >= 2) {
                                        val zoomDelta = event.calculateZoom()
                                        val zState = cameraInfo?.zoomState?.value
                                        val ctrl = cameraControl
                                        if (zState != null && ctrl != null) {
                                            val next = (zState.zoomRatio * zoomDelta).coerceIn(
                                                zState.minZoomRatio,
                                                zState.maxZoomRatio
                                            )
                                            ctrl.setZoomRatio(next)
                                        }
                                        event.changes.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .pointerInput(isRecordingVideo) {
                            detectTapGestures(
                                onTap = { offset ->
                                    val pv = previewViewRef ?: return@detectTapGestures
                                    val ctrl = cameraControl ?: return@detectTapGestures
                                    focusPoint = offset
                                    val factory = pv.meteringPointFactory
                                    val pt = factory.createPoint(offset.x, offset.y)
                                    val action = FocusMeteringAction.Builder(pt)
                                        .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                        .build()
                                    ctrl.startFocusAndMetering(action)
                                },
                                onDoubleTap = {
                                    if (!isRecordingVideo) {
                                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                            CameraSelector.LENS_FACING_FRONT
                                        } else {
                                            CameraSelector.LENS_FACING_BACK
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            }.also { previewViewRef = it }
                        },
                        update = {
                            imageCaptureUseCase?.flashMode = when (flashMode) {
                                CameraFlashMode.ON -> ImageCapture.FLASH_MODE_ON
                                CameraFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
                                CameraFlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    focusPoint?.let { pt ->
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(pt.x.roundToInt() - 32, pt.y.roundToInt() - 32) }
                                .size(64.dp)
                                .border(2.dp, Color.White, CircleShape)
                        )
                    }
                }

                // Barre du haut : Fermer et Flash uniquement
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { closeCamera() },
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .testTag("camera_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Fermer",
                            tint = Color.White
                        )
                    }

                    AnimatedVisibility(
                        visible = isRecordingVideo,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AccentRose.copy(alpha = 0.9f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "${formatCamSeconds(videoTimerSeconds)} / 03:00",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            flashMode = when (flashMode) {
                                CameraFlashMode.OFF -> CameraFlashMode.AUTO
                                CameraFlashMode.AUTO -> CameraFlashMode.ON
                                CameraFlashMode.ON -> CameraFlashMode.OFF
                            }
                        },
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .testTag("camera_flash_button")
                    ) {
                        Icon(
                            imageVector = when (flashMode) {
                                CameraFlashMode.ON -> Icons.Rounded.FlashOn
                                CameraFlashMode.AUTO -> Icons.Rounded.FlashAuto
                                CameraFlashMode.OFF -> Icons.Rounded.FlashOff
                            },
                            contentDescription = "Flash",
                            tint = if (flashMode != CameraFlashMode.OFF) Color(0xFFFFD600) else Color.White
                        )
                    }
                }

                // Barre du bas : alerte micro si refusé, Galerie | Déclencheur | Changer de caméra, puis Photo / Vidéo
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!hasAudioPermission && (captureMode == CameraCaptureMode.VIDEO || isRecordingVideo)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Black.copy(alpha = 0.68f),
                            modifier = Modifier.padding(bottom = 10.dp)
                        ) {
                            Text(
                                text = "Micro non autorisé : vidéo sans son",
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Galerie à gauche
                        IconButton(
                            enabled = !isRecordingVideo,
                            onClick = {
                                closeCamera()
                                onOpenGallery()
                            },
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("camera_gallery_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Galerie",
                                tint = if (isRecordingVideo) Color.White.copy(alpha = 0.35f) else Color.White
                            )
                        }

                        // Déclencheur au centre :
                        // PHOTO : appui simple = photo ; appui long = filme jusqu'au relâchement.
                        // VIDÉO : appui = démarre / arrête.
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(CircleShape)
                                .border(
                                    4.dp,
                                    if (captureMode == CameraCaptureMode.VIDEO || isRecordingVideo) AccentRose else Color.White,
                                    CircleShape
                                )
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (captureMode == CameraCaptureMode.VIDEO || isRecordingVideo) {
                                        if (isRecordingVideo) AccentRose else Color.White
                                    } else {
                                        Color.White
                                    }
                                )
                                .pointerInput(captureMode, isCapturingPhoto, isRecordingVideo) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        if (isCapturingPhoto) return@awaitEachGesture
                                        if (captureMode == CameraCaptureMode.VIDEO) {
                                            waitForUpOrCancellation() ?: return@awaitEachGesture
                                            if (isRecordingVideo) {
                                                stopRecording()
                                            } else {
                                                val vc = videoCaptureUseCase
                                                if (vc != null) {
                                                    startRecording(vc)
                                                } else {
                                                    pendingHoldToRecord = true
                                                    bindMode = CameraCaptureMode.VIDEO
                                                }
                                            }
                                        } else {
                                            val releasedQuickly = withTimeoutOrNull(350L) {
                                                waitForUpOrCancellation()
                                            }
                                            if (releasedQuickly != null) {
                                                val imgCap = imageCaptureUseCase
                                                if (imgCap == null) {
                                                    Toast.makeText(context, "Caméra non prête", Toast.LENGTH_SHORT).show()
                                                    return@awaitEachGesture
                                                }
                                                isCapturingPhoto = true
                                                val file = File(context.cacheDir, "photo_${System.currentTimeMillis()}.jpg")
                                                val outOpts = ImageCapture.OutputFileOptions.Builder(file).build()
                                                imgCap.takePicture(
                                                    outOpts,
                                                    cameraExecutor,
                                                    object : ImageCapture.OnImageSavedCallback {
                                                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                                            isCapturingPhoto = false
                                                            ContextCompat.getMainExecutor(context).execute {
                                                                onPhotoCaptured(Uri.fromFile(file))
                                                            }
                                                        }

                                                        override fun onError(exception: ImageCaptureException) {
                                                            Log.e("InAppCamera", "Photo capture failed: ${exception.message}", exception)
                                                            file.delete()
                                                            isCapturingPhoto = false
                                                            ContextCompat.getMainExecutor(context).execute {
                                                                Toast.makeText(context, "Photo non prise", Toast.LENGTH_SHORT).show()
                                                            }
                                                        }
                                                    }
                                                )
                                            } else if (down.pressed) {
                                                pendingHoldToRecord = true
                                                bindMode = CameraCaptureMode.VIDEO
                                                do {
                                                    val e = awaitPointerEvent()
                                                } while (e.changes.any { it.pressed })
                                                pendingHoldToRecord = false
                                                stopRecording()
                                            }
                                        }
                                    }
                                }
                                .testTag("camera_shutter_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCapturingPhoto) {
                                CircularProgressIndicator(
                                    color = primaryColor,
                                    modifier = Modifier.size(32.dp),
                                    strokeWidth = 3.dp
                                )
                            } else if (isRecordingVideo) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.White)
                                )
                            }
                        }

                        // Changer de caméra à droite (désactivé pendant un enregistrement)
                        IconButton(
                            enabled = !isRecordingVideo,
                            onClick = {
                                if (!isRecordingVideo) {
                                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                        CameraSelector.LENS_FACING_FRONT
                                    } else {
                                        CameraSelector.LENS_FACING_BACK
                                    }
                                }
                            },
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("camera_flip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FlipCameraAndroid,
                                contentDescription = "Changer de caméra",
                                tint = if (isRecordingVideo) Color.White.copy(alpha = 0.35f) else Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Sélecteur Photo | Vidéo en dessous
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Black.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                    ) {
                        Row(modifier = Modifier.padding(4.dp)) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (captureMode == CameraCaptureMode.PHOTO) primaryColor else Color.Transparent,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable(enabled = !isRecordingVideo) {
                                        captureMode = CameraCaptureMode.PHOTO
                                        bindMode = CameraCaptureMode.PHOTO
                                    }
                            ) {
                                Text(
                                    text = "Photo",
                                    color = if (captureMode == CameraCaptureMode.PHOTO) Color.Black else Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (captureMode == CameraCaptureMode.VIDEO) AccentRose else Color.Transparent,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable(enabled = !isRecordingVideo) {
                                        captureMode = CameraCaptureMode.VIDEO
                                        bindMode = CameraCaptureMode.VIDEO
                                    }
                            ) {
                                Text(
                                    text = "Vidéo",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatCamSeconds(sec: Int): String = "%02d:%02d".format(sec / 60, sec % 60)
