package com.example.mikayala.ui.media

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.mikayala.ui.media.photo.PhotoEditorScreen
import com.example.mikayala.ui.media.video.VideoEditorScreen
import com.example.mikayala.util.ImageDecode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private data class BatchMediaDraft(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val isVideo: Boolean,
    val editedFile: File? = null,
    val previewThumbFile: File? = null,
    val caption: String = ""
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MultiMediaEditorScreen(
    uris: List<Uri>,
    initialQuality: SendQuality,
    onDismiss: () -> Unit,
    onSendBatch: (drafts: List<OutgoingDraft>, quality: SendQuality) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary

    var drafts by remember(uris) {
        mutableStateOf(
            uris.map { uri ->
                val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
                BatchMediaDraft(uri = uri, isVideo = mime.startsWith("video"))
            }
        )
    }
    var quality by remember { mutableStateOf(initialQuality) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    if (drafts.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val editing = editingIndex?.let { idx -> drafts.getOrNull(idx)?.let { idx to it } }
    if (editing != null) {
        val (idx, item) = editing
        if (item.isVideo) {
            VideoEditorScreen(
                videoUri = item.editedFile?.let(Uri::fromFile) ?: item.uri,
                initialQuality = quality,
                initialCaption = item.caption,
                showViewOnce = false,
                onDismiss = { editingIndex = null },
                onComplete = { exportedFile, cap, _ ->
                    editingIndex = null
                    scope.launch {
                        val thumbFile = withContext(Dispatchers.IO) {
                            ImageDecode.videoThumbnailFromFile(exportedFile.absolutePath)?.let { bytes ->
                                File(context.cacheDir, "thumb_${item.id}.webp").apply { writeBytes(bytes) }
                            }
                        }
                        drafts = drafts.mapIndexed { i, d ->
                            if (i == idx) d.copy(editedFile = exportedFile, previewThumbFile = thumbFile, caption = cap)
                            else d
                        }
                    }
                }
            )
        } else {
            PhotoEditorScreen(
                imageUri = item.editedFile?.let(Uri::fromFile) ?: item.uri,
                initialQuality = quality,
                initialCaption = item.caption,
                showViewOnce = false,
                onDismiss = { editingIndex = null },
                onComplete = { webpBytes, cap, _ ->
                    editingIndex = null
                    scope.launch {
                        val outFile = withContext(Dispatchers.IO) {
                            File(context.cacheDir, "batch_photo_${item.id}.webp").apply { writeBytes(webpBytes) }
                        }
                        drafts = drafts.mapIndexed { i, d ->
                            if (i == idx) d.copy(editedFile = outFile, caption = cap)
                            else d
                        }
                    }
                }
            )
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { drafts.size })
    val safePage = pagerState.currentPage.coerceIn(0, drafts.lastIndex)
    val currentDraft = drafts[safePage]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Barre du haut : Fermer, HD unique, Modifier/Découper, Retirer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    drafts.forEach { it.editedFile?.delete(); it.previewThumbFile?.delete() }
                    onDismiss()
                },
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .testTag("batch_close_button")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box {
                    TextButton(
                        onClick = { showQualityMenu = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("batch_quality_button")
                    ) {
                        Text(
                            text = when (quality) {
                                SendQuality.LOW -> "Éco"
                                SendQuality.STANDARD -> "Std"
                                SendQuality.HD -> "HD"
                            },
                            color = if (quality == SendQuality.HD) accent else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    DropdownMenu(expanded = showQualityMenu, onDismissRequest = { showQualityMenu = false }) {
                        SendQuality.entries.forEach { q ->
                            DropdownMenuItem(
                                text = { Text(q.label, fontWeight = if (quality == q) FontWeight.Bold else FontWeight.Normal) },
                                onClick = {
                                    showQualityMenu = false
                                    quality = q
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { editingIndex = safePage },
                    modifier = Modifier.testTag("batch_edit_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = if (currentDraft.isVideo) "Couper la vidéo" else "Modifier la photo",
                        tint = Color.White
                    )
                }

                IconButton(
                    onClick = {
                        val target = currentDraft
                        target.editedFile?.delete()
                        target.previewThumbFile?.delete()
                        val remaining = drafts.filterNot { it.id == target.id }
                        if (remaining.isEmpty()) {
                            onDismiss()
                        } else {
                            drafts = remaining
                        }
                    },
                    modifier = Modifier.testTag("batch_remove_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Retirer cet élément",
                        tint = Color.White
                    )
                }
            }
        }

        // Aperçu central paginé
        HorizontalPager(
            state = pagerState,
            key = { idx -> drafts[idx].id },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            val item = drafts[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                val model = item.editedFile ?: item.previewThumbFile ?: item.uri
                var videoThumb by remember(item.id, item.editedFile) { mutableStateOf<Any?>(item.previewThumbFile) }
                if (item.isVideo && videoThumb == null) {
                    LaunchedEffect(item.id, item.editedFile) {
                        val bytes = withContext(Dispatchers.IO) {
                            val src = item.editedFile
                            if (src != null) ImageDecode.videoThumbnailFromFile(src.absolutePath)
                            else ImageDecode.videoThumbnail(context, item.uri)
                        }
                        if (bytes != null) videoThumb = bytes
                    }
                }
                AsyncImage(
                    model = if (item.isVideo) (videoThumb ?: item.uri) else model,
                    contentDescription = if (item.isVideo) "Vidéo" else "Photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.isVideo) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.58f),
                        modifier = Modifier
                            .size(58.dp)
                            .clickable { editingIndex = page }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Éditer la vidéo",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bande de miniatures 44 dp en bas
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            itemsIndexed(drafts, key = { _, d -> d.id }) { idx, item ->
                val selected = idx == safePage
                var videoThumb by remember(item.id, item.editedFile) { mutableStateOf<Any?>(item.previewThumbFile) }
                if (item.isVideo && videoThumb == null) {
                    LaunchedEffect(item.id, item.editedFile) {
                        val bytes = withContext(Dispatchers.IO) {
                            val src = item.editedFile
                            if (src != null) ImageDecode.videoThumbnailFromFile(src.absolutePath)
                            else ImageDecode.videoThumbnail(context, item.uri)
                        }
                        if (bytes != null) videoThumb = bytes
                    }
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .border(
                            width = if (selected) 2.dp else 0.5.dp,
                            color = if (selected) accent else Color.White.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .background(Color.White.copy(alpha = 0.1f))
                        .clickable { scope.launch { pagerState.animateScrollToPage(idx) } },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = if (item.isVideo) (videoThumb ?: item.uri) else (item.editedFile ?: item.uri),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (item.isVideo) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier
                                .size(16.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .padding(2.dp)
                        )
                    }
                }
            }
        }

        // Légende par élément + bouton envoyer avec le nombre
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = currentDraft.caption,
                onValueChange = { text ->
                    drafts = drafts.mapIndexed { i, d -> if (i == safePage) d.copy(caption = text) else d }
                },
                placeholder = { Text("Légende (${safePage + 1}/${drafts.size})...", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                    focusedContainerColor = Color(0x66000000),
                    unfocusedContainerColor = Color(0x44000000)
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f),
                maxLines = 2
            )

            Spacer(modifier = Modifier.width(8.dp))

            Button(
                onClick = {
                    val out = drafts.map {
                        OutgoingDraft(
                            uri = it.uri,
                            isVideo = it.isVideo,
                            editedFile = it.editedFile,
                            caption = it.caption
                        )
                    }
                    if (out.isEmpty()) {
                        Toast.makeText(context, "Aucun média sélectionné", Toast.LENGTH_SHORT).show()
                    } else {
                        onSendBatch(out, quality)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.Black),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("batch_send_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("${drafts.size}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
