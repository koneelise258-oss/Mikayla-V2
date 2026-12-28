package com.example.mikayala.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.mikayala.data.model.MessageEntity
import com.example.mikayala.theme.AccentGold
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.ChatTextHelpers
import com.example.mikayala.util.ImageDecode
import com.example.mikayala.util.mediaRequest

@Composable
fun AlbumMessageItem(
    items: List<MessageEntity>,
    isSender: Boolean,
    currentUserId: String,
    timeFormatted: String,
    isSelected: Boolean,
    isHighlighted: Boolean,
    videoThumbnailUrls: Map<String, String>,
    onRequestVideoThumbnail: (MessageEntity) -> Unit,
    onItemClick: (MessageEntity) -> Unit,
    onRetryItem: (MessageEntity) -> Unit,
    onLongPress: () -> Unit
) {
    val palette = MikayalaColors
    val spacing = 3.dp
    val worstStatus = worstAlbumStatus(items)
    val anyStarred = items.any { it.isStarred }
    val highlightColor = when {
        isHighlighted -> palette.secondary.copy(alpha = 0.24f)
        isSelected -> palette.accent.copy(alpha = 0.22f)
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(highlightColor)
            .padding(vertical = 2.dp),
        contentAlignment = if (isSender) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surfaceElevated,
            border = BorderStroke(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) palette.accent else palette.borderStrong
            ),
            shadowElevation = 2.dp,
            modifier = Modifier.widthIn(max = 270.dp).width(268.dp)
        ) {
            Box(modifier = Modifier.padding(spacing)) {
                when (items.size) {
                    2 -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            modifier = Modifier.fillMaxWidth().height(166.dp)
                        ) {
                            AlbumTile(
                                message = items[0],
                                currentUserId = currentUserId,
                                videoThumbnailUrls = videoThumbnailUrls,
                                onRequestVideoThumbnail = onRequestVideoThumbnail,
                                onClick = { onItemClick(items[0]) },
                                onRetry = { onRetryItem(items[0]) },
                                onLongPress = onLongPress,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            AlbumTile(
                                message = items[1],
                                currentUserId = currentUserId,
                                videoThumbnailUrls = videoThumbnailUrls,
                                onRequestVideoThumbnail = onRequestVideoThumbnail,
                                onClick = { onItemClick(items[1]) },
                                onRetry = { onRetryItem(items[1]) },
                                onLongPress = onLongPress,
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }

                    3 -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            modifier = Modifier.fillMaxWidth().height(216.dp)
                        ) {
                            AlbumTile(
                                message = items[0],
                                currentUserId = currentUserId,
                                videoThumbnailUrls = videoThumbnailUrls,
                                onRequestVideoThumbnail = onRequestVideoThumbnail,
                                onClick = { onItemClick(items[0]) },
                                onRetry = { onRetryItem(items[0]) },
                                onLongPress = onLongPress,
                                modifier = Modifier.weight(1.3f).fillMaxHeight()
                            )
                            Column(
                                verticalArrangement = Arrangement.spacedBy(spacing),
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            ) {
                                AlbumTile(
                                    message = items[1],
                                    currentUserId = currentUserId,
                                    videoThumbnailUrls = videoThumbnailUrls,
                                    onRequestVideoThumbnail = onRequestVideoThumbnail,
                                    onClick = { onItemClick(items[1]) },
                                    onRetry = { onRetryItem(items[1]) },
                                    onLongPress = onLongPress,
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                )
                                AlbumTile(
                                    message = items[2],
                                    currentUserId = currentUserId,
                                    videoThumbnailUrls = videoThumbnailUrls,
                                    onRequestVideoThumbnail = onRequestVideoThumbnail,
                                    onClick = { onItemClick(items[2]) },
                                    onRetry = { onRetryItem(items[2]) },
                                    onLongPress = onLongPress,
                                    modifier = Modifier.weight(1f).fillMaxWidth()
                                )
                            }
                        }
                    }

                    else -> {
                        val extraCount = (items.size - 4).coerceAtLeast(0)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(spacing),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                                modifier = Modifier.fillMaxWidth().height(130.dp)
                            ) {
                                AlbumTile(
                                    message = items[0],
                                    currentUserId = currentUserId,
                                    videoThumbnailUrls = videoThumbnailUrls,
                                    onRequestVideoThumbnail = onRequestVideoThumbnail,
                                    onClick = { onItemClick(items[0]) },
                                    onRetry = { onRetryItem(items[0]) },
                                    onLongPress = onLongPress,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                                AlbumTile(
                                    message = items[1],
                                    currentUserId = currentUserId,
                                    videoThumbnailUrls = videoThumbnailUrls,
                                    onRequestVideoThumbnail = onRequestVideoThumbnail,
                                    onClick = { onItemClick(items[1]) },
                                    onRetry = { onRetryItem(items[1]) },
                                    onLongPress = onLongPress,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                                modifier = Modifier.fillMaxWidth().height(130.dp)
                            ) {
                                AlbumTile(
                                    message = items[2],
                                    currentUserId = currentUserId,
                                    videoThumbnailUrls = videoThumbnailUrls,
                                    onRequestVideoThumbnail = onRequestVideoThumbnail,
                                    onClick = { onItemClick(items[2]) },
                                    onRetry = { onRetryItem(items[2]) },
                                    onLongPress = onLongPress,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                                AlbumTile(
                                    message = items[3],
                                    currentUserId = currentUserId,
                                    videoThumbnailUrls = videoThumbnailUrls,
                                    onRequestVideoThumbnail = onRequestVideoThumbnail,
                                    overflowCount = extraCount,
                                    onClick = { onItemClick(items[3]) },
                                    onRetry = { onRetryItem(items[3]) },
                                    onLongPress = onLongPress,
                                    modifier = Modifier.weight(1f).fillMaxHeight()
                                )
                            }
                        }
                    }
                }

                // Heure et coche uniques pour tout l'album (état le moins avancé)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (anyStarred) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = "Favori",
                                tint = AccentGold,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                        Text(
                            text = timeFormatted,
                            fontSize = 10.5.sp,
                            color = Color.White.copy(alpha = 0.94f)
                        )
                        if (isSender) {
                            AlbumStatusIcon(status = worstStatus)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumTile(
    message: MessageEntity,
    currentUserId: String,
    videoThumbnailUrls: Map<String, String>,
    onRequestVideoThumbnail: (MessageEntity) -> Unit,
    overflowCount: Int = 0,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = MikayalaColors
    val isVideo = message.type == "video"

    LaunchedEffect(message.id, message.coupleId, isVideo) {
        if (isVideo) onRequestVideoThumbnail(message)
    }

    val displayUrl = if (isVideo) videoThumbnailUrls[message.id] else message.mediaUrl
    val cacheKey = if (isVideo && message.coupleId.isNotBlank()) {
        ImageDecode.videoThumbnailPath(message.coupleId, message.id)
    } else {
        message.storagePath
    }
    val groupedReactions = ChatTextHelpers.groupReactions(message.reactions, currentUserId)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surfaceSunken)
            .combinedClickable(
                onClick = {
                    if (message.status == "failed") onRetry() else onClick()
                },
                onLongClick = onLongPress
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!displayUrl.isNullOrBlank()) {
            AsyncImage(
                model = mediaRequest(context, displayUrl, cacheKey),
                contentDescription = if (isVideo) "Vidéo de l’album" else "Photo de l’album",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isVideo) {
            Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(30.dp)
            )
        }

        if (isVideo && message.status != "pending" && message.status != "failed" && overflowCount == 0) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.56f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Lire la vidéo",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        if (message.status == "pending") {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else if (message.status == "failed") {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Réessayer",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Réessayer",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (overflowCount > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+$overflowCount",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (groupedReactions.isNotEmpty() && overflowCount == 0) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = palette.modal.copy(alpha = 0.92f),
                border = BorderStroke(0.5.dp, palette.border),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
            ) {
                Text(
                    text = groupedReactions.joinToString("") { it.emoji },
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun AlbumStatusIcon(status: String) {
    val palette = MikayalaColors
    when (status) {
        "read" -> Icon(Icons.Rounded.DoneAll, contentDescription = "Lu", tint = palette.secondary, modifier = Modifier.size(13.dp))
        "delivered" -> Icon(Icons.Rounded.DoneAll, contentDescription = "Reçu", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(13.dp))
        "sent" -> Icon(Icons.Rounded.Done, contentDescription = "Envoyé", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(13.dp))
        "failed" -> Icon(Icons.Rounded.ErrorOutline, contentDescription = "Échec", tint = palette.danger, modifier = Modifier.size(13.dp))
        else -> Icon(Icons.Rounded.Schedule, contentDescription = "Envoi", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
    }
}
