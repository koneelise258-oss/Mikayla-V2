package com.example.mikayala.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.example.mikayala.R
import com.example.mikayala.BuildConfig
import com.example.mikayala.util.QRCodeGenerator
import com.example.mikayala.ui.components.QRScanner
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class OnboardingStep {
    LANDING,
    CREATE_SPACE,
    JOIN_SPACE,
    LINK_TABLET,
    RECOVERY
}

const val PAIRING_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

fun generatePairingCode(): String {
    return "MIK-" + (1..4).map { PAIRING_CODE_ALPHABET.random() }.joinToString("")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    repository: MikayalaRepository,
    onCompleteOnboarding: () -> Unit,
    onBackToApp: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val coupleSpace by repository.activeCoupleSpace.collectAsState()
    val userSettings by repository.userSettings.collectAsState()

    val initialStepStr = remember { repository.getPrefs().getString("initial_onboarding_step", "") ?: "" }

    var currentStep by remember {
        mutableStateOf(
            when {
                coupleSpace.pairingCode.isNotEmpty() && !coupleSpace.isPaired -> OnboardingStep.CREATE_SPACE
                initialStepStr == "create" -> OnboardingStep.CREATE_SPACE
                initialStepStr == "join" -> OnboardingStep.JOIN_SPACE
                else -> OnboardingStep.LANDING
            }
        )
    }

    // State for create space
    var createName by remember { mutableStateOf(userSettings.displayName.ifEmpty { "Partenaire 1" }) }
    var selectedAvatarIndex by remember { mutableIntStateOf(0) }
    var generatedCode by remember {
        mutableStateOf(if (coupleSpace.pairingCode.isNotEmpty() && !coupleSpace.isPaired) coupleSpace.pairingCode else "")
    }
    var isCreatingSpace by remember { mutableStateOf(false) }
    var isWaitingPartner by remember { mutableStateOf(coupleSpace.pairingCode.isNotEmpty() && !coupleSpace.isPaired) }
    var isPartnerConnected by remember { mutableStateOf(coupleSpace.pairingCode.isNotEmpty() && coupleSpace.isPaired) }

    // Init code if already waiting
    LaunchedEffect(Unit) {
        if (coupleSpace.pairingCode.isNotEmpty() && !coupleSpace.isPaired) {
            generatedCode = coupleSpace.pairingCode
        }
    }

    LaunchedEffect(isWaitingPartner) {
        if (isWaitingPartner && generatedCode.isNotEmpty()) {
            while (true) {
                delay(3000)
                val partnerName = repository.checkPartnerConnectedInSupabase(generatedCode)
                if (partnerName != null) {
                    isPartnerConnected = true
                    isWaitingPartner = false
                    Toast.makeText(context, "$partnerName vient de se connecter", Toast.LENGTH_LONG).show()
                    break
                }
            }
        }
    }

    // State for join space
    var joinName by remember { mutableStateOf("") }
    var joinCode by remember { mutableStateOf("") }
    var isJoiningLoading by remember { mutableStateOf(false) }
    var joinErrorMessage by remember { mutableStateOf<String?>(null) }
    var showCameraScanner by remember { mutableStateOf(false) }

    // State for link tablet
    var selectedPartnerOwner by remember { mutableStateOf("partner1") } // "partner1" or "partner2"
    var linkCode by remember { mutableStateOf("") }
    var isLinkingLoading by remember { mutableStateOf(false) }
    var linkSuccess by remember { mutableStateOf(false) }
    var linkError by remember { mutableStateOf<String?>(null) }

    // State for recovery
    var recoveryKey by remember { mutableStateOf("") }
    var isRecoveryLoading by remember { mutableStateOf(false) }
    var recoverySuccess by remember { mutableStateOf(false) }
    var recoveryError by remember { mutableStateOf<String?>(null) }

    // Avatar list
    val avatarPresets = listOf("💜", "🌹", "🪽", "🌟", "👑", "💖")

    // Dark landing theme canvas
    val darkBg = DeepNight
    val cardBg = com.example.mikayala.theme.MikayalaColors.surface
    val cardElevated = com.example.mikayala.theme.MikayalaColors.surfaceElevated

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(darkBg)
    ) {
        // Glowing Background Lights
        // (halo lumineux décoratif retiré : style Soft, et rendu plus léger)


        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (currentStep != OnboardingStep.LANDING) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentStep = OnboardingStep.LANDING
                            joinErrorMessage = null
                            linkError = null
                            recoveryError = null
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(cardElevated)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Retour",
                            tint = TextPrimary
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(44.dp))
                }

                Text(
                    text = "Mikayla",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                val canShowClose = (currentStep != OnboardingStep.LANDING) || (coupleSpace.isPaired && onBackToApp != null)
                if (canShowClose) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (currentStep != OnboardingStep.LANDING) {
                                currentStep = OnboardingStep.LANDING
                                joinErrorMessage = null
                                linkError = null
                                recoveryError = null
                            } else if (coupleSpace.isPaired && onBackToApp != null) {
                                onBackToApp()
                            }
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(cardElevated)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Fermer",
                            tint = TextSecondary
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(44.dp))
                }
            }

            // Animated Screen Content
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = {
                    fadeIn(animationSpec = tween(300)) + slideInHorizontally { it / 2 } togetherWith
                            fadeOut(animationSpec = tween(200)) + slideOutHorizontally { -it / 2 }
                },
                label = "onboarding_step_transition"
            ) { step ->
                when (step) {
                    OnboardingStep.LANDING -> {
                        LandingView(
                            onSelectStep = { selected ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentStep = selected
                            }
                        )
                    }
                    OnboardingStep.CREATE_SPACE -> {
                        CreateSpaceView(
                            name = createName,
                            onNameChange = { createName = it },
                            selectedAvatar = avatarPresets[selectedAvatarIndex],
                            avatarPresets = avatarPresets,
                            onSelectAvatar = { selectedAvatarIndex = it },
                            generatedCode = generatedCode,
                            isWaitingPartner = isWaitingPartner,
                            isPartnerConnected = isPartnerConnected,
                            isCreating = isCreatingSpace,
                            onStartWaiting = {
                                val newCode = generatePairingCode()
                                isCreatingSpace = true
                                android.util.Log.d("SupabaseDiag", "[CREATE] Tentative de création d'un espace")
                                coroutineScope.launch {
                                    val success = repository.createCoupleSpaceInSupabase(newCode, createName.ifEmpty { "Partenaire 1" })
                                    isCreatingSpace = false
                                    val backendLabel = "Supabase"
                                    if (success) {
                                        generatedCode = newCode
                                        isWaitingPartner = true
                                        repository.updateProfile(createName.ifEmpty { "Partenaire 1" }, "En ligne", "", avatarPresets[selectedAvatarIndex])
                                        Toast.makeText(context, "Espace $backendLabel créé avec succès", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Erreur $backendLabel : impossible de créer l'espace.", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            onComplete = {
                                repository.updateProfile(createName.ifEmpty { "Partenaire 1" }, "En ligne avec mon cœur", "", avatarPresets[selectedAvatarIndex])
                                onCompleteOnboarding()
                            }
                        )
                    }
                    OnboardingStep.JOIN_SPACE -> {
                        JoinSpaceView(
                            name = joinName,
                            onNameChange = { joinName = it },
                            code = joinCode,
                            onCodeChange = { joinCode = it.uppercase() },
                            isLoading = isJoiningLoading,
                            errorMessage = joinErrorMessage,
                            onOpenScanner = { showCameraScanner = true },
                            onSubmit = {
                                if (joinCode.length < 4) {
                                    joinErrorMessage = "Code invalide. Veuillez saisir un code complet."
                                    return@JoinSpaceView
                                }
                                isJoiningLoading = true
                                joinErrorMessage = null
                                coroutineScope.launch {
                                    val joined = repository.joinCoupleSpaceInSupabase(joinCode, joinName.ifEmpty { "Partenaire 2" })
                                    isJoiningLoading = false
                                    val backendLabel = "Supabase"
                                    if (joined) {
                                        // (Avant : MON nom était enregistré comme nom du partenaire, ce qui écrasait
                                        // le pseudo de la personne qui avait créé l'espace.)
                                        Toast.makeText(context, "Espace rejoint via $backendLabel", Toast.LENGTH_SHORT).show()
                                        onCompleteOnboarding()
                                    } else {
                                        joinErrorMessage = "Impossible de se connecter à l'espace avec ce code."
                                    }
                                }
                            }
                        )
                    }
                    OnboardingStep.LINK_TABLET -> {
                        LinkTabletView(
                            selectedOwner = selectedPartnerOwner,
                            onSelectOwner = { selectedPartnerOwner = it },
                            code = linkCode,
                            onCodeChange = { linkCode = it.uppercase() },
                            isLoading = isLinkingLoading,
                            linkSuccess = linkSuccess,
                            errorMessage = linkError,
                            onSubmit = {
                                if (linkCode.length < 4) {
                                    linkError = "Code de couple invalide ou incomplet."
                                    return@LinkTabletView
                                }
                                isLinkingLoading = true
                                linkError = null
                                coroutineScope.launch {
                                    val linked = repository.joinCoupleSpaceInSupabase(linkCode, if (selectedPartnerOwner == "partner1") "Partenaire 1" else "Partenaire 2")
                                    isLinkingLoading = false
                                    linkSuccess = linked
                                    val backendLabel = "Supabase"
                                    if (linked) {
                                        Toast.makeText(context, "Tablette synchronisée via $backendLabel", Toast.LENGTH_LONG).show()
                                    } else {
                                        linkError = "Échec de la liaison avec le serveur $backendLabel."
                                    }
                                }
                            },
                            onComplete = onCompleteOnboarding
                        )
                    }
                    OnboardingStep.RECOVERY -> {
                        RecoveryView(
                            recoveryKey = recoveryKey,
                            onKeyChange = { recoveryKey = it.uppercase() },
                            isLoading = isRecoveryLoading,
                            isSuccess = recoverySuccess,
                            errorMessage = recoveryError,
                            onSubmit = {
                                val cleanedKey = recoveryKey.trim()
                                if (cleanedKey.length < 4) {
                                    recoveryError = "Code non reconnu. Saisissez au moins 4 caractères."
                                    return@RecoveryView
                                }
                                isRecoveryLoading = true
                                recoveryError = null
                                coroutineScope.launch {
                                    // Code de récupération (MIKA-XXXX-XXXX-XXXX) : reconnexion au compte d'origine
                                    val normalized = cleanedKey.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
                                    if (normalized.startsWith("MIKA") || normalized.length == 12) {
                                        val (ok, err) = repository.restoreWithRecoveryCode(cleanedKey)
                                        if (!ok) {
                                            isRecoveryLoading = false
                                            recoveryError = err ?: "Code de récupération inconnu."
                                            return@launch
                                        }
                                    }
                                    val foundByUid = repository.findExistingCoupleSpace()
                                    val foundByCode = if (!foundByUid) {
                                        repository.checkPartnerConnectedInSupabase(cleanedKey) != null
                                    } else true
                                    isRecoveryLoading = false
                                    if (foundByUid || foundByCode) {
                                        recoverySuccess = true
                                        Toast.makeText(context, "Espace restauré intégralement", Toast.LENGTH_LONG).show()
                                    } else {
                                        recoveryError = "Aucun espace trouvé pour ce compte ou ce code."
                                    }
                                }
                            },
                            onComplete = onCompleteOnboarding
                        )
                    }
                }
            }

            if (BuildConfig.DEBUG) {
                Text(
                    text = "BUILD CURRENT-2026 • v1.1 • DEBUG",
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp, top = 2.dp)
                )
            }
        }

        // Camera QR Code Scanner Sheet Modal
        if (showCameraScanner) {
            CameraScannerModal(
                onDismiss = { showCameraScanner = false },
                onCodeScanned = { scannedCode ->
                    joinCode = scannedCode
                    showCameraScanner = false
                    Toast.makeText(context, "Code scanné : $scannedCode", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}

// ==============================================================================
// 1. LANDING VIEW
// ==============================================================================
@Composable
fun LandingView(
    onSelectStep: (OnboardingStep) -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // Logo statique (ancienne animation « pulsation » et halo lumineux retirés)
        Image(
            painter = painterResource(id = R.drawable.ic_mikayala_logo),
            contentDescription = "Mikayla",
            modifier = Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(24.dp))
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Espace de Couple Intime",
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "L'application privée créée pour vous deux",
            fontSize = 13.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(28.dp))

        // 4 Stylized Option Cards
        LandingOptionCard(
            title = "Créer un nouvel espace",
            subtitle = "Générez un code à 6 caractères & invitez votre âme sœur",
            icon = Icons.Rounded.AutoAwesome,
            accentColor = VibrantCyan,
            badgeText = "Nouveau Couple ✨",
            onClick = { onSelectStep(OnboardingStep.CREATE_SPACE) }
        )

        Spacer(modifier = Modifier.height(12.dp))

        LandingOptionCard(
            title = "Rejoindre mon/ma partenaire",
            subtitle = "Entrez le code unique ou scannez le QR Code direct",
            icon = Icons.Rounded.VolunteerActivism,
            accentColor = AccentRose,
            badgeText = "Code Reçu 🤝",
            onClick = { onSelectStep(OnboardingStep.JOIN_SPACE) }
        )

        Spacer(modifier = Modifier.height(12.dp))

        LandingOptionCard(
            title = "Lier une tablette / nouvel appareil",
            subtitle = "Synchronisez un second écran sans altérer les données distantes",
            icon = Icons.Rounded.TabletAndroid,
            accentColor = AccentViolet,
            badgeText = "Multi-Écrans 📱",
            onClick = { onSelectStep(OnboardingStep.LINK_TABLET) }
        )

        Spacer(modifier = Modifier.height(12.dp))

        LandingOptionCard(
            title = "Récupérer mon espace existant",
            subtitle = "Restaurez votre historique via votre clé de secours",
            icon = Icons.Rounded.VpnKey,
            accentColor = WarningGold,
            badgeText = "Restauration 🔑",
            onClick = { onSelectStep(OnboardingStep.RECOVERY) }
        )

        Spacer(modifier = Modifier.height(30.dp))
    }
}

@Composable
fun LandingOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    badgeText: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = com.example.mikayala.theme.MikayalaColors.surface,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .padding(18.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.15f))
                    .border(BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    lineHeight = 16.sp
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

// ==============================================================================
// 2. CREATE SPACE VIEW
// ==============================================================================
@Composable
fun CreateSpaceView(
    name: String,
    onNameChange: (String) -> Unit,
    selectedAvatar: String,
    avatarPresets: List<String>,
    onSelectAvatar: (Int) -> Unit,
    generatedCode: String,
    isWaitingPartner: Boolean,
    isPartnerConnected: Boolean,
    isCreating: Boolean = false,
    onStartWaiting: () -> Unit,
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (isWaitingPartner) "Espace partagé ✨" else "Créer votre Espace ✨",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = if (isWaitingPartner) "Partagez ce code avec votre partenaire pour qu'il/elle rejoigne votre espace privé." else "Configurez votre profil pour générer votre code unique",
            fontSize = 12.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        if (!isWaitingPartner) {
            // Input Prénom
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                label = { Text("Votre Prénom", color = TextSecondary) },
                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = VibrantCyan) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                    unfocusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                    focusedBorderColor = VibrantCyan,
                    unfocusedBorderColor = BorderSubtleWhite,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Avatar selector
            Text(
                text = "Choisissez votre Avatar / Symbole",
                fontSize = 12.sp,
                color = TextSecondary,
                modifier = Modifier.align(Alignment.Start)
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(avatarPresets.size) { index ->
                    val preset = avatarPresets[index]
                    val isSelected = selectedAvatar == preset
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) VibrantCyan.copy(alpha = 0.25f) else com.example.mikayala.theme.MikayalaColors.surface)
                            .border(
                                BorderStroke(2.dp, if (isSelected) VibrantCyan else BorderSubtleWhite),
                                CircleShape
                            )
                            .clickable { onSelectAvatar(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = preset, fontSize = 22.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        if (isWaitingPartner && generatedCode.isNotEmpty()) {
            // Interactive Canvas QR Code
            InteractiveQRCodeCanvas(code = generatedCode, sizeDp = 180)

            Spacer(modifier = Modifier.height(14.dp))

            // Pairing Code Banner
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = com.example.mikayala.theme.MikayalaColors.surface,
                border = BorderStroke(1.dp, AccentRose.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Code Mikayla", generatedCode))
                        Toast.makeText(context, "Code copié : $generatedCode", Toast.LENGTH_SHORT).show()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(text = "Code de Jumelage", fontSize = 11.sp, color = TextSecondary)
                        Text(text = generatedCode, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = AccentRose, letterSpacing = 3.sp)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(imageVector = Icons.Rounded.ContentCopy, contentDescription = "Copier", tint = AccentRose, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Copier", fontSize = 12.sp, color = AccentRose, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Connection Status & Realtime Listener
        if (isPartnerConnected) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = OnlinePresenceGreen.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, OnlinePresenceGreen)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = OnlinePresenceGreen)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = "Partenaire connecté(e) en temps réel ! 🎉", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = OnlinePresenceGreen)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onComplete,
                colors = ButtonDefaults.buttonColors(containerColor = VibrantCyan),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(text = "Accéder à notre Espace 💖", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
        } else if (isWaitingPartner) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = AccentRose, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text(text = "En attente de votre partenaire...", fontSize = 13.sp, color = AccentRose)
            }
        } else {
            Button(
                onClick = onStartWaiting,
                enabled = !isCreating,
                colors = ButtonDefaults.buttonColors(containerColor = AccentViolet),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isCreating) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = TextPrimary, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = "Création de l'espace...", fontSize = 14.sp, color = TextPrimary)
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Générer mon code de couple ✨", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

// ==============================================================================
// 3. JOIN SPACE VIEW
// ==============================================================================
@Composable
fun JoinSpaceView(
    name: String,
    onNameChange: (String) -> Unit,
    code: String,
    onCodeChange: (String) -> Unit,
    isLoading: Boolean,
    errorMessage: String?,
    onOpenScanner: () -> Unit,
    onSubmit: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Rejoindre mon/ma Partenaire 🤝",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Saisissez le code fourni par votre partenaire pour synchroniser vos deux téléphones",
            fontSize = 12.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(22.dp))

        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            label = { Text("Votre Prénom", color = TextSecondary) },
            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, tint = AccentRose) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                unfocusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                focusedBorderColor = AccentRose,
                unfocusedBorderColor = BorderSubtleWhite,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Code Input Field
        OutlinedTextField(
            value = code,
            onValueChange = onCodeChange,
            label = { Text("Code à 6 caractères (ex: LOVE26)", color = TextSecondary) },
            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = AccentRose) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                unfocusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                focusedBorderColor = AccentRose,
                unfocusedBorderColor = BorderSubtleWhite,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(14.dp))

        // QR Scanner Camera Button
        Button(
            onClick = onOpenScanner,
            colors = ButtonDefaults.buttonColors(containerColor = com.example.mikayala.theme.MikayalaColors.surfaceElevated),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AccentViolet.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = AccentViolet)
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Ouvrir le Scanner Caméra QR Code 📷", fontSize = 13.sp, color = AccentViolet, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Error message handling
        if (errorMessage != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AccentRose.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, AccentRose),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = AccentRose)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = errorMessage, fontSize = 12.sp, color = AccentRose)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Submit Button
        Button(
            onClick = onSubmit,
            enabled = !isLoading,
            colors = ButtonDefaults.buttonColors(containerColor = AccentRose),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = TextPrimary, strokeWidth = 2.dp)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Favorite, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Rejoindre l'Espace de Couple 💖", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

