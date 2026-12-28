package com.example.mikayala.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.mikayala.theme.MikayalaColors

/** Fenêtre sécurisée (captures bloquées, sans cache) pour afficher une photo ou vidéo à vue unique. */
@Composable
fun ViewOnceDialog(
    url: String?,
    isVideo: Boolean,
    onRetryFetch: () -> Unit,
    onConsumedAndClosed: () -> Unit,
    onDismissWithoutConsuming: () -> Unit
) {
    val palette = MikayalaColors
    var viewed by remember(url) { mutableStateOf(false) }
    var loadError by remember(url) { mutableStateOf(false) }
    var retryTick by remember { mutableIntStateOf(0) }

    val close: () -> Unit = {
        if (viewed) onConsumedAndClosed() else onDismissWithoutConsuming()
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            when {
                url.isNullOrBlank() -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = palette.secondary, strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isVideo) "Chargement de la vidéo…" else "Chargement de la photo…",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(onClick = onRetryFetch) {
                            Text("Réessayer", color = palette.secondary)
                        }
                    }
                }

                isVideo -> {
                    key(url, retryTick) {
                        ViewOnceVideoContent(
                            url = url,
                            onFirstFrame = { viewed = true },
                            onError = { loadError = true }
                        )
                    }
                }

                else -> {
                    key(url, retryTick) {
                        val context = LocalContext.current
                        val request = remember(context, url, retryTick) {
                            ImageRequest.Builder(context)
                                .data(url)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.DISABLED)
                                .build()
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = "Photo à vue unique",
                            contentScale = ContentScale.Fit,
                            onSuccess = {
                                loadError = false
                                viewed = true
                            },
                            onError = {
                                loadError = true
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            if (loadError) {
                Column(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.88f), RoundedCornerShape(16.dp))
                        .padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (isVideo) Icons.Rounded.VideocamOff else Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isVideo) "Vidéo non chargée" else "Photo non chargée",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Elle n’a pas été consommée. Vérifiez votre connexion.",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            loadError = false
                            retryTick++
                            onRetryFetch()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.secondary)
                    ) {
                        Text("Réessayer", color = Color.White)
                    }
                }
            }

            // En-tête minimaliste
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.62f)
                ) {
                    Text(
                        text = if (isVideo) "Vidéo à vue unique" else "Photo à vue unique",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                IconButton(
                    onClick = close,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color.Black.copy(alpha = 0.62f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Fermer",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ViewOnceVideoContent(
    url: String,
    onFirstFrame: () -> Unit,
    onError: () -> Unit
) {
    val context = LocalContext.current
    val exoPlayer = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    onFirstFrame()
                }

                override fun onPlayerError(error: PlaybackException) {
                    onError()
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
}
