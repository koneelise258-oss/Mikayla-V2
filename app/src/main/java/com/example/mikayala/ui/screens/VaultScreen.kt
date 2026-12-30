package com.example.mikayala.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.mikayala.data.model.VaultItemEntity
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.theme.Spacing
import com.example.mikayala.ui.chat.ViewerVideoPage
import com.example.mikayala.ui.chat.ZoomablePhoto
import com.example.mikayala.ui.icons.AppleSvgIcons
import com.example.mikayala.util.vaultThumbRequest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun VaultScreen(
    repository: MikayalaRepository
) {
    // Coffre protégé par son propre code : redemandé à chaque retour sur l'onglet
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(!com.example.mikayala.util.VaultLock.hasPin(context)) }
    var showPinSettings by remember { mutableStateOf(false) }
    if (!unlocked) {
        com.example.mikayala.ui.components.VaultUnlockScreen(onUnlocked = { unlocked = true })
        return
    }
    if (showPinSettings) {
        com.example.mikayala.ui.components.VaultPinSettingsDialog(onDismiss = { showPinSettings = false })
    }
    Column(modifier = Modifier.fillMaxSize()) {
        val hasPin = com.example.mikayala.util.VaultLock.hasPin(context)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = { showPinSettings = true },
                modifier = Modifier.testTag("vault_pin_settings_button")
            ) {
                Icon(
                    imageVector = if (hasPin) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = null,
                    tint = MikayalaColors.secondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (hasPin) "Code du coffre" else "Protéger par un code",
                    fontSize = 13.sp,
                    color = MikayalaColors.secondary
                )
            }
        }
        Box(modifier = Modifier.weight(1f)) { VaultContent(repository) }
    }
}