// ==============================================================================
// 4. LINK TABLET VIEW
// ==============================================================================
@Composable
fun LinkTabletView(
    selectedOwner: String,
    onSelectOwner: (String) -> Unit,
    code: String,
    onCodeChange: (String) -> Unit,
    isLoading: Boolean,
    linkSuccess: Boolean,
    errorMessage: String?,
    onSubmit: () -> Unit,
    onComplete: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Lier une Tablette / Nouvel Appareil 📱",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Associez cet appareil secondaire sans risquer d'altérer ou d'écraser vos données distantes",
            fontSize = 12.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "À qui appartient cet appareil ?",
            fontSize = 12.sp,
            color = TextSecondary,
            modifier = Modifier.align(Alignment.Start)
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val isP1 = selectedOwner == "partner1"
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isP1) AccentViolet.copy(alpha = 0.2f) else com.example.mikayala.theme.MikayalaColors.surface,
                border = BorderStroke(1.dp, if (isP1) AccentViolet else BorderSubtleWhite),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectOwner("partner1") }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = AccentGold,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(text = "Partenaire 1", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(text = "Titulaire principal", fontSize = 11.sp, color = TextSecondary)
                    }
                }
            }

            val isP2 = selectedOwner == "partner2"
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isP2) AccentRose.copy(alpha = 0.2f) else com.example.mikayala.theme.MikayalaColors.surface,
                border = BorderStroke(1.dp, if (isP2) AccentRose else BorderSubtleWhite),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectOwner("partner2") }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = AccentRose,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(text = "Partenaire 2", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(text = "Second membre", fontSize = 11.sp, color = TextSecondary)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        OutlinedTextField(
            value = code,
            onValueChange = onCodeChange,
            label = { Text("Code de Couple (ex: LOVE26)", color = TextSecondary) },
            leadingIcon = { Icon(Icons.Rounded.TabletAndroid, contentDescription = null, tint = AccentViolet) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                unfocusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                focusedBorderColor = AccentViolet,
                unfocusedBorderColor = BorderSubtleWhite,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(18.dp))

        if (errorMessage != null) {
            Text(text = errorMessage, fontSize = 12.sp, color = AccentRose)
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (linkSuccess) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = OnlinePresenceGreen.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, OnlinePresenceGreen)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = OnlinePresenceGreen)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = "Appareil lié & synchronisé avec succès ! 📱✨", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OnlinePresenceGreen)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onComplete,
                colors = ButtonDefaults.buttonColors(containerColor = VibrantCyan),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(text = "Lancer sur cet écran 📱", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
        } else {
            Button(
                onClick = onSubmit,
                enabled = !isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = AccentViolet),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = TextPrimary, strokeWidth = 2.dp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Synchroniser l'appareil 📱", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

// ==============================================================================
// 5. RECOVERY VIEW
// ==============================================================================
@Composable
fun RecoveryView(
    recoveryKey: String,
    onKeyChange: (String) -> Unit,
    isLoading: Boolean,
    isSuccess: Boolean,
    errorMessage: String?,
    onSubmit: () -> Unit,
    onComplete: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Récupérer mon Espace 🔑",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Saisissez votre code de récupération (MIKA-XXXX-XXXX-XXXX, dans Paramètres > Mon compte) ou votre code de jumelage",
            fontSize = 12.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(22.dp))

        OutlinedTextField(
            value = recoveryKey,
            onValueChange = onKeyChange,
            label = { Text("Clé de secours ou Code Maître", color = TextSecondary) },
            leadingIcon = { Icon(Icons.Rounded.VpnKey, contentDescription = null, tint = WarningGold) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                unfocusedContainerColor = com.example.mikayala.theme.MikayalaColors.surface,
                focusedBorderColor = WarningGold,
                unfocusedBorderColor = BorderSubtleWhite,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(18.dp))

        if (errorMessage != null) {
            Text(text = errorMessage, fontSize = 12.sp, color = AccentRose)
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (isSuccess) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = WarningGold.copy(alpha = 0.15f),
                border = BorderStroke(1.dp, WarningGold)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = WarningGold)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Espace du couple retrouvé", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = WarningGold)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "Vos messages, le coffre et le calendrier sont rechargés depuis le serveur du couple.",
                        fontSize = 11.sp,
                        color = TextSecondary,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Button(
                onClick = onComplete,
                colors = ButtonDefaults.buttonColors(containerColor = WarningGold),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(text = "Ouvrir l'Espace Restauré 🔑", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
        } else {
            Button(
                onClick = onSubmit,
                enabled = !isLoading,
                colors = ButtonDefaults.buttonColors(containerColor = WarningGold),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.Black, strokeWidth = 2.dp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Restaurer l'Espace de Couple 🔑", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

// ==============================================================================
// 6. CAMERA QR SCANNER SHEET MODAL
// ==============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScannerModal(
    onDismiss: () -> Unit,
    onCodeScanned: (String) -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasCameraPermission = granted
        }
    )

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "laser_anim")
    val laserY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_y"
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = com.example.mikayala.theme.MikayalaColors.surface,
            border = BorderStroke(1.dp, VibrantCyan),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "Scanner Caméra QR Code 📷", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Camera Scanner Target Frame
                Box(
                    modifier = Modifier
                        .size(260.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black)
                        .border(BorderStroke(2.dp, VibrantCyan), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasCameraPermission) {
                        QRScanner(onCodeScanned = onCodeScanned)
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(48.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Permission Caméra requise",
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                                fontSize = 12.sp
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { launcher.launch(Manifest.permission.CAMERA) },
                                colors = ButtonDefaults.buttonColors(containerColor = VibrantCyan)
                            ) {
                                Text("Autoriser", color = Color.Black)
                            }
                        }
                    }

                    val laserColor = AccentRose
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val yPos = h * laserY

                        // Red Laser Line
                        drawLine(
                            color = laserColor,
                            start = Offset(0f, yPos),
                            end = Offset(w, yPos),
                            strokeWidth = 3.dp.toPx()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                
                Text(
                    text = "Alignez le QR Code MIK-XXXX dans le cadre",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ==============================================================================
// 7. INTERACTIVE CANVAS QR CODE COMPOSABLE
// ==============================================================================
@Composable
fun InteractiveQRCodeCanvas(
    code: String,
    modifier: Modifier = Modifier,
    sizeDp: Int = 180
) {
    val primaryColor = AccentRose
    val backgroundColor = Color.White // Standard QR background for better scannability

    val qrBitmap = remember(code) {
        QRCodeGenerator.generateQRCode(code, 512)
    }

    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(backgroundColor)
            .border(BorderStroke(2.dp, primaryColor), RoundedCornerShape(20.dp))
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (qrBitmap != null) {
            Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = "QR Code Jumelage",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Fallback to old procedural drawing if generation fails
            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val gridSize = 11
                val cellSize = width / gridSize
                val seed = code.hashCode()
                val random = Random(seed)
                for (row in 0 until gridSize) {
                    for (col in 0 until gridSize) {
                        if (random.nextBoolean()) {
                            drawRect(
                                color = primaryColor,
                                topLeft = Offset(col * cellSize, row * cellSize),
                                size = Size(cellSize, cellSize)
                            )
                        }
                    }
                }
            }
        }

        // Mini logo in center
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .border(BorderStroke(0.5.dp, BorderSubtleWhite), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_mikayala_logo),
                contentDescription = null,
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(7.dp))
            )
        }
    }
}
