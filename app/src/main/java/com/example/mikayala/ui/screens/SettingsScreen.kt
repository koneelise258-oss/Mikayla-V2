package com.example.mikayala.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mikayala.BuildConfig
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import com.example.mikayala.data.model.ConnectionMode
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.*
import com.example.mikayala.ui.components.PairingDialog
import com.example.mikayala.ui.icons.AppleSvgIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: MikayalaRepository,
    onOpenWallpaper: () -> Unit = {},
    onOpenOfflineLink: () -> Unit = {}
) {
    val context = LocalContext.current
    val settings by repository.userSettings.collectAsStateWithLifecycle()
    val coupleSpace by repository.activeCoupleSpace.collectAsStateWithLifecycle()
    val rawMessages by repository.allMessages.collectAsStateWithLifecycle()
    val myUserId = remember { repository.getCurrentUserId() }
    val messages = remember(rawMessages, myUserId) {
        rawMessages.filter { !it.deletedFor.contains(myUserId) }
    }
    val vaultItems by repository.allVaultItems.collectAsStateWithLifecycle()
    var settingsSearch by remember { mutableStateOf("") }

    // Dialog & BottomSheet state toggles
    var showProfileModal by remember { mutableStateOf(false) }
    var showAppIconModal by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showDecoyPinDialog by remember { mutableStateOf(false) }
    var showPairingDialog by remember { mutableStateOf(false) }
    var showDissolveDialog by remember { mutableStateOf(false) }
    var showClearChatDialog by remember { mutableStateOf(false) }
    var showAnniversaryDialog by remember { mutableStateOf(false) }
    var showOnboardingScreen by remember { mutableStateOf(false) }
    var showSupabaseDialog by remember { mutableStateOf(false) }

    var section by rememberSaveable { mutableStateOf<String?>(null) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    val mainListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    val sectionListState = rememberLazyListState()
    LaunchedEffect(section) {
        if (section != null) sectionListState.scrollToItem(0)
    }

    val isAnyModalOpen = showProfileModal || showAppIconModal ||
            showPinDialog || showDecoyPinDialog || showPairingDialog ||
            showDissolveDialog || showClearChatDialog ||
            showAnniversaryDialog || showSupabaseDialog || showSignOutDialog

    // Un seul BackHandler avec priorité stricte : sous-écran plein écran > boîte de dialogue > sous-section
    BackHandler(enabled = showOnboardingScreen || isAnyModalOpen || section != null) {
        when {
            showOnboardingScreen -> showOnboardingScreen = false
            showProfileModal -> showProfileModal = false
            showAppIconModal -> showAppIconModal = false
            showPinDialog -> showPinDialog = false
            showDecoyPinDialog -> showDecoyPinDialog = false
            showPairingDialog -> showPairingDialog = false
            showDissolveDialog -> showDissolveDialog = false
            showClearChatDialog -> showClearChatDialog = false
            showAnniversaryDialog -> showAnniversaryDialog = false
            showSupabaseDialog -> showSupabaseDialog = false
            showSignOutDialog -> showSignOutDialog = false
            section != null -> section = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {



    val scope = rememberCoroutineScope()

    // Icône d'écran d'accueil à partir d'une photo (raccourci épinglé, voir util/CustomIconManager.kt)
    var customIconsVersion by remember { mutableStateOf(0) }
    fun applyCustomIcon(file: java.io.File) {
        val msg = when (com.example.mikayala.util.CustomIconManager.apply(context, file)) {
            com.example.mikayala.util.CustomIconManager.Result.PINNED_REQUESTED ->
                "Confirmez l'ajout de l'icône sur l'écran d'accueil. Vous pouvez ensuite retirer l'ancienne icône de l'écran d'accueil (l'appli reste dans la liste des applis)."
            com.example.mikayala.util.CustomIconManager.Result.UPDATED -> "Icône de l'écran d'accueil mise à jour"
            com.example.mikayala.util.CustomIconManager.Result.UNSUPPORTED -> "Ce téléphone ne permet pas d'ajouter une icône personnalisée."
            com.example.mikayala.util.CustomIconManager.Result.FAILED -> "Le téléphone a refusé l'icône personnalisée."
        }
        customIconsVersion++
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    }
    val customIconPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            val file = com.example.mikayala.util.CustomIconManager.importImage(context, it)
            if (file != null) applyCustomIcon(file)
            else Toast.makeText(context, "Impossible de lire cette photo", Toast.LENGTH_LONG).show()
        }
    }

    val isUploadingAvatar by repository.isUploadingAvatar.collectAsStateWithLifecycle()

    val myAvatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val error = repository.uploadProfileAvatarWithResult(it)
                if (error == null) {
                    Toast.makeText(context, "Photo de profil mise à jour", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // --- DIALOGS & MODALS ---

    // 1. Profile & Partner Nickname Modal
    if (showProfileModal) {
        var myName by remember { mutableStateOf(settings.displayName) }
        var myStatus by remember { mutableStateOf(settings.customStatus) }
        var myMood by remember { mutableStateOf(settings.moodEmoji) }
        val initialNick = remember { repository.getPrivatePartnerNickname() }
        var partnerNick by remember { mutableStateOf(initialNick) }
        var activeTab by remember { mutableIntStateOf(0) } // 0 = Mon Profil, 1 = Mon Partenaire

        Dialog(onDismissRequest = { showProfileModal = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = CardModalSurface,
                border = BorderStroke(1.dp, BorderHighlight),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Profils et surnoms",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    // Tab Switcher
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(com.example.mikayala.theme.MikayalaColors.surfaceSunken)
                            .padding(4.dp)
                    ) {
                        Surface(
                            onClick = { activeTab = 0 },
                            shape = RoundedCornerShape(10.dp),
                            color = if (activeTab == 0) AccentRose else Color.Transparent,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Mon Profil",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (activeTab == 0) Color.White else TextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        Surface(
                            onClick = { activeTab = 1 },
                            shape = RoundedCornerShape(10.dp),
                            color = if (activeTab == 1) AccentViolet else Color.Transparent,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Mon Partenaire",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (activeTab == 1) Color.White else TextSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (activeTab == 0) {
                        // Mon Profil
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(AccentRose.copy(alpha = 0.2f))
                                    .clickable(enabled = !isUploadingAvatar) {
                                        myAvatarPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                com.example.mikayala.ui.components.ProfileAvatar(
                                    url = settings.avatarUrl,
                                    contentDescription = "Ma photo de profil",
                                    tint = AccentRose,
                                    iconSize = 36.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isUploadingAvatar) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.45f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = AccentRose,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clickable(enabled = !isUploadingAvatar) {
                                        myAvatarPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(13.dp))
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Touche ta photo pour la changer : ton/ta partenaire la verra aussi.",
                            fontSize = 11.sp, color = TextSecondary, textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = myName,
                            onValueChange = { myName = it.take(50) },
                            singleLine = true,
                            label = { Text("Mon Nom / Pseudo") },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentRose, cursorColor = AccentRose),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = myStatus,
                            onValueChange = { myStatus = it.take(160) },
                            label = { Text("Mon Statut / Bio d'amour") },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentRose, cursorColor = AccentRose),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        // Partenaire : sa photo et son pseudo sont les SIENS (lui seul peut les changer).
                        // Ici on ne choisit qu'un surnom privé, visible uniquement sur ce téléphone.
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(AccentViolet.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            com.example.mikayala.ui.components.ProfileAvatar(
                                url = settings.partnerAvatarUrl,
                                contentDescription = "Photo de votre partenaire",
                                tint = AccentRose,
                                iconSize = 36.dp,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Sa photo et son pseudo sont choisis par ton/ta partenaire depuis son téléphone.",
                            fontSize = 11.sp, color = TextSecondary, textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = partnerNick,
                            onValueChange = { partnerNick = it.take(50) },
                            singleLine = true,
                            label = { Text("Surnom privé (visible seulement par toi)") },
                            placeholder = { Text("ex: Ma Reine ❤️, Mon Cœur...") },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentViolet, cursorColor = AccentViolet),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Laisse vide pour afficher son pseudo : ${repository.getPartnerPseudo().ifBlank { "son nom" }}",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // Avant : ce champ modifiable affichait la PRÉSENCE (« Vu à l'instant ») comme si
                        // c'était le statut d'amour. Désormais : statut écrit par le partenaire lui-même
                        // et dernière connexion, en lecture seule (on ne peut pas les modifier à sa place).
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, BorderSubtleWhite, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Text("Son statut d'amour", fontSize = 11.sp, color = TextSecondary)
                            Text(
                                settings.partnerBio.ifBlank { "Aucun statut pour l'instant" },
                                fontSize = 14.sp,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Dernière connexion", fontSize = 11.sp, color = TextSecondary)
                            Text(settings.partnerStatus.ifBlank { "Hors ligne" }, fontSize = 14.sp, color = TextPrimary)
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = {
                            val name = myName.trim()
                            if (name.isEmpty()) {
                                Toast.makeText(context, "Écris ton nom avant d'enregistrer.", Toast.LENGTH_SHORT).show()
                            } else {
                                if (name != settings.displayName || myStatus != settings.customStatus || myMood != settings.moodEmoji) {
                                    repository.updateProfile(name, myStatus, settings.avatarUrl, myMood)
                                }
                                val nickOk = partnerNick.trim() == initialNick || repository.setPartnerNickname(partnerNick)
                                Toast.makeText(
                                    context,
                                    if (nickOk) "Modifications enregistrées" else "Surnom impossible : aucun partenaire relié",
                                    Toast.LENGTH_SHORT
                                ).show()
                                showProfileModal = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (activeTab == 0) AccentRose else AccentViolet),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enregistrer les modifications", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }
    }

    // 2. Wallpaper Picker Modal


    // 3. App Icon & Camouflage Modal
    if (showAppIconModal) {
        // Changement RÉEL de l'icône de l'écran d'accueil (alias Android, voir util/AppIconManager.kt)
        var currentIcon by remember { mutableStateOf(com.example.mikayala.util.AppIconManager.current(context)) }
        Dialog(onDismissRequest = { showAppIconModal = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = CardModalSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Text(text = "Icône de l'application", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "L'icône change sur l'écran d'accueil. Le téléphone peut mettre quelques secondes à l'afficher, et certains lanceurs retirent le raccourci : l'application reste alors dans la liste des applications.",
                        fontSize = 12.sp, color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Spacer(modifier = Modifier.height(16.dp))
                    com.example.mikayala.util.AppIconManager.ICONS.chunked(3).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            row.forEach { icon ->
                                val selected = currentIcon == icon.id
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(84.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            if (icon.id != currentIcon) {
                                                if (com.example.mikayala.util.AppIconManager.apply(context, icon.id)) {
                                                    currentIcon = icon.id
                                                    Toast.makeText(context, "Icône « ${icon.label} » appliquée", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "Le téléphone a refusé le changement d'icône.", Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        }
                                        .padding(6.dp)
                                ) {
                                    // Aperçu dessiné depuis le Drawable : painterResource plante sur les
                                    // icônes adaptatives (Android 8+), ce qui fermait l'appli à l'ouverture.
                                    val previewBitmap = remember(icon.preview) {
                                        try {
                                            androidx.core.content.ContextCompat.getDrawable(context, icon.preview)
                                                ?.toBitmap(160, 160)?.asImageBitmap()
                                        } catch (_: Exception) { null }
                                    }
                                    if (previewBitmap != null) androidx.compose.foundation.Image(
                                        bitmap = previewBitmap,
                                        contentDescription = icon.label,
                                        modifier = Modifier
                                            .size(60.dp)
                                            .clip(CircleShape)
                                            .border(if (selected) 3.dp else 0.dp, if (selected) AccentRose else Color.Transparent, CircleShape)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = icon.label,
                                        fontSize = 11.sp,
                                        color = if (selected) TextPrimary else TextSecondary,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                    // --- Ma propre image ---
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = "Ma propre image", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text(
                        text = "Android n'autorise aucune appli à mettre une photo comme icône principale. Mikayla ajoute donc une icône avec votre photo sur l'écran d'accueil : elle ouvre l'appli, et sa photo peut être changée à tout moment. Vos anciennes images restent ici.",
                        fontSize = 12.sp, color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val history = remember(customIconsVersion) { com.example.mikayala.util.CustomIconManager.history(context) }
                    val currentCustom = remember(customIconsVersion) { com.example.mikayala.util.CustomIconManager.currentPath(context) }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Bouton d'import
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .border(2.dp, AccentRose, CircleShape)
                                .clickable { customIconPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        ) {
                            Text("+", fontSize = 26.sp, color = AccentRose, fontWeight = FontWeight.Bold)
                        }
                        history.forEach { file ->
                            val selected = file.absolutePath == currentCustom
                            Box {
                                coil.compose.AsyncImage(
                                    model = file,
                                    contentDescription = "Icône personnalisée",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .border(if (selected) 3.dp else 0.dp, if (selected) AccentRose else Color.Transparent, CircleShape)
                                        .clickable { applyCustomIcon(file) }
                                )
                                if (!selected) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xCC000000))
                                            .clickable {
                                                com.example.mikayala.util.CustomIconManager.delete(context, file)
                                                customIconsVersion++
                                            }
                                    ) {
                                        Text("×", fontSize = 13.sp, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { showAppIconModal = false }, modifier = Modifier.align(Alignment.End)) {
                        Text("Fermer", color = AccentRose)
                    }
                }
            }
        }
    }

    // 4. Font & Typography Modal


    // 5. Bubble Style Modal


    // 6. WhatsApp-Style Privacy & Security Modal


    // 7. WhatsApp-Style Chats & Media Modal


    // 9. Storage Manager Modal


    // 10. Anniversary & Couple Date Modal
    if (showAnniversaryDialog) {
        var loveQuoteInput by remember { mutableStateOf(coupleSpace.loveQuote) }
        Dialog(onDismissRequest = { showAnniversaryDialog = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = CardModalSurface,
                border = BorderStroke(1.dp, BorderHighlight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "Date de rencontre", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = loveQuoteInput,
                        onValueChange = { loveQuoteInput = it },
                        label = { Text("Citation / Devise de notre couple") },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentRose, cursorColor = AccentRose),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            repository.updateLoveTimeSettings(
                                anniversaryDate = coupleSpace.anniversaryDate,
                                partner1Name = coupleSpace.partner1Name,
                                partner2Name = coupleSpace.partner2Name,
                                loveQuote = loveQuoteInput
                            )
                            showAnniversaryDialog = false
                            Toast.makeText(context, "Enregistré", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRose),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enregistrer", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // PIN Dialog
    if (showPinDialog) {
        var newPin by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showPinDialog = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = CardModalSurface,
                border = BorderStroke(1.dp, BorderHighlight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "Code PIN", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 4) newPin = it },
                        label = { Text("Nouveau Code PIN (4 chiffres)") },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentRose, cursorColor = AccentRose),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            if (newPin.length == 4) {
                                repository.updatePinCode(newPin)
                                showPinDialog = false
                                Toast.makeText(context, "Code PIN mis à jour !", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentRose),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enregistrer", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Decoy PIN Dialog
    if (showDecoyPinDialog) {
        var newFakePin by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { showDecoyPinDialog = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = CardModalSurface,
                border = BorderStroke(1.dp, BorderHighlight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "Code leurre (calculatrice)", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = "Ce code secret ouvre une fausse calculatrice pour protéger votre intimité.", fontSize = 12.sp, color = TextSecondary)
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newFakePin,
                        onValueChange = { if (it.length <= 4) newFakePin = it },
                        label = { Text("Code Leurre (4 chiffres)") },
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentViolet, cursorColor = AccentViolet),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            if (newFakePin.length == 4) {
                                repository.updateDecoyPin(newFakePin)
                                showDecoyPinDialog = false
                                Toast.makeText(context, "Code Leurre mis à jour !", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentViolet),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Enregistrer", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Clear Chat Dialog
    if (showClearChatDialog) {
        AlertDialog(
            onDismissRequest = { showClearChatDialog = false },
            title = { Text("Effacer toutes les discussions ?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Cette action supprimera tous les messages locaux. Votre coffre fort et vos souvenirs restent intacts.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        repository.clearChatHistory()
                        showClearChatDialog = false
                        Toast.makeText(context, "Historique effacé", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MikayalaColors.danger)
                ) {
                    Text("Effacer", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearChatDialog = false }) {
                    Text("Annuler", color = TextSecondary)
                }
            },
            containerColor = CardModalSurface,
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Dissolve Couple Space Dialog
    if (showDissolveDialog) {
        AlertDialog(
            onDismissRequest = { showDissolveDialog = false },
            title = { Text("Dissocier l'Espace Couple ?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("Cette action déconnectera cet appareil de l'espace partagé avec ${settings.partnerNickname}.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        showDissolveDialog = false
                        repository.clearSession()
                        Toast.makeText(context, "Espace couple réinitialisé & Déconnexion.", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MikayalaColors.danger)
                ) {
                    Text("Dissocier", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDissolveDialog = false }) {
                    Text("Annuler", color = TextSecondary)
                }
            },
            containerColor = CardModalSurface,
            shape = RoundedCornerShape(20.dp)
        )
    }

    // Pairing Modal
    if (showPairingDialog) {
        PairingDialog(
            currentPairingCode = coupleSpace.pairingCode,
            isAlreadyPaired = coupleSpace.isPaired,
            onDismiss = { showPairingDialog = false },
            onJoinCouple = { code ->
                if (coupleSpace.isPaired) {
                    false
                } else {
                    val myName = settings.displayName.ifBlank { "Partenaire" }
                    val joined = repository.joinCoupleSpaceInSupabase(code, myName)
                    if (joined) {
                        Toast.makeText(context, "Espace couple synchronisé avec $code !", Toast.LENGTH_SHORT).show()
                    }
                    joined
                }
            },
            onOpenOtherDevices = {
                showPairingDialog = false
                showOnboardingScreen = true
            }
        )
    }

    // Préférences de notification : source de vérité = NotificationPrefs (persistant, local à l'appareil)
    var notifMode by remember { mutableStateOf(com.example.mikayala.util.NotificationPrefs.privacyMode(context)) }
    var notifSound by remember { mutableStateOf(com.example.mikayala.util.NotificationPrefs.sound(context)) }
    var notifVibration by remember { mutableStateOf(com.example.mikayala.util.NotificationPrefs.vibration(context)) }
    var notifCycle by remember { mutableStateOf(com.example.mikayala.util.NotificationPrefs.isEnabled(context, com.example.mikayala.util.NotificationPrefs.Category.CYCLE)) }
    var partnerVibEnabled by remember { mutableStateOf(com.example.mikayala.util.NotificationPrefs.partnerVibrationEnabled(context)) }
    var partnerVibQuiet by remember { mutableStateOf(com.example.mikayala.util.NotificationPrefs.partnerVibrationQuietNight(context)) }

    // --- MAIN SETTINGS SCREEN LAYOUT ---
    LazyColumn(
        state = if (section == null) mainListState else sectionListState,
        modifier = Modifier
            .fillMaxSize()
            .background(DeepNight)
            // Tablette : colonne centrée de 640 dp maximum, plus lisible qu'une liste étirée
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = com.example.mikayala.theme.Spacing.maxContentWidth)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 32.dp)
    ) {
        if (section != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { section = null },
                        modifier = Modifier.size(48.dp).testTag("settings_back_button")
                    ) {
                        Icon(AppleSvgIcons.Back, contentDescription = "Retour", tint = TextPrimary, modifier = Modifier.size(22.dp))
                    }
                    Text(
                        text = when (section) {
                            "couple" -> "Mon compte"
                            "privacy" -> "Confidentialité et sécurité"
                            "notifications" -> "Notifications"
                            "conversations" -> "Conversations"
                            "calls" -> "Appels"
                            "appearance" -> "Apparence"
                            "calendar_cycle" -> "Calendrier et cycle"
                            "games" -> "Jeux"
                            "storage" -> "Stockage et données"
                            else -> "P2P et connexion locale"
                        },
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary
                    )
                }
            }
        }
        // --- Pages dédiées : Notifications, Appels, Jeux, Calendrier & cycle (réglages appliqués immédiatement) ---
        if (section == "notifications") {
            item {
                // Permission refusée (Android 13+) ou notifications coupées dans les réglages système
                val systemEnabled = remember(section) {
                    androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
                }
                if (!systemEnabled) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MikayalaColors.danger.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth().clickable { openAppNotificationSettings(context) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Notifications bloquées par Android", fontWeight = FontWeight.Bold, color = MikayalaColors.danger, fontSize = 15.sp)
                            Text("Aucune notification ne peut s'afficher. Touchez ici pour les autoriser dans les réglages du téléphone.", color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MikayalaColors.secondarySoft,
                        modifier = Modifier.fillMaxWidth().clickable { openAppNotificationSettings(context) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = MikayalaColors.secondary, modifier = Modifier.size(18.dp))
                            Text("Notifications autorisées par Android", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MikayalaColors.secondary)
                        }
                    }
                }
            }
            item { BackgroundDeliveryCard(context) }
            item { SettingsGroupTitle("Affichage") }
            item {
                Column {
                    listOf(
                        Triple("romantic", "Nom et aperçu", "Affiche le prénom de l'expéditeur et le début du message"),
                        Triple("discreet", "Discret", "Affiche « Mikayla » et « Nouveau message »"),
                        Triple("weather_camouflage", "Camouflage météo", "Affiche une fausse notification météo"),
                        Triple("system_camouflage", "Camouflage système", "Affiche « Mise à jour système prête »")
                    ).forEach { (id, title, desc) ->
                        SettingsRadioRow(
                            selected = notifMode == id,
                            title = title,
                            subtitle = desc,
                            onClick = {
                                notifMode = id
                                repository.updateNotificationSettings(id, notifSound, notifVibration, notifCycle, settings.loveWidgetEnabled)
                            }
                        )
                    }
                }
            }
            item { SettingsGroupTitle("Son et vibration") }
            item {
                Column {
                    com.example.mikayala.util.NotificationPrefs.AVAILABLE_SOUNDS.forEach { (id, label) ->
                        SettingsRadioRow(
                            selected = notifSound == id,
                            title = label,
                            subtitle = if (id == com.example.mikayala.util.NotificationPrefs.SOUND_SILENT) "Coupe aussi la vibration" else "Sonnerie choisie dans les réglages du téléphone",
                            onClick = {
                                notifSound = id
                                repository.updateNotificationSettings(notifMode, id, notifVibration, notifCycle, settings.loveWidgetEnabled)
                            }
                        )
                    }
                    SettingsSwitchRow(
                        title = "Vibration",
                        subtitle = if (notifSound == com.example.mikayala.util.NotificationPrefs.SOUND_SILENT) "Indisponible en mode silencieux" else "Double pulsation façon battement de cœur",
                        checked = notifVibration && notifSound != com.example.mikayala.util.NotificationPrefs.SOUND_SILENT,
                        enabled = notifSound != com.example.mikayala.util.NotificationPrefs.SOUND_SILENT,
                        onCheckedChange = {
                            notifVibration = it
                            repository.updateNotificationSettings(notifMode, notifSound, it, notifCycle, settings.loveWidgetEnabled)
                        }
                    )
                    SettingsSwitchRow(
                        title = "Mon ou ma partenaire peut faire vibrer mon téléphone",
                        subtitle = "Vibration à distance (2, 3, 4 fois ou en continu)",
                        checked = partnerVibEnabled,
                        enabled = true,
                        onCheckedChange = {
                            partnerVibEnabled = it
                            com.example.mikayala.util.NotificationPrefs.setPartnerVibrationEnabled(context, it)
                        }
                    )
                    SettingsSwitchRow(
                        title = "Pas la nuit (23 h à 7 h)",
                        subtitle = "Si c'est bloqué, le petit mot arrive sans cette vibration",
                        checked = partnerVibQuiet,
                        enabled = partnerVibEnabled,
                        onCheckedChange = {
                            partnerVibQuiet = it
                            com.example.mikayala.util.NotificationPrefs.setPartnerVibrationQuietNight(context, it)
                        }
                    )
                    Text(
                        text = "Android 8+ : si vous modifiez une catégorie dans les réglages du téléphone, ce choix système reste prioritaire.",
                        fontSize = 11.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }
            item { SettingsGroupTitle("Catégories") }
            item {
                Column {
                    com.example.mikayala.util.NotificationPrefs.Category.values().forEach { category ->
                        NotificationCategorySwitch(category, onChanged = { cat, on ->
                            if (cat == com.example.mikayala.util.NotificationPrefs.Category.CYCLE) notifCycle = on
                        })
                    }
                }
            }
            item {
                SettingsCategoryRow(Icons.Rounded.Settings, TextSecondary, "Réglages système des notifications", "Autorisation, écran verrouillé, sons par catégorie") {
                    openAppNotificationSettings(context)
                }
            }
        }

        if (section == "storage") {
            item {
                var usage by remember { mutableStateOf<com.example.mikayala.util.StorageStats.Usage?>(null) }
                var refresh by remember { mutableIntStateOf(0) }
                LaunchedEffect(refresh) {
                    usage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.mikayala.util.StorageStats.measure(context) }
                }
                val fmt = com.example.mikayala.util.StorageStats::format
                Column {
                    SettingsGroupTitle("Sur cet appareil")
                    val u = usage
                    if (u == null) {
                        com.example.mikayala.ui.components.SoftLoading("Calcul de l'espace utilisé…")
                    } else {
                        SettingsInfoRow("Total utilisé", fmt(u.totalBytes))
                        SettingsInfoRow("Cache (images, fichiers temporaires)", fmt(u.cacheBytes))
                        SettingsInfoRow("Fichiers de l'application", fmt(u.filesBytes))
                        SettingsInfoRow("Données locales", fmt(u.databasesBytes))
                    }
                    SettingsInfoRow("Messages chargés", "${messages.size}")
                    SettingsInfoRow("Éléments du coffre", "${vaultItems.size}")
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsCategoryRow(Icons.Rounded.CleaningServices, AccentGold, "Vider le cache", "Libère de la place sans toucher aux messages, stickers ni médias en cours d'envoi.") {
                        scope.launch {
                            val freed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.mikayala.util.StorageStats.clearCache(context) }
                            Toast.makeText(context, "${fmt(freed)} libérés", Toast.LENGTH_SHORT).show()
                            refresh++
                        }
                    }
                    SettingsCategoryRow(Icons.Rounded.DeleteSweep, MikayalaColors.danger, "Effacer toutes les discussions", "Une confirmation sera demandée") { showClearChatDialog = true }
                    Text(
                        "Les messages et le coffre sont sauvegardés sur le serveur du couple : ils reviennent après une réinstallation.",
                        fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(4.dp)
                    )
                }
            }
        }

        if (section == "calls") {
            item {
                Column {
                    NotificationCategorySwitch(com.example.mikayala.util.NotificationPrefs.Category.CALLS)
                    SettingsCategoryRow(Icons.Rounded.Mic, VibrantCyan, "Autorisations micro et caméra", "Ouvre les autorisations de Mikayla dans Android") {
                        openAppDetailsSettings(context)
                    }
                }
            }
        }

        if (section == "games") {
            item {
                Column {
                    NotificationCategorySwitch(com.example.mikayala.util.NotificationPrefs.Category.GAMES)
                }
            }
        }

        if (section == "calendar_cycle") {
            item {
                Column {
                    NotificationCategorySwitch(com.example.mikayala.util.NotificationPrefs.Category.CALENDAR)
                    NotificationCategorySwitch(com.example.mikayala.util.NotificationPrefs.Category.CYCLE, onChanged = { _, on -> notifCycle = on })
                    Text(
                        text = "Les rappels du cycle affichent uniquement « Vous avez une nouvelle notification » : aucune donnée de santé n'apparaît sur l'écran verrouillé.",
                        fontSize = 11.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }
        }

        if (section == null) {
            item {
                val p = MikayalaColors
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paramètres",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.textPrimary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    OutlinedTextField(
                        value = settingsSearch,
                        onValueChange = { settingsSearch = it },
                        placeholder = { Text("Rechercher un réglage…", fontSize = 14.sp, color = p.textMuted) },
                        leadingIcon = { Icon(AppleSvgIcons.Search, contentDescription = null, tint = p.textSecondary, modifier = Modifier.size(18.dp)) },
                        trailingIcon = if (settingsSearch.isNotEmpty()) {
                            {
                                IconButton(onClick = { settingsSearch = "" }, modifier = Modifier.size(48.dp)) {
                                    Icon(AppleSvgIcons.Close, contentDescription = "Effacer la recherche", tint = p.textSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = p.accent,
                            unfocusedBorderColor = p.border,
                            focusedContainerColor = p.surfaceElevated,
                            unfocusedContainerColor = p.surfaceElevated
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        // --- 1. PROFIL HERO CARD EN HAUT (style iOS 18 & WhatsApp) ---
        if (section == null) {
            item {
                val p = MikayalaColors
                val days = remember(coupleSpace.anniversaryDate) {
                    java.util.concurrent.TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - (coupleSpace.anniversaryDate.takeIf { it > 0L } ?: System.currentTimeMillis())).coerceAtLeast(0)
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = p.surfaceElevated,
                    border = BorderStroke(0.5.dp, p.border),
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { showProfileModal = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(p.accentSoft)
                                .border(1.5.dp, Brush.linearGradient(listOf(p.accent, p.secondary)), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            com.example.mikayala.ui.components.ProfileAvatar(
                                url = settings.avatarUrl,
                                contentDescription = "Ma photo",
                                tint = p.accent,
                                iconSize = 30.dp,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isUploadingAvatar) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(text = settings.displayName.ifBlank { "Mon profil" }, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = p.textPrimary)
                            Text(text = settings.customStatus, fontSize = 13.sp, color = p.textSecondary, maxLines = 1)
                            if (coupleSpace.isPaired) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = p.secondarySoft,
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    Text(
                                        text = "Avec ${settings.partnerNickname.ifBlank { "votre partenaire" }} · $days j ensemble",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.secondary,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Modifier le profil", tint = p.textMuted)
                    }
                }
            }
        }
        if (section == null) {
            item {
                val p = MikayalaColors
                val q = settingsSearch.trim().lowercase()
                fun match(vararg words: String) = q.isEmpty() || words.any { it.lowercase().contains(q) }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Groupe 1 : Profil, Couple & Connexion
                    if (match("profil", "compte", "couple", "jumelage", "sauvegarde") || match("p2p", "sans internet", "hors-ligne", "connexion", "local")) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = p.surfaceElevated,
                            border = BorderStroke(0.5.dp, p.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                                if (match("profil", "compte", "couple", "jumelage", "sauvegarde")) {
                                    SettingsCategoryRow(AppleSvgIcons.Person, p.accent, "Couple et compte", "Profils, surnoms, jumelage, sauvegarde", modifier = Modifier.testTag("settings_cat_couple")) { section = "couple" }
                                }
                                if (match("profil", "compte", "couple", "jumelage", "sauvegarde") && match("p2p", "sans internet", "hors-ligne", "connexion", "local")) {
                                    HorizontalDivider(thickness = 0.5.dp, color = p.border)
                                }
                                if (match("p2p", "sans internet", "hors-ligne", "connexion", "local")) {
                                    SettingsCategoryRow(AppleSvgIcons.Wifi, p.secondary, "Liaison sans Internet", "Connexion directe entre vos deux téléphones", modifier = Modifier.testTag("settings_cat_connection")) { section = "connection" }
                                }
                            }
                        }
                    }

                    // Groupe 2 : Confidentialité & Notifications
                    if (match("confidentialité", "sécurité", "pin", "verrouillage", "empreinte", "lecture", "capture") || match("notifications", "son", "vibration", "alerte")) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = p.surfaceElevated,
                            border = BorderStroke(0.5.dp, p.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                                if (match("confidentialité", "sécurité", "pin", "verrouillage", "empreinte", "lecture", "capture")) {
                                    SettingsCategoryRow(AppleSvgIcons.Shield, p.accent, "Confidentialité", "Présence, accusés de lecture, codes PIN, verrouillage", modifier = Modifier.testTag("settings_cat_privacy")) { section = "privacy" }
                                }
                                if (match("confidentialité", "sécurité", "pin", "verrouillage", "empreinte", "lecture", "capture") && match("notifications", "son", "vibration", "alerte")) {
                                    HorizontalDivider(thickness = 0.5.dp, color = p.border)
                                }
                                if (match("notifications", "son", "vibration", "alerte")) {
                                    SettingsCategoryRow(AppleSvgIcons.Bell, AccentGold, "Notifications", "Aperçus, son, vibration, catégories", modifier = Modifier.testTag("settings_cat_notifications")) { section = "notifications" }
                                }
                            }
                        }
                    }

                    // Groupe 3 : Discussions, Appels, Apparence & Stockage
                    val showConv = match("discussions", "conversations", "fond", "écran", "wallpaper", "bulle", "police", "média", "galerie", "téléchargement")
                    val showCalls = match("appels", "micro", "caméra", "audio", "vidéo")
                    val showApp = match("apparence", "thème", "sombre", "clair", "icône", "couleur", "violet", "vert")
                    val showStor = match("stockage", "données", "cache", "espace", "effacer")
                    if (showConv || showCalls || showApp || showStor) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = p.surfaceElevated,
                            border = BorderStroke(0.5.dp, p.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                                if (showConv) {
                                    SettingsCategoryRow(AppleSvgIcons.Chat, p.secondary, "Discussions", "Fond d'écran, bulles, police, médias", modifier = Modifier.testTag("settings_cat_conversations")) { section = "conversations" }
                                    if (showCalls || showApp || showStor) HorizontalDivider(thickness = 0.5.dp, color = p.border)
                                }
                                if (showCalls) {
                                    SettingsCategoryRow(AppleSvgIcons.Phone, p.secondary, "Appels", "Notifications d'appel, micro et caméra", modifier = Modifier.testTag("settings_cat_calls")) { section = "calls" }
                                    if (showApp || showStor) HorizontalDivider(thickness = 0.5.dp, color = p.border)
                                }
                                if (showApp) {
                                    SettingsCategoryRow(AppleSvgIcons.Palette, p.accent, "Apparence", "Palette Violet & Vert, barre de navigation, thème, icône", modifier = Modifier.testTag("settings_cat_appearance")) { section = "appearance" }
                                    if (showStor) HorizontalDivider(thickness = 0.5.dp, color = p.border)
                                }
                                if (showStor) {
                                    SettingsCategoryRow(AppleSvgIcons.Storage, p.textSecondary, "Stockage et données", "Espace utilisé, cache, téléchargement auto", modifier = Modifier.testTag("settings_cat_storage")) { section = "storage" }
                                }
                            }
                        }
                    }

                    // Groupe 4 : Calendrier, Cycle & Jeux
                    val showCal = match("calendrier", "cycle", "anniversaire", "rappel")
                    val showGames = match("jeux", "morpion", "quiz", "tour")
                    if (showCal || showGames) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = p.surfaceElevated,
                            border = BorderStroke(0.5.dp, p.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                                if (showCal) {
                                    SettingsCategoryRow(AppleSvgIcons.Calendar, p.secondary, "Calendrier et cycle", "Anniversaire, rappels, notifications du cycle", modifier = Modifier.testTag("settings_cat_calendar_cycle")) { section = "calendar_cycle" }
                                    if (showGames) HorizontalDivider(thickness = 0.5.dp, color = p.border)
                                }
                                if (showGames) {
                                    SettingsCategoryRow(AppleSvgIcons.Gamepad, AccentGold, "Jeux", "Notifications d'invitation et de tour", modifier = Modifier.testTag("settings_cat_games")) { section = "games" }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- 2. SECTION: PERSONNALISATION VISUELLE & DESIGN ---

        if (section == "appearance" || section == "conversations") {
            item {
                LiveAppearancePreviewCard(settings = settings)
            }
        }

        if (section == "appearance") {
            item {
                val palette = MikayalaColors
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingRow(
                        icon = Icons.Rounded.AppShortcut,
                        iconTint = AccentGold,
                        title = "Icône de l'application",
                        subtitle = "14 icônes au choix, dont 4 violet & vert",
                        onClick = { showAppIconModal = true }
                    )

                    var loveFx by remember { mutableStateOf(com.example.mikayala.ui.effects.LoveEffects.isEnabled(context)) }
                    SettingsSwitchRow(
                        title = "Petites animations 💜💚",
                        subtitle = "Cœurs, papillons et étoiles de temps en temps, et au double appui",
                        checked = loveFx,
                        onCheckedChange = {
                            loveFx = it
                            com.example.mikayala.ui.effects.LoveEffects.setEnabled(context, it)
                            if (it) com.example.mikayala.ui.effects.LoveEffects.burst(com.example.mikayala.ui.effects.LoveEffects.Theme.MIXED, count = 14)
                        }
                    )

                    SettingsGroupTitle("Mode d'affichage")
                    val themeChoice = when {
                        settings.followSystemTheme -> "system"
                        settings.isDarkMode -> "dark"
                        else -> "light"
                    }
                    listOf(
                        Triple("light", "Clair", "Fond lumineux, lecture douce"),
                        Triple("dark", "Sombre", "Fond nuit violette, contraste reposant"),
                        Triple("system", "Comme le téléphone", "Suit automatiquement le réglage d'Android")
                    ).forEach { (id, label, desc) ->
                        SettingsRadioRow(themeChoice == id, label, desc) {
                            when (id) {
                                "system" -> repository.updateUiSettings { it.copy(followSystemTheme = true) }
                                "dark" -> repository.updateUiSettings { it.copy(followSystemTheme = false, isDarkMode = true) }
                                else -> repository.updateUiSettings { it.copy(followSystemTheme = false, isDarkMode = false) }
                            }
                        }
                    }

                    SettingsGroupTitle("Harmonie de couleurs")
                    SoftChatStyles.ACCENT_THEMES.forEach { (id, label) ->
                        val previewPal = paletteFor(palette.isDark, id)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(previewPal.accent, previewPal.secondary)))
                                    .border(1.dp, palette.borderStrong, CircleShape)
                            )
                            SettingsRadioRow(settings.accentTheme == id, label, "") {
                                repository.updateUiSettings { it.copy(accentTheme = id) }
                            }
                        }
                    }

                    SettingsGroupTitle("Barre de navigation")
                    SoftChatStyles.NAV_STYLES.forEach { (id, label) ->
                        val desc = when (id) {
                            "floating_glass" -> "Pilule flottante arrondie façon iOS / Glass"
                            "compact" -> "Barre épurée avec icônes seules"
                            else -> "Barre WhatsApp Material 3 avec pastille active"
                        }
                        SettingsRadioRow(settings.navBarStyle == id, label, desc) {
                            repository.updateUiSettings { it.copy(navBarStyle = id) }
                        }
                    }

                    SettingsGroupTitle("Disposition & En-tête")
                    SettingsSwitchRow(
                        title = "Compteur de jours dans l'en-tête",
                        subtitle = "Affiche un petit badge de jours ensemble à côté du prénom",
                        checked = settings.showLoveDaysInHeader,
                        onCheckedChange = { on -> repository.updateUiSettings { it.copy(showLoveDaysInHeader = on) } }
                    )
                    Text("Densité des messages", fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    SettingsRadioRow(settings.uiDensity != "compact", "Confortable", "Espacement aéré") {
                        repository.updateUiSettings { it.copy(uiDensity = "comfortable") }
                    }
                    SettingsRadioRow(settings.uiDensity == "compact", "Compacte", "Affiche plus de messages à l'écran") {
                        repository.updateUiSettings { it.copy(uiDensity = "compact") }
                    }
                }
            }
        }

        // --- 3. SECTION: ESPACE COUPLE & SURNOMS ---

        if (section == "couple" || section == "calendar_cycle") {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (section == "couple") {
                    SettingRow(
                        icon = Icons.Rounded.Loyalty,
                        iconTint = AccentRose,
                        title = "Profils et surnoms",
                        subtitle = "Votre nom, photo et statut ; surnom de votre partenaire (${settings.partnerNickname})",
                        onClick = { showProfileModal = true }
                    )
                    }

                    if (section == "calendar_cycle") {
                    SettingRow(
                        icon = Icons.Rounded.FavoriteBorder,
                        iconTint = AccentRose,
                        title = "Date de rencontre et anniversaire",
                        subtitle = "Compteur de jours ensemble et phrase du couple",
                        onClick = { showAnniversaryDialog = true }
                    )
                    }

                    if (section == "couple") {
                    SettingRow(
                        icon = Icons.Rounded.Vibration,
                        iconTint = VibrantCyan,
                        title = "Pense à moi",
                        subtitle = "Envoie une notification « je pense à toi » à votre partenaire",
                        onClick = {
                            scope.launch {
                                val sent = repository.sendLovePulse()
                                Toast.makeText(
                                    context,
                                    if (sent) "Envoyé à ${settings.partnerNickname}" else "Envoi impossible : vérifiez la connexion et le jumelage",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                    }

                    if (section == "couple") {
                    SettingRow(
                        icon = Icons.Rounded.QrCode,
                        iconTint = AccentViolet,
                        title = "Code du couple : ${coupleSpace.pairingCode}",
                        subtitle = "Afficher ou scanner le code QR du couple",
                        onClick = { showPairingDialog = true }
                    )
                    }

                    if (section == "couple") {
                    SettingRow(
                        icon = Icons.Rounded.AutoAwesome,
                        iconTint = VibrantCyan,
                        title = "Autres appareils",
                        subtitle = "Lier une tablette, rejoindre ou restaurer l'espace du couple",
                        onClick = { showOnboardingScreen = true }
                    )
                    }

                    if (section == "couple") {
                    val palette = MikayalaColors
                    // Choix Firebase/Supabase retiré : l'application fonctionne uniquement avec Supabase
                    SettingRow(
                        icon = AppleSvgIcons.Cloud,
                        iconTint = palette.accent,
                        title = "Serveur Supabase",
                        subtitle = if (repository.supabaseService.isConfigured()) {
                            "Connecté : messages, médias, coffre et notifications"
                        } else {
                            "Configurer l'URL et la clé du serveur"
                        },
                        onClick = { showSupabaseDialog = true }
                    )
                    }
                }
            }
        }
        }

        // --- 4. SECTION: CONFIDENTIALITÉ & SÉCURITÉ (STYLE WHATSAPP) ---

        if (section == "privacy") {
            item { SettingsGroupTitle("Visibilité") }
            item {
                Column {
                    SettingsSwitchRow(
                        title = "Accusés de lecture",
                        subtitle = "Votre partenaire voit quand vous avez lu ses messages",
                        checked = settings.readReceiptsEnabled,
                        onCheckedChange = { on -> repository.updateUiSettings { it.copy(readReceiptsEnabled = on) } }
                    )
                    SettingsSwitchRow(
                        title = "Dernière connexion",
                        subtitle = if (settings.lastSeenPrivacy != "nobody") "Votre activité récente est partagée avec votre partenaire" else "Votre activité n'est plus publiée",
                        checked = settings.lastSeenPrivacy != "nobody",
                        onCheckedChange = { on -> repository.updateUiSettings { it.copy(lastSeenPrivacy = if (on) "couple_only" else "nobody") } }
                    )
                }
            }
            item { SettingsGroupTitle("Protection de l'écran") }
            item {
                SettingsSwitchRow(
                    title = "Bloquer les captures d'écran",
                    subtitle = "Désactivé par défaut (écran noir sur recopie vidéo). Activez pour masquer les captures et miniatures.",
                    checked = settings.antiScreenshotEnabled || settings.screenBlurOnSwitch,
                    onCheckedChange = { on -> repository.updateUiSettings { it.copy(antiScreenshotEnabled = on, screenBlurOnSwitch = on) } }
                )
            }
            item { SettingsGroupTitle("Verrouillage") }
            item {
                Column {
                    SettingsSwitchRow(
                        title = "Déverrouillage par empreinte",
                        subtitle = if (settings.hasLocalPassword) "Proposé sur l'écran de verrouillage" else "Définissez d'abord un code PIN",
                        checked = settings.biometricEnabled,
                        enabled = settings.hasLocalPassword,
                        onCheckedChange = { on -> repository.updateUiSettings { it.copy(biometricEnabled = on) } }
                    )
                    Text(
                        text = "Verrouiller après",
                        fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                    )
                    listOf(0 to "Quelques secondes", 60 to "1 minute", 300 to "5 minutes", -1 to "Jamais").forEach { (secs, label) ->
                        SettingsRadioRow(
                            selected = settings.lockTimeoutSeconds == secs,
                            title = label,
                            subtitle = if (secs == 0) "Dès que vous quittez l'application (5 secondes de grâce)" else "",
                            onClick = { repository.updateLockTimeout(secs) }
                        )
                    }
                    SettingsCategoryRow(Icons.Rounded.Password, AccentRose, "Code PIN", if (settings.hasLocalPassword) "Modifier le code de déverrouillage" else "Créer un code de déverrouillage") { showPinDialog = true }
                    SettingsCategoryRow(Icons.Rounded.Calculate, AccentViolet, "Code leurre", "Un second code qui ouvre une calculatrice fonctionnelle") { showDecoyPinDialog = true }
                }
            }
        }

        if (section == "conversations") {
            item { SettingsGroupTitle("Saisie et envoi") }
            item {
                Column {
                    SettingsSwitchRow(
                        title = "Touche Entrée pour envoyer",
                        subtitle = "La touche du clavier envoie le message au lieu d'aller à la ligne",
                        checked = settings.enterIsSend,
                        onCheckedChange = { on -> repository.updateUiSettings { it.copy(enterIsSend = on) } }
                    )
                    Text("Qualité des photos envoyées", fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                    SettingsRadioRow(settings.photoUploadQuality != "standard", "Haute qualité", "Jusqu'à 2560 px, plus lourd") {
                        repository.updateUiSettings { it.copy(photoUploadQuality = "hd") }
                    }
                    SettingsRadioRow(settings.photoUploadQuality == "standard", "Économie de données", "Jusqu'à 1600 px, envoi plus rapide") {
                        repository.updateUiSettings { it.copy(photoUploadQuality = "standard") }
                    }
                }
            }
            item { SettingsGroupTitle("Apparence des messages") }
            item {
                val palette = MikayalaColors
                Column {
                    Text("Couleur de vos bulles", fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(start = 4.dp))
                    SoftChatStyles.BUBBLES.forEach { (id, label) ->
                        val sw = SoftChatStyles.bubble(id, palette, true).background
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.padding(start = 8.dp).size(18.dp).clip(CircleShape).background(sw).border(0.8.dp, palette.borderStrong, CircleShape))
                            SettingsRadioRow(settings.bubbleStyle == id, label, "") { repository.updateBubbleStyle(id) }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Arrondi des bulles : ${settings.bubbleCornerRadiusDp} dp", fontSize = 13.sp, color = TextSecondary, modifier = Modifier.padding(start = 4.dp))
                    Slider(
                        value = settings.bubbleCornerRadiusDp.toFloat(),
                        onValueChange = { v -> repository.updateUiSettings { it.copy(bubbleCornerRadiusDp = v.toInt()) } },
                        valueRange = 10f..26f,
                        colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                    )
                    SettingsSwitchRow(
                        title = "Pointes sur les bulles (style WhatsApp)",
                        subtitle = "Affine le coin inférieur des bulles reçues et envoyées",
                        checked = settings.showBubbleTails,
                        onCheckedChange = { on -> repository.updateUiSettings { it.copy(showBubbleTails = on) } }
                    )

                    SettingsCategoryRow(
                        icon = Icons.Rounded.Wallpaper,
                        tint = palette.accent,
                        title = "Fond d'écran",
                        subtitle = "Thèmes Love, couleurs, motifs ou ma photo avec aperçu en direct"
                    ) {
                        onOpenWallpaper()
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsSwitchRow(
                        title = "Afficher les médias reçus dans la galerie",
                        subtitle = "Enregistre automatiquement les photos et vidéos reçues (hors vue unique) dans la galerie",
                        checked = settings.mediaVisibilityInGallery,
                        onCheckedChange = { on -> repository.updateUiSettings { it.copy(mediaVisibilityInGallery = on) } }
                    )
                    Text("Téléchargement automatique des médias", fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                    listOf(
                        "wifi_and_data" to "Wi-Fi et données mobiles",
                        "wifi_only" to "Wi-Fi uniquement",
                        "never" to "Manuel uniquement"
                    ).forEach { (id, label) ->
                        SettingsRadioRow(settings.autoDownloadMedia == id, label, "") {
                            repository.updateUiSettings { it.copy(autoDownloadMedia = id) }
                        }
                    }
                }
            }
            item { SettingsGroupTitle("Texte") }
            item {
                Column {
                    Text("Taille du texte", fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(start = 4.dp))
                    listOf("small" to "Petite", "medium" to "Normale", "large" to "Grande", "xlarge" to "Très grande").forEach { (id, label) ->
                        SettingsRadioRow(settings.fontSizeScale == id, label, "") { repository.updateFontSize(id) }
                    }
                    Text("Police", fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                    listOf("default" to "Poppins (par défaut)", "system" to "Police du téléphone", "serif" to "Élégante (serif)", "cursive" to "Manuscrite").forEach { (id, label) ->
                        SettingsRadioRow(settings.fontFamilyPreference == id, label, "") { repository.updateFontFamily(id) }
                    }
                }
            }
            item { SettingsGroupTitle("Historique") }
            item {
                SettingsCategoryRow(Icons.Rounded.DeleteSweep, MikayalaColors.danger, "Effacer toutes les discussions", "Supprime l'historique de cet appareil (une confirmation sera demandée)") {
                    showClearChatDialog = true
                }
            }
        }

        if (section == "couple") {
            item { RecoveryCodeCard(repository) }
            item {
                SettingsCategoryRow(Icons.AutoMirrored.Rounded.Logout, MikayalaColors.danger, "Se déconnecter", "Quitte votre compte sur cet appareil. Le couple et les messages sont conservés.") {
                    showSignOutDialog = true
                }
            }
        }

        // --- 6. SECTION: MODES DE CONNEXION (2 OPTIONS) ---

        if (section == "connection") {
        item {
            val isOnline = settings.connectionMode == ConnectionMode.ONLINE
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = CardDark,
                border = BorderStroke(1.dp, BorderHighlight),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Option 1: Mode En Ligne
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isOnline) CardDarkElevated else com.example.mikayala.theme.MikayalaColors.surfaceSunken,
                        border = BorderStroke(1.2.dp, if (isOnline) VibrantCyan.copy(alpha = 0.6f) else BorderSubtleWhite),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                repository.updateConnectionMode(ConnectionMode.ONLINE)
                                Toast.makeText(context, "Mode en ligne activé", Toast.LENGTH_SHORT).show()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (isOnline) VibrantCyan.copy(alpha = 0.2f) else HoverStateWhite),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudSync,
                                    contentDescription = null,
                                    tint = if (isOnline) VibrantCyan else TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Option 1 : Mode En Ligne",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    if (isOnline) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = OnlinePresenceGreen.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = "ACTIF",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Black,
                                                color = OnlinePresenceGreen,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Connexion via Internet (Wi-Fi ou données mobiles). Messages synchronisés en continu.",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    lineHeight = 15.sp
                                )
                            }

                            RadioButton(
                                selected = isOnline,
                                onClick = {
                                    repository.updateConnectionMode(ConnectionMode.ONLINE)
                                    Toast.makeText(context, "Mode en ligne activé", Toast.LENGTH_SHORT).show()
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = VibrantCyan)
                            )
                        }
                    }

                    // Option 2: Mode Liaison Hors-Ligne
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (!isOnline) CardDarkElevated else com.example.mikayala.theme.MikayalaColors.surfaceSunken,
                        border = BorderStroke(1.2.dp, if (!isOnline) AccentRose.copy(alpha = 0.6f) else BorderSubtleWhite),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                repository.updateConnectionMode(ConnectionMode.OFFLINE_P2P)
                                onOpenOfflineLink()
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (!isOnline) AccentRose.copy(alpha = 0.2f) else HoverStateWhite),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    tint = if (!isOnline) AccentRose else TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Option 2 : Mode Hors-Ligne",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    if (!isOnline) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = AccentRose.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = "ACTIF",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Black,
                                                color = AccentRose,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Liaison directe entre vos deux téléphones, sans Internet (Wi-Fi local). Messages texte pour l'instant.",
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    lineHeight = 15.sp
                                )
                            }

                            RadioButton(
                                selected = !isOnline,
                                onClick = {
                                    repository.updateConnectionMode(ConnectionMode.OFFLINE_P2P)
                                    onOpenOfflineLink()
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = AccentRose)
                            )
                        }
                    }

                    Button(
                        onClick = { onOpenOfflineLink() },
                        colors = ButtonDefaults.buttonColors(containerColor = if (!isOnline) AccentRose else CardDarkElevated),
                        border = BorderStroke(1.dp, if (!isOnline) AccentRose else BorderSubtleWhite),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = TextPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Ouvrir la liaison directe",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
        }

        // --- 7. FOOTER: DISSOCIATION & À PROPOS ---
        if (section == null) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MikayalaColors.danger.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MikayalaColors.danger.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDissolveDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = MikayalaColors.danger, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Dissocier l'Espace Couple", color = MikayalaColors.danger, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
                Text(
                    text = "À propos · Mikayla version ${BuildConfig.VERSION_NAME}",
                    fontSize = 12.sp,
                    color = MikayalaColors.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
            }
        }
        }
    }

    if (showSignOutDialog) {
        var signingOut by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!signingOut) showSignOutDialog = false },
            title = { Text("Se déconnecter ?") },
            text = { Text("Vous ne recevrez plus de notifications sur cet appareil jusqu'à votre reconnexion.") },
            confirmButton = {
                TextButton(enabled = !signingOut, onClick = {
                    signingOut = true
                    scope.launch {
                        var ok = repository.signOut()
                        if (!ok) ok = repository.signOut(force = true)
                        signingOut = false
                        showSignOutDialog = false
                        if (ok) {
                            // Redémarre l'interface : retour à l'écran de connexion
                            (context as? android.app.Activity)?.recreate()
                        } else {
                            Toast.makeText(context, "Déconnexion impossible : vérifiez votre connexion Internet", Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text(if (signingOut) "Déconnexion…" else "Se déconnecter", color = MikayalaColors.danger) }
            },
            dismissButton = { TextButton(enabled = !signingOut, onClick = { showSignOutDialog = false }) { Text("Annuler") } }
        )
    }

    if (showSupabaseDialog) {
        val dialogCoroutineScope = rememberCoroutineScope()
        var urlInput by remember { mutableStateOf(repository.supabaseService.supabaseUrl) }
        var keyInput by remember { mutableStateOf(repository.supabaseService.supabaseKey) }
        var isTesting by remember { mutableStateOf(false) }
        var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

        AlertDialog(
            onDismissRequest = { showSupabaseDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = VibrantCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Configuration Supabase", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Renseignez vos identifiants Supabase (URL & Anon Key) pour synchroniser votre espace en temps réel sur le cloud.",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Supabase URL", fontSize = 11.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VibrantCyan,
                            unfocusedBorderColor = BorderSubtleWhite,
                            focusedLabelColor = VibrantCyan
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("Supabase Anon Key", fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VibrantCyan,
                            unfocusedBorderColor = BorderSubtleWhite,
                            focusedLabelColor = VibrantCyan
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            repository.updateSupabaseCredentials(urlInput, keyInput)
                            isTesting = true
                            dialogCoroutineScope.launch {
                                val result = repository.testSupabaseConnection()
                                isTesting = false
                                testResult = result
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VibrantCyan.copy(alpha = 0.2f), contentColor = VibrantCyan),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isTesting
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = VibrantCyan, strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Test en cours...", fontSize = 12.sp)
                        } else {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tester la connexion", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    testResult?.let { (success, msg) ->
                        Surface(
                            color = if (success) Color(0x227FAF93) else Color(0x22C4605C),
                            border = BorderStroke(1.dp, if (success) Color(0xFF7FAF93) else Color(0xFFC4605C)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                fontSize = 11.sp,
                                color = if (success) Color(0xFF7FAF93) else Color(0xFFC4605C),
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    repository.updateSupabaseCredentials(urlInput, keyInput)
                    Toast.makeText(context, "Configuration enregistrée", Toast.LENGTH_SHORT).show()
                    showSupabaseDialog = false
                }) {
                    Text("Enregistrer", color = VibrantCyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSupabaseDialog = false }) {
                    Text("Annuler", color = TextSecondary)
                }
            },
            containerColor = CardDark,
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (showOnboardingScreen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DeepNight)
        ) {
            OnboardingScreen(
                repository = repository,
                onCompleteOnboarding = { showOnboardingScreen = false },
                onBackToApp = { showOnboardingScreen = false }
            )
        }
    }
    }
}

@Composable
private fun SettingsInfoRow(label: String, value: String) {
    val p = MikayalaColors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 15.sp, color = p.textPrimary, modifier = Modifier.weight(1f))
        Text(value, fontSize = 15.sp, color = p.textSecondary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SettingsGroupTitle(text: String) {
    val p = MikayalaColors
    Text(
        text = text.uppercase(),
        fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = p.accent,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val p = MikayalaColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 16.sp, color = if (enabled) p.textPrimary else p.textSecondary)
            Text(text = subtitle, fontSize = 13.sp, color = p.textSecondary)
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = p.secondary)
        )
    }
}

@Composable
private fun SettingsRadioRow(selected: Boolean, title: String, subtitle: String, onClick: () -> Unit) {
    val p = MikayalaColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick, colors = RadioButtonDefaults.colors(selectedColor = p.accent))
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 15.sp, color = p.textPrimary)
            if (subtitle.isNotBlank()) Text(text = subtitle, fontSize = 12.sp, color = p.textSecondary)
        }
    }
}

/** Interrupteur d'une catégorie, lu et écrit directement dans NotificationPrefs (persistant, local). */
@Composable
private fun NotificationCategorySwitch(
    category: com.example.mikayala.util.NotificationPrefs.Category,
    onChanged: (com.example.mikayala.util.NotificationPrefs.Category, Boolean) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    var enabled by remember(category) {
        mutableStateOf(com.example.mikayala.util.NotificationPrefs.isEnabled(context, category))
    }
    SettingsSwitchRow(
        title = "Notifications : " + category.label.replaceFirstChar { it.lowercase() },
        subtitle = if (enabled) "Activées" else "Désactivées : rien n'est affiché pour cette catégorie",
        checked = enabled,
        onCheckedChange = {
            enabled = it
            com.example.mikayala.util.NotificationPrefs.setEnabled(context, category, it)
            onChanged(category, it)
        }
    )
}

/**
 * Notifications appli fermée : Android (et surtout Infinix, Tecno, Itel, Xiaomi, Samsung) ferme les
 * applications en arrière-plan pour économiser la batterie, ce qui bloque notifications et 2e coche.
 * Cette carte affiche l'état et ouvre directement le bon réglage.
 */
@Composable
private fun BackgroundDeliveryCard(context: Context) {
    var unrestricted by remember { mutableStateOf(isBatteryUnrestricted(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        unrestricted = isBatteryUnrestricted(context)
        onPauseOrDispose { }
    }
    val brand = android.os.Build.MANUFACTURER.lowercase()
    val brandTip = when {
        brand.contains("infinix") || brand.contains("tecno") || brand.contains("itel") ->
            "Sur ce téléphone, ouvrez aussi l'appli « Phone Master » (ou Gestionnaire) → Démarrage auto → activez Mikayla, et retirez Mikayla du nettoyage automatique."
        brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") ->
            "Sur ce téléphone, activez aussi « Démarrage automatique » pour Mikayla dans Paramètres → Applis."
        brand.contains("samsung") ->
            "Sur ce téléphone, vérifiez aussi que Mikayla n'est pas dans « Applis en veille » (Paramètres → Batterie)."
        brand.contains("huawei") || brand.contains("honor") ->
            "Sur ce téléphone, passez Mikayla en « Gestion manuelle » dans Paramètres → Batterie → Lancement d'applis, et activez tout."
        brand.contains("oppo") || brand.contains("realme") || brand.contains("vivo") || brand.contains("oneplus") ->
            "Sur ce téléphone, autorisez aussi « Démarrage automatique » et « Activité en arrière-plan » pour Mikayla."
        else -> "Si un nettoyeur ou un économiseur est installé, excluez-en Mikayla."
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (unrestricted) Color(0x2257A773) else Color(0x33C4A35C),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                if (unrestricted) "Notifications appli fermée : autorisées ✅" else "Notifications appli fermée : limitées ⚠️",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Text(
                if (unrestricted) "Android laisse Mikayla recevoir les messages en arrière-plan. $brandTip"
                else "L'économiseur de batterie peut bloquer les notifications et les doubles coches quand l'appli est fermée. Touchez ci-dessous puis choisissez « Autoriser ». $brandTip",
                color = TextSecondary,
                fontSize = 12.sp
            )
            Row(modifier = Modifier.padding(top = 8.dp)) {
                if (!unrestricted) {
                    Text(
                        "Autoriser en arrière-plan",
                        fontWeight = FontWeight.SemiBold,
                        color = AccentGold,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable { requestBatteryUnrestricted(context) }.padding(end = 18.dp, top = 4.dp, bottom = 4.dp)
                    )
                }
                Text(
                    "Réglages de l'appli",
                    fontWeight = FontWeight.SemiBold,
                    color = AccentGold,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { openAppDetailsSettings(context) }.padding(vertical = 4.dp)
                )
            }
        }
    }
}

/**
 * Code de récupération : à noter quelque part. Après une réinstallation ou une déconnexion,
 * « Récupérer mon Espace » avec ce code reconnecte le MÊME compte (couple, messages, coffre).
 */
@Composable
private fun RecoveryCodeCard(repository: com.example.mikayala.data.repository.MikayalaRepository) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var confirmRenew by remember { mutableStateOf(false) }
    val hasOne = remember(code) { repository.hasRecoveryCode() }
    fun generate() {
        loading = true
        scope.launch {
            val c = repository.createRecoveryCode()
            loading = false
            if (c != null) code = c
            else Toast.makeText(context, "Impossible de créer le code : vérifiez la connexion internet.", Toast.LENGTH_LONG).show()
        }
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0x22D9A441),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("Code de récupération 🔑", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                "Notez-le en lieu sûr. Si vous réinstallez l'application ou êtes déconnecté, ouvrez « Récupérer mon Espace » et saisissez ce code : vous retrouvez votre compte, votre couple et vos messages.",
                color = TextSecondary, fontSize = 12.sp
            )
            val shown = code
            if (shown != null) {
                Spacer(Modifier.height(10.dp))
                Text(shown, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Text("Ce code ne sera plus affiché. Un nouveau code remplace l'ancien.", color = AccentRose, fontSize = 11.sp)
                Row(modifier = Modifier.padding(top = 6.dp)) {
                    Text(
                        "Copier",
                        color = AccentGold, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Code Mikayla", shown))
                            Toast.makeText(context, "Code copié", Toast.LENGTH_SHORT).show()
                        }.padding(end = 18.dp, top = 4.dp, bottom = 4.dp)
                    )
                    Text(
                        "Partager",
                        color = AccentGold, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(android.content.Intent.EXTRA_TEXT, "Mon code de récupération Mikayla : $shown")
                            context.startActivity(android.content.Intent.createChooser(send, "Garder le code").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.padding(vertical = 4.dp)
                    )
                }
            } else {
                Text(
                    if (loading) "Création…" else if (hasOne) "Créer un nouveau code" else "Créer mon code de récupération",
                    color = AccentGold, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp).clickable(enabled = !loading) {
                        if (hasOne) confirmRenew = true else generate()
                    }.padding(vertical = 4.dp)
                )
            }
        }
    }
    if (confirmRenew) {
        AlertDialog(
            onDismissRequest = { confirmRenew = false },
            title = { Text("Nouveau code ?") },
            text = { Text("L'ancien code ne fonctionnera plus. Pensez à noter le nouveau.") },
            confirmButton = { TextButton(onClick = { confirmRenew = false; generate() }) { Text("Créer") } },
            dismissButton = { TextButton(onClick = { confirmRenew = false }) { Text("Annuler") } }
        )
    }
}

private fun isBatteryUnrestricted(context: Context): Boolean {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return true
    val pm = context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@android.annotation.SuppressLint("BatteryLife")
private fun requestBatteryUnrestricted(context: Context) {
    val direct = android.content.Intent(
        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:" + context.packageName)
    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(direct)
    } catch (_: Exception) {
        val list = android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.startActivity(list) } catch (_: Exception) { openAppDetailsSettings(context) }
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        // Android 7 : écran des détails de l'application
        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
    }
    intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    try { context.startActivity(intent) } catch (_: Exception) { openAppDetailsSettings(context) }
}

private fun openAppDetailsSettings(context: Context) {
    val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    try { context.startActivity(intent) } catch (_: Exception) {}
}

@Composable
private fun LiveAppearancePreviewCard(settings: com.example.mikayala.data.model.UserSettingsEntity) {
    val p = MikayalaColors
    val bgBrush = SoftChatStyles.wallpaper(settings.chatTheme, p)
    val inBubble = SoftChatStyles.bubble(settings.bubbleStyle, p, false)
    val outBubble = SoftChatStyles.bubble(settings.bubbleStyle, p, true)
    val r = settings.bubbleCornerRadiusDp.coerceIn(8, 28).dp
    val tail = if (settings.showBubbleTails) 4.dp else r
    Surface(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, p.borderStrong),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgBrush)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Aperçu en direct • ${SoftChatStyles.ACCENT_THEMES.firstOrNull { it.first == settings.accentTheme }?.second ?: "Violet & Émeraude"}",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.secondary
            )
            Surface(
                shape = RoundedCornerShape(topStart = r, topEnd = r, bottomStart = tail, bottomEnd = r),
                color = inBubble.background,
                border = if (inBubble.outlined) BorderStroke(1.dp, p.border) else null
            ) {
                Text(
                    text = "Coucou, j'aime beaucoup ce nouveau style WhatsApp !",
                    fontSize = 13.sp,
                    color = inBubble.text,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Surface(
                    shape = RoundedCornerShape(topStart = r, topEnd = r, bottomStart = r, bottomEnd = tail),
                    color = outBubble.background,
                    border = if (outBubble.outlined) BorderStroke(1.dp, p.borderStrong) else null
                ) {
                    Text(
                        text = "Violet & Vert émeraude, 100 % personnalisable.",
                        fontSize = 13.sp,
                        color = outBubble.text,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val p = MikayalaColors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, color = p.textPrimary)
            Text(text = subtitle, fontSize = 12.5.sp, color = p.textSecondary, maxLines = 2)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = p.textMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    iconTint: Color = AccentRose,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val p = MikayalaColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(iconTint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, color = p.textPrimary)
            Text(text = subtitle, fontSize = 12.5.sp, color = p.textSecondary, maxLines = 2)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = p.textMuted, modifier = Modifier.size(18.dp))
    }
}