@Composable
private fun VaultContent(
    repository: MikayalaRepository
) {
    val context = LocalContext.current
    val palette = MikayalaColors
    val vaultItems by repository.allVaultItems.collectAsStateWithLifecycle()
    val vaultUpload by repository.vaultUpload.collectAsStateWithLifecycle()
    val settingsForVault by repository.userSettings.collectAsStateWithLifecycle()
    val vaultScreenScope = rememberCoroutineScope()

    LaunchedEffect(Unit) { repository.refreshVault() }

    var selectedTypeFilter by remember { mutableStateOf("tout") }
    var selectedCategory by remember { mutableStateOf("tout") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedItemForPreview by remember { mutableStateOf<VaultItemEntity?>(null) }
    var showAddChoiceDialog by remember { mutableStateOf(false) }
    var showWriteNoteDialog by remember { mutableStateOf(false) }

    val mediaBatchPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val targetCategory = selectedCategory.takeIf { it != "tout" } ?: "souvenirs"
            repository.addVaultMedia(uris, targetCategory)
            Toast.makeText(context, "Ajout au coffre lancé…", Toast.LENGTH_SHORT).show()
        }
    }

    val typeFilters = listOf(
        "tout" to "Tout",
        "photos" to "Photos",
        "videos" to "Vidéos",
        "messages" to "Messages",
        "vocaux" to "Vocaux"
    )

    val albums = listOf(
        "tout" to "Tous",
        "intime" to "Intime",
        "souvenirs" to "Souvenirs",
        "projets" to "Projets",
        "sauvegardes" to "Sauvegardes"
    )

    val filteredItems = remember(vaultItems, selectedTypeFilter, selectedCategory, searchQuery) {
        vaultItems.filter { item ->
            val matchesAlbum = selectedCategory == "tout" || item.category == selectedCategory
            val matchesType = when (selectedTypeFilter) {
                "photos" -> item.type == "photo" || (item.type == "sticker" && item.mediaUrl.isNotBlank())
                "videos" -> item.type == "video"
                "vocaux" -> item.type == "audio"
                "messages" -> item.type !in setOf("photo", "video", "audio") && !(item.type == "sticker" && item.mediaUrl.isNotBlank())
                else -> true
            }
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.caption.contains(searchQuery, ignoreCase = true)
            matchesAlbum && matchesType && matchesQuery
        }.sortedByDescending { it.dateAdded }
    }

    val monthGroups = remember(filteredItems) {
        val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.FRENCH)
        filteredItems.groupBy { item ->
            val raw = monthFormat.format(Date(item.dateAdded.coerceAtLeast(1L)))
            raw.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.FRENCH) else ch.toString() }
        }
    }

    // Lecteur / visionneuse plein écran (tout reste masqué dans la grille, puis ouvert un par un ici)
    selectedItemForPreview?.let { initialItem ->
        VaultFullscreenViewer(
            items = filteredItems,
            initialItem = initialItem,
            partnerNickname = settingsForVault.partnerNickname,
            myUserId = repository.getCurrentUserId(),
            resolveUrl = { ref -> repository.resolveVaultMediaUrl(ref) },
            onDeleteItem = { item ->
                vaultScreenScope.launch {
                    val ok = repository.deleteVaultItem(item.id)
                    if (ok) {
                        if (filteredItems.size <= 1) selectedItemForPreview = null
                        Toast.makeText(context, "Élément supprimé du coffre", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Suppression impossible : vérifiez la connexion", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = { selectedItemForPreview = null }
        )
    }

    if (showAddChoiceDialog) {
        AlertDialog(
            onDismissRequest = { showAddChoiceDialog = false },
            containerColor = palette.modal,
            title = { Text("Ajouter au coffre", fontWeight = FontWeight.Bold, color = palette.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        onClick = {
                            showAddChoiceDialog = false
                            try {
                                mediaBatchPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            } catch (_: Exception) {
                                Toast.makeText(context, "Impossible d'ouvrir la galerie", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.5.dp, palette.borderStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .testTag("vault_add_media_option")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text("Photos et vidéos", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                                Text("50 Mo maximum par vidéo", fontSize = 12.sp, color = palette.textSecondary)
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            showAddChoiceDialog = false
                            showWriteNoteDialog = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.5.dp, palette.borderStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("vault_add_note_option")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.EditNote, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Écrire un mot", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddChoiceDialog = false }) { Text("Annuler") }
            }
        )
    }

    if (showWriteNoteDialog) {
        var newTitle by remember { mutableStateOf("") }
        var newCaption by remember { mutableStateOf("") }
        var selectedTextType by remember { mutableStateOf("note") }
        var saving by remember { mutableStateOf(false) }

        Dialog(onDismissRequest = { if (!saving) showWriteNoteDialog = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = palette.modal,
                border = BorderStroke(0.5.dp, palette.borderStrong),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "Nouveau mot", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            Triple("note", "Note", Icons.Rounded.EditNote),
                            Triple("letter", "Lettre d'amour", Icons.Rounded.Favorite)
                        ).forEach { (typeKey, label, icon) ->
                            val selected = selectedTextType == typeKey
                            Surface(
                                onClick = { selectedTextType = typeKey },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) palette.secondarySoft else palette.surfaceSunken,
                                border = BorderStroke(1.dp, if (selected) palette.secondary else palette.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (selected) palette.secondary else palette.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = label,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) palette.secondary else palette.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        label = { Text("Titre") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.border,
                            cursorColor = palette.accent
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = newCaption,
                        onValueChange = { newCaption = it },
                        label = { Text("Texte") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.accent,
                            unfocusedBorderColor = palette.border,
                            cursorColor = palette.accent
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 6
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        enabled = !saving && (newTitle.isNotBlank() || newCaption.isNotBlank()),
                        onClick = {
                            saving = true
                            val category = selectedCategory.takeIf { it != "tout" } ?: "souvenirs"
                            vaultScreenScope.launch {
                                val ok = repository.addVaultItem(
                                    title = newTitle.ifBlank { if (selectedTextType == "letter") "Lettre d'amour" else "Note" },
                                    type = selectedTextType,
                                    category = category,
                                    caption = newCaption
                                )
                                saving = false
                                if (ok) {
                                    showWriteNoteDialog = false
                                    Toast.makeText(context, "Enregistré dans le coffre", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Non enregistré : vérifiez la connexion", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("vault_save_button")
                    ) {
                        Text(if (saving) "Envoi…" else "Enregistrer", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = Spacing.maxContentWidth)
            .padding(horizontal = 14.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        // Recherche + Ajouter
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Rechercher dans le coffre...", color = palette.textMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(AppleSvgIcons.Search, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.border,
                    focusedContainerColor = palette.surfaceSunken,
                    unfocusedContainerColor = palette.surfaceSunken,
                    cursorColor = palette.accent
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("vault_search_input")
            )

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = { showAddChoiceDialog = true },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(palette.accent, palette.secondary)))
                    .testTag("vault_add_button")
            ) {
                Icon(AppleSvgIcons.Plus, contentDescription = "Ajouter au coffre", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }

        // Progression d'envoi galerie -> coffre
        vaultUpload?.let { upload ->
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(0.5.dp, palette.borderStrong),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ajout au coffre ${upload.done} / ${upload.total}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "50 Mo maximum par vidéo",
                            fontSize = 11.sp,
                            color = palette.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (upload.done.toFloat() / upload.total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        color = palette.accent,
                        trackColor = palette.surfaceSunken,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Filtres par type : Tout, Photos, Vidéos, Messages, Vocaux
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            typeFilters.forEach { (key, label) ->
                val selected = selectedTypeFilter == key
                Surface(
                    onClick = { selectedTypeFilter = key },
                    shape = RoundedCornerShape(18.dp),
                    color = if (selected) palette.accent else palette.surfaceSunken,
                    border = BorderStroke(0.5.dp, if (selected) palette.accent else palette.border),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("vault_filter_$key")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else palette.textSecondary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Albums
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Albums :",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textSecondary
            )
            albums.forEach { (catKey, catLabel) ->
                val isSelected = selectedCategory == catKey
                Surface(
                    onClick = { selectedCategory = catKey },
                    shape = RoundedCornerShape(11.dp),
                    color = if (isSelected) palette.surfaceElevated else Color.Transparent,
                    border = BorderStroke(0.5.dp, if (isSelected) palette.borderStrong else palette.border),
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .testTag("vault_cat_$catKey")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = catLabel,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) palette.textPrimary else palette.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Grille 3 colonnes regroupée par mois — zéro texte et zéro image nette
        if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                com.example.mikayala.ui.components.SoftEmptyState(
                    icon = AppleSvgIcons.Lock,
                    title = "Rien ici pour l'instant",
                    message = "Les photos, vidéos et mots ajoutés au coffre apparaîtront masqués ici."
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(108.dp),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                monthGroups.forEach { (monthTitle, itemsInMonth) ->
                    item(key = "month_$monthTitle", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = monthTitle,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 6.dp)
                        )
                    }
                    items(itemsInMonth, key = { it.id }) { item ->
                        VaultTile(
                            item = item,
                            resolve = { ref -> repository.resolveVaultMediaUrl(ref) },
                            onOpen = { selectedItemForPreview = item }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultTile(
    item: VaultItemEntity,
    resolve: suspend (String) -> String?,
    onOpen: () -> Unit
) {
    val p = MikayalaColors
    val context = LocalContext.current
    val ref = when (item.type) {
        "photo", "sticker" -> item.mediaUrl
        "video" -> item.thumbnailUrl.ifBlank {
            // Vidéos ajoutées avant cette version : miniature du message d'origine
            val path = item.mediaUrl.substringAfter("msgmedia:", "")
            if (path.contains("/video/")) "msgmedia:" + path.replace("/video/", "/photos/").substringBeforeLast('.') + ".webp" else ""
        }
        else -> ""
    }
    var url by remember(ref) { mutableStateOf<String?>(null) }
    LaunchedEffect(ref) {
        if (ref.isNotBlank()) url = resolve(ref)
    }
    val label = when (item.type) {
        "photo" -> "Photo"
        "video" -> "Vidéo"
        "audio" -> "Vocal"
        "letter" -> "Lettre"
        "sticker" -> "Sticker"
        else -> "Message"
    }
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(listOf(p.secondarySoft, p.surfaceElevated)))
            .clickable(onClickLabel = "Ouvrir", onClick = onOpen)
            .semantics { contentDescription = "$label, contenu masqué" },
        contentAlignment = Alignment.Center
    ) {
        url?.let { resolved ->
            AsyncImage(
                model = vaultThumbRequest(context, resolved, ref),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .18f)))
        }
        val icon = when (item.type) {
            "video" -> Icons.Rounded.PlayArrow
            "audio" -> Icons.Rounded.Mic
            "photo", "sticker" -> Icons.Rounded.VisibilityOff
            "letter" -> Icons.Rounded.Favorite
            else -> Icons.Rounded.ChatBubbleOutline
        }
        Box(
            Modifier
                .size(38.dp)
                .background(Color.Black.copy(alpha = .45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        if (ref.isBlank()) {
            val formattedDate = remember(item.dateAdded) {
                SimpleDateFormat("d MMM", Locale.FRENCH).format(Date(item.dateAdded))
            }
            Text(
                text = formattedDate,
                color = p.textSecondary,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            )
        }
        if (item.duration > 0) {
            Text(
                text = "%d:%02d".format(item.duration / 60, item.duration % 60),
                color = Color.White,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .background(Color.Black.copy(alpha = .55f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultFullscreenViewer(
    items: List<VaultItemEntity>,
    initialItem: VaultItemEntity,
    partnerNickname: String,
    myUserId: String,
    resolveUrl: suspend (String) -> String?,
    onDeleteItem: (VaultItemEntity) -> Unit,
    onDismiss: () -> Unit
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val palette = MikayalaColors
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Si l'application passe en arrière-plan, fermer l'élément ouvert : au retour, la grille est floutée.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                onDismiss()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val startIndex = remember(items, initialItem.id) {
        items.indexOfFirst { it.id == initialItem.id }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startIndex) { items.size.coerceAtLeast(1) }
    val currentItem = items.getOrNull(pagerState.currentPage) ?: initialItem

    var chromeVisible by remember(initialItem.id) { mutableStateOf(false) }
    var isCurrentPhotoZoomed by remember { mutableStateOf(false) }
    var confirmDelete by remember(currentItem.id) { mutableStateOf(false) }
    val dismissOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dragProgress = (abs(dismissOffsetY.value) / (dismissThresholdPx * 2.2f)).coerceIn(0f, 1f)
    val backdropAlpha = (1f - dragProgress * 0.75f).coerceIn(0.25f, 1f)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha))
        ) {
            HorizontalPager(
                state = pagerState,
                key = { idx -> items.getOrNull(idx)?.id ?: idx },
                beyondViewportPageCount = 1,
                pageSpacing = 16.dp,
                userScrollEnabled = true,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = 1f - dragProgress * 0.12f
                        scaleX = s
                        scaleY = s
                        translationY = dismissOffsetY.value
                    }
                    .then(
                        if (!isCurrentPhotoZoomed) {
                            Modifier.pointerInput(currentItem.id) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        scope.launch {
                                            if (abs(dismissOffsetY.value) >= dismissThresholdPx) {
                                                onDismiss()
                                            } else {
                                                dismissOffsetY.animateTo(
                                                    0f,
                                                    spring(stiffness = Spring.StiffnessMediumLow)
                                                )
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        scope.launch { dismissOffsetY.animateTo(0f) }
                                    }
                                ) { change, dragAmount ->
                                    change.consume()
                                    scope.launch {
                                        dismissOffsetY.snapTo(dismissOffsetY.value + dragAmount)
                                    }
                                }
                            }
                        } else Modifier
                    )
            ) { pageIdx ->
                val item = items.getOrNull(pageIdx) ?: return@HorizontalPager
                val needsMediaUrl = item.type in setOf("photo", "video", "audio") ||
                    (item.type == "sticker" && item.mediaUrl.isNotBlank())
                var retryTick by remember(item.id) { mutableIntStateOf(0) }
                var previewUrl by remember(item.id, item.mediaUrl) { mutableStateOf<String?>(null) }
                var thumbUrl by remember(item.id, item.thumbnailUrl) { mutableStateOf<String?>(null) }
                var loadingPreview by remember(item.id) { mutableStateOf(needsMediaUrl && item.mediaUrl.isNotBlank()) }
                var loadFailed by remember(item.id) { mutableStateOf(false) }

                LaunchedEffect(item.id, item.mediaUrl, retryTick) {
                    if (needsMediaUrl && item.mediaUrl.isNotBlank()) {
                        loadingPreview = true
                        loadFailed = false
                        val resolved = resolveUrl(item.mediaUrl)
                        previewUrl = resolved
                        loadFailed = resolved.isNullOrBlank()
                        loadingPreview = false
                    } else {
                        loadFailed = false
                        loadingPreview = false
                    }
                }

                LaunchedEffect(item.id, item.thumbnailUrl) {
                    val thumbRef = item.thumbnailUrl.ifBlank {
                        val path = item.mediaUrl.substringAfter("msgmedia:", "")
                        if (path.contains("/video/")) "msgmedia:" + path.replace("/video/", "/photos/").substringBeforeLast('.') + ".webp" else ""
                    }
                    if (thumbRef.isNotBlank()) {
                        thumbUrl = resolveUrl(thumbRef)
                    }
                }

                when {
                    item.type == "video" || item.type == "audio" -> {
                        ViewerVideoPage(
                            videoUrl = previewUrl,
                            thumbnailUrl = thumbUrl,
                            thumbnailCacheKey = item.thumbnailUrl.ifBlank { item.id },
                            isCurrentPage = pagerState.currentPage == pageIdx,
                            chromeVisible = chromeVisible,
                            controlsBottomPadding = 112.dp,
                            loadFailed = loadFailed || (item.mediaUrl.isBlank()),
                            onToggleChrome = { chromeVisible = !chromeVisible },
                            onRetry = { retryTick++ }
                        )
                    }
                    item.type == "photo" || (item.type == "sticker" && item.mediaUrl.isNotBlank()) -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            val resolved = previewUrl
                            when {
                                !resolved.isNullOrBlank() -> {
                                    val fullRequest = remember(resolved, item.mediaUrl) {
                                        ImageRequest.Builder(context)
                                            .data(resolved)
                                            .size(2560)
                                            .memoryCacheKey("vault_full:${item.id}")
                                            .crossfade(120)
                                            .build()
                                    }
                                    ZoomablePhoto(
                                        model = fullRequest,
                                        isCurrentPage = pagerState.currentPage == pageIdx,
                                        onTap = { chromeVisible = !chromeVisible },
                                        onZoomed = { z -> isCurrentPhotoZoomed = z },
                                        onError = { loadFailed = true },
                                        onSuccess = { loadFailed = false }
                                    )
                                }
                                loadingPreview -> {
                                    CircularProgressIndicator(color = Color.White)
                                }
                                else -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clickable { retryTick++ }
                                            .padding(24.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.BrokenImage,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.75f),
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "Fichier indisponible",
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Button(
                                            onClick = { retryTick++ },
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.secondary)
                                        ) {
                                            Text("Réessayer", color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        // Message, note ou lettre : texte complet, 18 sp, défilant, sur fond doux
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.background)
                                .pointerInput(item.id) {
                                    detectTapGestures(onTap = { chromeVisible = !chromeVisible })
                                }
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 68.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = palette.surfaceElevated,
                                border = BorderStroke(0.5.dp, palette.border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(22.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (item.title.isNotBlank()) {
                                        Text(
                                            text = item.title,
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = palette.textPrimary
                                        )
                                    }
                                    val bodyText = item.caption.ifBlank { item.title }
                                    Text(
                                        text = bodyText,
                                        fontSize = 18.sp,
                                        lineHeight = 27.sp,
                                        color = palette.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val addedByMe = currentItem.addedBy.isNotBlank() && currentItem.addedBy == myUserId
            val whoAdded = when {
                addedByMe -> "Ajouté par toi"
                currentItem.addedBy.isNotBlank() -> "Ajouté par ${partnerNickname.ifBlank { "ton partenaire" }}"
                else -> ""
            }
            val whenAdded = remember(currentItem.dateAdded) {
                if (currentItem.dateAdded > 0) {
                    SimpleDateFormat("d MMM yyyy 'à' HH'h'mm", Locale.FRANCE).format(Date(currentItem.dateAdded))
                } else ""
            }
            val isTextNote = currentItem.type !in setOf("photo", "video", "audio") &&
                !(currentItem.type == "sticker" && currentItem.mediaUrl.isNotBlank())

            // Barre du haut
            AnimatedVisibility(
                visible = chromeVisible || isTextNote,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.68f), Color.Transparent)))
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                    }
                    if (items.size > 1) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${items.size}",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(48.dp)) {
                        Icon(AppleSvgIcons.Trash, contentDescription = "Supprimer du coffre", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Légende en bas (toujours cachée tant qu'on n'appuie pas pour photo/vidéo/vocal)
            AnimatedVisibility(
                visible = chromeVisible || isTextNote,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    if (!isTextNote && currentItem.title.isNotBlank()) {
                        Text(currentItem.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    if (!isTextNote && currentItem.caption.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(currentItem.caption, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
                    }
                    val meta = listOf(whoAdded, whenAdded).filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(meta, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    }
                }
            }

            if (confirmDelete) {
                AlertDialog(
                    onDismissRequest = { confirmDelete = false },
                    title = { Text("Supprimer ce souvenir ?") },
                    text = { Text("Il sera supprimé du coffre pour vous deux. Cette action est définitive.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmDelete = false
                            onDeleteItem(currentItem)
                        }) { Text("Supprimer", color = palette.danger) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmDelete = false }) { Text("Annuler") }
                    }
                )
            }
        }
    }
}
