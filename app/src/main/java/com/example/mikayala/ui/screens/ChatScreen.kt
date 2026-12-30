package com.example.mikayala.ui.screens

import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.example.mikayala.ui.media.MediaEditorTarget
import com.example.mikayala.ui.media.MultiMediaEditorScreen
import com.example.mikayala.ui.media.SendQuality
import com.example.mikayala.ui.components.InAppCameraCaptureDialog
import com.example.mikayala.ui.components.CameraCaptureMode
import com.example.mikayala.ui.media.photo.PhotoEditorScreen
import com.example.mikayala.ui.media.video.VideoEditorScreen
import kotlinx.coroutines.isActive
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import com.example.mikayala.ui.effects.popWhenShown
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import com.example.mikayala.util.ChatGames
import com.example.mikayala.util.ChatTextHelpers
import com.example.mikayala.util.GroupedReaction
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mikayala.ui.chat.StickerMessageItem
import com.example.mikayala.ui.chat.StickerPickerPanel
import com.example.mikayala.ui.chat.backspace
import com.example.mikayala.ui.chat.encodeSticker
import com.example.mikayala.ui.chat.insert
import com.example.mikayala.ui.components.ChatWallpaperPatternOverlay
import com.example.mikayala.util.P2PSocketManager
import com.example.mikayala.util.P2PState
import com.example.mikayala.util.VoicePlayer
import com.example.mikayala.data.model.MessageEntity
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.utils.VoiceNoteManager
import com.example.mikayala.utils.VoiceNoteState
import com.example.mikayala.theme.*
import com.example.mikayala.ui.components.AppleGlassSurface
import com.example.mikayala.ui.components.AppleMotion
import com.example.mikayala.ui.components.ChatAttachmentAndGamesBottomSheet
import com.example.mikayala.ui.components.MessageOptionBottomSheet
import com.example.mikayala.ui.components.EmojiPicker
import com.example.mikayala.ui.components.MessageStatusIndicator
import com.example.mikayala.ui.components.VoicePlayerWaveform
import com.example.mikayala.ui.components.VoiceNoteRecorder
import com.example.mikayala.ui.components.appleMessagePopEntrance
import com.example.mikayala.ui.icons.AppleSvgIcons
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.collectLatest
import com.example.mikayala.ui.components.EmojiGlyph
import com.example.mikayala.ui.components.appendWithAppleEmoji
import com.example.mikayala.ui.components.rememberAppleInline
import com.example.mikayala.ui.chat.ChatInputState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    repository: MikayalaRepository,
    onStartCall: (isVideo: Boolean) -> Unit,
    searchMode: String? = null,
    onCloseSearch: () -> Unit = {},
    pendingJumpMessageId: String? = null,
    onJumpHandled: () -> Unit = {},
    hasExternalBottomBar: Boolean = false,
    onEmojiPanelChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val hostView = androidx.compose.ui.platform.LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val hideSoftKeyboardNow: () -> Unit = {
        keyboardController?.hide()
        try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            imm?.hideSoftInputFromWindow(hostView.windowToken, 0)
        } catch (_: Exception) {}
    }
    val showSoftKeyboardNow: () -> Unit = {
        keyboardController?.show()
        hostView.post {
            try {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                imm?.showSoftInput(hostView, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            } catch (_: Exception) {}
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val voiceNoteManager = remember { VoiceNoteManager(context) }

    // 📸 REAL PHOTO, VIDEO & CAMERA LAUNCHERS (Routed to Media Editor)
    var activeMediaEditorTarget by remember { mutableStateOf<MediaEditorTarget?>(null) }
    var showInAppCamera by remember { mutableStateOf(false) }
    var inAppCameraMode by remember { mutableStateOf(CameraCaptureMode.PHOTO) }

    // Galerie : jusqu'à 10 photos/vidéos d'un coup (comme WhatsApp).
    // 1 seul élément → éditeur ; plusieurs → éditeur groupé avec aperçu, recadrage/découpe et légendes.
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris: List<Uri> ->
        if (uris.size > 1) {
            activeMediaEditorTarget = MediaEditorTarget.Batch(uris)
            return@rememberLauncherForActivityResult
        }
        val uri = uris.firstOrNull()
        if (uri != null) {
            Log.d("ChatScreen", "[MIKAYALA_IMAGE] Gallery picker selected URI=$uri")
            val mimeType = context.contentResolver.getType(uri) ?: ""
            if (mimeType.startsWith("video")) {
                activeMediaEditorTarget = MediaEditorTarget.Video(uri)
            } else {
                activeMediaEditorTarget = MediaEditorTarget.PhotoUri(uri)
            }
        }
    }

    val videoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            Log.d("ChatScreen", "[MIKAYALA_VIDEO] Video launcher selected URI=$uri")
            activeMediaEditorTarget = MediaEditorTarget.Video(uri)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            Log.d("ChatScreen", "[MIKAYALA_IMAGE] Camera captured photo bitmap ${bitmap.width}x${bitmap.height}")
            activeMediaEditorTarget = MediaEditorTarget.PhotoBitmap(bitmap)
        }
    }

    val recordAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            Toast.makeText(context, "Microphone activé 🎙️ Vous pouvez enregistrer", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Permission microphone requise pour les vocaux", Toast.LENGTH_SHORT).show()
        }
    }

    fun hasRecordAudioPermission(): Boolean {
        return androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            // Vrai envoi du fichier dans le stockage privé du couple (avant : seule l'adresse LOCALE
            // « content://… » partait, illisible sur le téléphone du partenaire)
            val fileName = try {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            } catch (_: Exception) { null } ?: uri.lastPathSegment ?: "Document"
            repository.sendDocumentMedia(uri, fileName)
            Toast.makeText(context, "Envoi du document…", Toast.LENGTH_SHORT).show()
        }
    }

    // Fichier audio réel (avant : faux morceau « Chanson de notre première danse » sans son)
    val audioFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            repository.sendAudioFile(uri) { ok ->
                if (!ok) Toast.makeText(context, "Fichier audio illisible", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Contact réel choisi dans le carnet (avant : faux « +33 6 12 34 56 78 »)
    val contactLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        try {
            context.contentResolver.query(
                uri,
                arrayOf(
                    android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0).orEmpty()
                    val number = c.getString(1).orEmpty()
                    repository.sendMessage(content = "$name ($number)".trim(), type = "contact", mediaUrl = number)
                }
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Contact illisible", Toast.LENGTH_SHORT).show()
        }
    }

    // Position réelle (avant : position FIXE à Paris envoyée quel que soit l'endroit)
    val sendRealLocation: () -> Unit = {
        coroutineScope.launch {
            Toast.makeText(context, "Recherche de la position…", Toast.LENGTH_SHORT).show()
            val loc = com.example.mikayala.util.OneShotLocation.get(context)
            if (loc == null) {
                Toast.makeText(context, "Position indisponible : activez la localisation", Toast.LENGTH_LONG).show()
            } else {
                repository.sendLocationMessage(loc.latitude, loc.longitude, "Ma position")
            }
        }
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) sendRealLocation()
        else Toast.makeText(context, "Autorisation de localisation refusée", Toast.LENGTH_SHORT).show()
    }
    // Jeu en cours de préparation (on choisit / écrit son contenu avant de l'envoyer)
    var gameComposer by remember { mutableStateOf<String?>(null) }
    var showPollComposer by remember { mutableStateOf(false) }
    var showQuizComposer by remember { mutableStateOf(false) }
    var showEventComposer by remember { mutableStateOf(false) }

    val rawMessages by repository.allMessages.collectAsStateWithLifecycle()
    val myUserId = remember { repository.getCurrentUserId() }
    val activeCoupleSpaceState by repository.activeCoupleSpace.collectAsStateWithLifecycle()
    val activeCoupleId = activeCoupleSpaceState.id
    val baseMessages = remember(rawMessages, myUserId, activeCoupleId) {
        rawMessages.filter {
            !it.deletedFor.contains(myUserId) &&
                (activeCoupleId.isEmpty() || it.coupleId.isEmpty() || it.coupleId == activeCoupleId)
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var activeFilterChip by remember { mutableStateOf("all") }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    var searchCursorIdx by remember { mutableIntStateOf(0) }

    LaunchedEffect(highlightedMessageId) {
        if (highlightedMessageId != null) {
            delay(1400)
            highlightedMessageId = null
        }
    }

    val messages = remember(baseMessages, searchMode, searchQuery, activeFilterChip) {
        val afterSearch = when (searchMode) {
            "starred" -> baseMessages.filter { it.isStarred }
            "search" -> {
                if (searchQuery.isBlank()) {
                    baseMessages
                } else {
                    baseMessages.filter {
                        it.content.contains(searchQuery, ignoreCase = true) ||
                        (it.replyToContent?.contains(searchQuery, ignoreCase = true) == true)
                    }
                }
            }
            else -> baseMessages
        }
        when (if (searchMode == "starred") "starred" else activeFilterChip) {
            "unread" -> afterSearch.filter { !repository.isMessageFromMe(it) && it.status != "read" }
            "media" -> afterSearch.filter { it.type in setOf("image", "photo", "video", "audio", "voice", "document") }
            "links" -> afterSearch.filter { ChatTextHelpers.containsLink(it.content) }
            "starred" -> afterSearch.filter { it.isStarred }
            "games" -> afterSearch.filter { it.type in setOf("scratch_card", "truth_or_dare", "quiz", "tictactoe", "dilemma", "coupon", "wheel", "roue", "poll", "rps", "whoofus", "connect4") }
            else -> afterSearch
        }
    }

    LaunchedEffect(searchQuery, messages.size) {
        searchCursorIdx = if (messages.isEmpty()) 0 else messages.lastIndex
    }

    val isPartnerTyping by repository.isPartnerTyping.collectAsStateWithLifecycle()
    val isPartnerRecording by repository.isPartnerRecordingAudio.collectAsStateWithLifecycle()
    val userSettings by repository.userSettings.collectAsStateWithLifecycle()
    val videoThumbnailUrls by repository.videoThumbnailUrls.collectAsStateWithLifecycle()
    val p2pState by P2PSocketManager.p2pState.collectAsStateWithLifecycle()

    val rows = remember(messages) {
        com.example.mikayala.ui.chat.buildChatRows(messages, ::getDayHeaderText)
    }
    val viewerMediaItems = remember(messages) {
        messages.filter {
            it.type in setOf("image", "photo", "video") && !it.isViewOnce && !it.isDeletedForEveryone
        }
    }
    var viewerInitialMessageId by remember { mutableStateOf<String?>(null) }

    // Pagination : chargement automatique en haut + bouton de secours
    val hasOlderMessages by repository.hasOlderMessages.collectAsStateWithLifecycle()
    var loadingOlder by remember { mutableStateOf(false) }
    val hasOlderHeader = hasOlderMessages && searchMode == null && activeFilterChip == "all" && rows.isNotEmpty()

    var selectedMessageIds by remember { mutableStateOf(setOf<String>()) }
    // Brouillon conservé (comme WhatsApp) : le texte commencé revient après fermeture de l'appli
    val draftPrefs = remember { context.getSharedPreferences("mikayala_prefs", android.content.Context.MODE_PRIVATE) }
    val chatInput = remember {
        val initial = draftPrefs.getString("chat_draft", "") ?: ""
        ChatInputState(TextFieldState(initial, TextRange(initial.length)))
    }
    LaunchedEffect(chatInput) {
        snapshotFlow { chatInput.text }.collectLatest { draft ->
            delay(600)
            draftPrefs.edit().putString("chat_draft", draft.take(4000)).apply()
        }
    }
    val inputFocusRequester = remember { FocusRequester() }
    var emojiSearchFocused by remember { mutableStateOf(false) }
    var savedKeyboardPx by remember { mutableIntStateOf(draftPrefs.getInt("keyboard_height_px", 0)) }
    var replyToMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var editingMessageId by remember { mutableStateOf<String?>(null) }
    var selectedMessageForOptions by remember { mutableStateOf<MessageEntity?>(null) }

    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var emojiPanelTab by remember { mutableIntStateOf(0) } // 0 = Émojis, 1 = Stickers
    var emojiPanelExpanded by remember { mutableStateOf(false) }
    var emojiToggleGuardUntilMs by remember { mutableLongStateOf(0L) }
    var chatContainerHeightPx by remember { mutableIntStateOf(0) }
    val scheduledMessages by com.example.mikayala.util.ScheduledMessages.items.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { com.example.mikayala.util.ScheduledMessages.list(context) }
    var showSendOptionsMenu by remember { mutableStateOf(false) }
    var scheduleSheetDraft by remember { mutableStateOf<com.example.mikayala.util.ScheduledMessage?>(null) }
    var scheduleSheetIsEdit by remember { mutableStateOf(false) }
    var showScheduledListSheet by remember { mutableStateOf(false) }
    LaunchedEffect(showEmojiBar) {
        onEmojiPanelChanged(showEmojiBar)
        if (showEmojiBar) {
            if (!emojiSearchFocused) {
                focusManager.clearFocus(force = true)
                hideSoftKeyboardNow()
                // Certains claviers Android 8 (Infinix/Tecno/Samsung Oreo) ignorent le premier appel
                delay(60)
                if (showEmojiBar && !emojiSearchFocused) {
                    hideSoftKeyboardNow()
                }
            }
        } else {
            emojiSearchFocused = false
            emojiPanelExpanded = false
        }
    }

    BackHandler(enabled = selectedMessageIds.isNotEmpty() || searchMode != null || showSendOptionsMenu || showScheduledListSheet || showEmojiBar || showAttachmentSheet) {
        if (selectedMessageIds.isNotEmpty()) {
            selectedMessageIds = emptySet()
        } else if (searchMode != null) {
            searchQuery = ""
            onCloseSearch()
        } else if (showSendOptionsMenu) {
            showSendOptionsMenu = false
        } else if (showScheduledListSheet) {
            showScheduledListSheet = false
        } else if (showEmojiBar) {
            if (emojiPanelExpanded) {
                emojiPanelExpanded = false
            } else {
                showEmojiBar = false
            }
        } else if (showAttachmentSheet) {
            showAttachmentSheet = false
        }
    }

    val voiceRecordingState by voiceNoteManager.recordingState.collectAsStateWithLifecycle()

    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.FRANCE) }

    // Défilement vers le bas seulement quand un NOUVEAU message arrive en fin de liste
    // (pas quand des messages plus anciens sont chargés en haut).
    val lastMessageId = messages.lastOrNull()?.id
    // Ouverture : positionnement immédiat sur le dernier message (avant : défilement animé depuis le
    // tout premier message à chaque ouverture). Ensuite : animation douce pour chaque nouveau message.
    var initialScrollDone by remember { mutableStateOf(false) }
    // Message d'amour REÇU pendant que la conversation est ouverte : petite pluie de cœurs
    var loveFxSeenId by remember { mutableStateOf(lastMessageId) }
    LaunchedEffect(lastMessageId) {
        val last = messages.lastOrNull()
        if (last != null && last.id != loveFxSeenId && !repository.isMessageFromMe(last) &&
            System.currentTimeMillis() - last.createdAt < 60_000L &&
            com.example.mikayala.ui.effects.LoveEffects.isLoveMessage(last.content)
        ) {
            com.example.mikayala.ui.effects.LoveEffects.burst(com.example.mikayala.ui.effects.LoveEffects.Theme.LOVE, count = 12)
        }
        loveFxSeenId = lastMessageId
    }
    LaunchedEffect(lastMessageId, rows.size) {
        if (rows.isNotEmpty()) {
            val target = rows.size - 1 + if (hasOlderHeader) 1 else 0
            if (!initialScrollDone) {
                listState.scrollToItem(target)
                initialScrollDone = true
            } else {
                // Ne pas arracher la lecture d'anciens messages : on ne descend que si l'on était déjà
                // en bas, ou si le nouveau message vient de moi.
                val info = listState.layoutInfo
                val nearBottom = (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 4
                val mine = messages.lastOrNull()?.let { repository.isMessageFromMe(it) } == true
                if (nearBottom || mine) listState.animateScrollToItem(target)
            }
        }
    }

    val coupleSpace = activeCoupleSpaceState
    // Conversation visible : les notifications de messages n'ont plus lieu d'être (comme WhatsApp)
    LaunchedEffect(messages.size) {
        if (com.example.mikayala.util.AppForeground.isResumed) {
            com.example.mikayala.util.NotificationHelper.clearChatNotifications(context)
        }
    }
    // Enchaînement automatique de la note vocale reçue non écoutée suivante
    DisposableEffect(messages, repository) {
        VoicePlayer.onFinished = { finishedId ->
            val idx = messages.indexOfFirst { it.id == finishedId }
            if (idx >= 0) {
                val nextVoice = messages.drop(idx + 1).firstOrNull { m ->
                    m.type in setOf("audio", "voice") &&
                        !m.isDeletedForEveryone &&
                        !repository.isMessageFromMe(m) &&
                        !m.isViewed
                }
                if (nextVoice != null) {
                    val ref = nextVoice.mediaUrl ?: nextVoice.storagePath
                    if (!ref.isNullOrBlank()) {
                        coroutineScope.launch {
                            val file = com.example.mikayala.util.VoiceFiles.ensureLocalFile(context, nextVoice.id, ref)
                            if (file != null) {
                                repository.markVoiceAsListened(nextVoice.id)
                                VoicePlayer.toggle(context, nextVoice.id, file)
                            }
                        }
                    }
                }
            }
        }
        onDispose {
            VoicePlayer.onFinished = null
        }
    }
    DisposableEffect(Unit) {
        com.example.mikayala.util.NotificationHelper.clearChatNotifications(context)
        P2PSocketManager.isChatScreenActive = true
        P2PSocketManager.sendReadAckAll()
        onDispose {
            P2PSocketManager.isChatScreenActive = false
            voiceNoteManager.release()
        }
    }

    // Accusés : à chaque nouveau message ET au retour au premier plan, uniquement si l'écran est visible
    val chatLifecycleState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val chatVisible = chatLifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    LaunchedEffect(lastMessageId, coupleSpace.id, chatVisible) {
        val coupleId = coupleSpace.id
        if (chatVisible) repository.markChatSeenLocally()
        if (coupleId.isNotEmpty() && chatVisible) {
            repository.markMessagesDelivered(coupleId)
            repository.markMessagesRead(coupleId)
            com.example.mikayala.util.P2PSocketManager.sendReadAckAll()
        }
    }

    // Plus de synchronisation complète toutes les 2,5 s ici (le dépôt s'en charge, et le temps réel
    // met à jour les accusés en direct). À l'ouverture de la conversation : rattrapage immédiat.
    LaunchedEffect(Unit) {
        repository.requestFullSync()
    }

    // Échec d'une action (réaction, modification, épinglage, suppression) : on le dit au lieu de faire semblant
    LaunchedEffect(Unit) {
        repository.actionErrors.collect { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
    }

    // Broadcast typing status with debounce
    LaunchedEffect(chatInput) {
        snapshotFlow { chatInput.text }.collectLatest { currentText ->
            val isTyping = currentText.isNotBlank()
            repository.sendTypingBroadcast(isTyping)
            if (isTyping) {
                delay(3500)
                repository.sendTypingBroadcast(false)
            }
        }
    }

    // Broadcast recording status to partner
    LaunchedEffect(voiceRecordingState) {
        val isRecording = (voiceRecordingState == VoiceNoteState.RECORDING || voiceRecordingState == VoiceNoteState.LOCKED)
        repository.sendRecordingBroadcast(isRecording)
    }

    // Pinned Messages banner (supports cycling through multiple pinned messages)
    val pinnedMessages = remember(messages) { messages.filter { it.isPinned } }
    var pinnedCycleIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(pinnedMessages.size) {
        if (pinnedMessages.isNotEmpty()) {
            pinnedCycleIndex = pinnedCycleIndex.coerceIn(0, pinnedMessages.lastIndex)
        } else {
            pinnedCycleIndex = 0
        }
    }
    val pinnedMessage = pinnedMessages.getOrNull(pinnedMessages.size - 1 - pinnedCycleIndex)

    val unreadWhileScrolledUp = remember(baseMessages) {
        baseMessages.count { !repository.isMessageFromMe(it) && it.status != "read" }
    }

    val jumpToMessageById: (String) -> Unit = { targetId ->
        val idx = rows.indexOfFirst { r -> r.items.any { it.id == targetId } }
        if (idx != -1) {
            val scrollIdx = idx + if (hasOlderHeader) 1 else 0
            coroutineScope.launch {
                listState.animateScrollToItem(scrollIdx)
                highlightedMessageId = targetId
            }
        } else {
            Toast.makeText(context, "Message hors du filtre actuel", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(pendingJumpMessageId, rows.size) {
        if (!pendingJumpMessageId.isNullOrBlank() && rows.isNotEmpty()) {
            jumpToMessageById(pendingJumpMessageId)
            onJumpHandled()
        }
    }

    // Chargement automatique des anciens messages quand on atteint le haut de la liste
    val shouldLoadOlder by remember(hasOlderHeader, loadingOlder) {
        derivedStateOf { hasOlderHeader && !loadingOlder && listState.firstVisibleItemIndex <= 1 && listState.layoutInfo.totalItemsCount > 4 }
    }
    LaunchedEffect(shouldLoadOlder) {
        if (shouldLoadOlder && initialScrollDone) {
            val prevFirstIndex = listState.firstVisibleItemIndex
            val prevFirstOffset = listState.firstVisibleItemScrollOffset
            val prevCount = rows.size
            loadingOlder = true
            val n = repository.loadOlderMessages()
            loadingOlder = false
            if (n > 0) {
                val added = (rows.size - prevCount).coerceAtLeast(0)
                if (added > 0) {
                    listState.scrollToItem(prevFirstIndex + added, prevFirstOffset)
                }
            }
        }
    }

    // Carte locale d'anniversaire mensuel / annuel (calculée sans message serveur)
    val anniversaryText = remember(coupleSpace.anniversaryDate) {
        computeAnniversaryBanner(coupleSpace.anniversaryDate)
    }

    val palette = MikayalaColors
    val wallpaperBrush = remember(userSettings.chatTheme, palette) {
        SoftChatStyles.wallpaper(userSettings.chatTheme, palette)
    }

    val showScrollToBottom by remember(rows.size) {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 4 && lastVisible < info.totalItemsCount - 3
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { chatContainerHeightPx = it.height }
    ) {
        // Fond personnalisable + motifs WhatsApp / cœurs / feuilles
        val deviceProfile = remember(context) { com.example.mikayala.util.DeviceProfile.current(context) }
        val isBlurSupported = deviceProfile.supportsRealtimeBlur && userSettings.wallpaperBlur > 0f
        if (userSettings.customWallpaperUri.isNotBlank()) {
            // Flou et assombrissement réglables (menu ⋮ > Fond d'écran), sur tous les téléphones
            com.example.mikayala.ui.components.ChatWallpaperImage(
                uri = userSettings.customWallpaperUri,
                blur = userSettings.wallpaperBlur,
                alpha = userSettings.wallpaperOpacity,
                dim = userSettings.wallpaperDim,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val blurModifier = if (isBlurSupported) {
                Modifier.blur(userSettings.wallpaperBlur.dp)
            } else {
                Modifier
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(alpha = userSettings.wallpaperOpacity)
                    .then(blurModifier)
                    .background(wallpaperBrush)
            )
        }
        if (userSettings.chatWallpaperPattern != "none") {
            ChatWallpaperPatternOverlay(
                pattern = userSettings.chatWallpaperPattern,
                primaryColor = palette.accent,
                secondaryColor = palette.secondary,
                isDark = palette.isDark,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            com.example.mikayala.ui.components.SessionLostBanner(repository)
            // Pastille discrète P2P si connecté directement sans Internet
            AnimatedVisibility(visible = p2pState is P2PState.Connected) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = palette.secondarySoft,
                        border = BorderStroke(0.6.dp, palette.secondary.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = AppleSvgIcons.Wifi,
                                contentDescription = null,
                                tint = palette.secondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Connecté sans Internet",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.secondary
                            )
                        }
                    }
                }
            }

            // Mini-lecteur compact isolé pour éviter les recompositions du chat entier pendant la lecture
            ChatVoiceMiniPlayer(
                messages = messages,
                repository = repository
            )

            // Filtres affichés uniquement pendant la recherche ou si un filtre est actif
            AnimatedVisibility(visible = searchMode != null || activeFilterChip != "all") {
                val filterItems = listOf(
                    "all" to "Tous",
                    "unread" to "Non lus",
                    "media" to "Médias",
                    "links" to "Liens",
                    "starred" to "Favoris",
                    "games" to "Jeux"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    filterItems.forEach { (key, label) ->
                        val selected = (if (searchMode == "starred") "starred" else activeFilterChip) == key
                        val chipScale by animateFloatAsState(
                            targetValue = if (selected) 1.03f else 1f,
                            animationSpec = AppleMotion.bouncySpring(),
                            label = "chip_scale_$key"
                        )
                        val chipTint by animateColorAsState(
                            targetValue = if (selected) palette.secondarySoft else palette.surface.copy(alpha = if (palette.isDark) 0.70f else 0.80f),
                            animationSpec = tween(180),
                            label = "chip_tint_$key"
                        )
                        val chipBorder by animateColorAsState(
                            targetValue = if (selected) palette.secondary else palette.borderStrong.copy(alpha = 0.65f),
                            animationSpec = tween(180),
                            label = "chip_border_$key"
                        )
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = chipTint,
                            border = BorderStroke(0.65.dp, chipBorder),
                            shadowElevation = if (selected) 2.dp else 0.dp,
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = chipScale
                                    scaleY = chipScale
                                }
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    if (searchMode == "starred" && key != "starred") onCloseSearch()
                                    activeFilterChip = key
                                }
                                .testTag("chat_filter_$key")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) palette.secondary else palette.textSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Multi-Select Bar Header Banner
            AnimatedVisibility(
                visible = selectedMessageIds.isNotEmpty(),
                enter = fadeIn(tween(180)) + expandVertically(AppleMotion.snappySpring()),
                exit = fadeOut(tween(130)) + shrinkVertically(tween(150))
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(0.5.dp, palette.accent.copy(alpha = 0.55f)),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { selectedMessageIds = emptySet() },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(AppleSvgIcons.Close, contentDescription = "Annuler", tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${selectedMessageIds.size} sélectionné(s)",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textPrimary
                            )
                        }

                        val copyableSelected = remember(selectedMessageIds, messages) {
                            messages.filter { it.id in selectedMessageIds && !it.isViewOnce }
                        }
                        val vaultableSelected = remember(selectedMessageIds, messages) {
                            messages.filter { it.id in selectedMessageIds && !it.isViewOnce && !it.isDeletedForEveryone }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (vaultableSelected.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        val targets = vaultableSelected.filter { it.status != "pending" && it.status != "failed" }
                                        if (targets.isEmpty()) {
                                            Toast.makeText(context, "Attends que le message soit envoyé.", Toast.LENGTH_SHORT).show()
                                        } else {
                                            coroutineScope.launch {
                                                var savedCount = 0
                                                for (m in targets) {
                                                    if (repository.saveMessageToVault(m)) savedCount++
                                                }
                                                Toast.makeText(
                                                    context,
                                                    when {
                                                        savedCount == targets.size && targets.size == 1 -> "Ajouté au coffre"
                                                        savedCount > 0 -> "$savedCount élément(s) ajouté(s) au coffre"
                                                        else -> "Non ajouté au coffre : vérifiez la connexion"
                                                    },
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                            selectedMessageIds = emptySet()
                                        }
                                    },
                                    modifier = Modifier.testTag("chat_multiselect_vault_button")
                                ) {
                                    Icon(Icons.Rounded.Lock, contentDescription = "Mettre dans le coffre", tint = palette.secondary, modifier = Modifier.size(20.dp))
                                }
                            }
                            if (copyableSelected.isNotEmpty()) {
                                IconButton(onClick = {
                                    val combinedText = copyableSelected.joinToString("\n") { it.content }
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Messages copiés", combinedText))
                                    Toast.makeText(context, "Messages copiés", Toast.LENGTH_SHORT).show()
                                    selectedMessageIds = emptySet()
                                }) {
                                    Icon(AppleSvgIcons.Copy, contentDescription = "Copier", tint = palette.secondary, modifier = Modifier.size(20.dp))
                                }
                            }

                            IconButton(onClick = {
                                selectedMessageIds.forEach { id ->
                                    repository.toggleStarred(id)
                                }
                                Toast.makeText(context, "Favoris mis à jour", Toast.LENGTH_SHORT).show()
                                selectedMessageIds = emptySet()
                            }) {
                                Icon(AppleSvgIcons.Star, contentDescription = "Favori", tint = AccentGold, modifier = Modifier.size(20.dp))
                            }

                            IconButton(onClick = {
                                selectedMessageIds.forEach { id ->
                                    repository.deleteMessage(id, false)
                                }
                                Toast.makeText(context, "Messages supprimés", Toast.LENGTH_SHORT).show()
                                selectedMessageIds = emptySet()
                            }) {
                                Icon(AppleSvgIcons.Trash, contentDescription = "Supprimer", tint = palette.danger, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            // Search or Starred Filter Banner
            AnimatedVisibility(
                visible = searchMode != null,
                enter = fadeIn(tween(180)) + expandVertically(AppleMotion.snappySpring()),
                exit = fadeOut(tween(130)) + shrinkVertically(tween(150))
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(0.5.dp, if (searchMode == "starred") AccentGold.copy(alpha = 0.55f) else palette.secondary.copy(alpha = 0.55f)),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    if (searchMode == "starred") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = AppleSvgIcons.Star,
                                    contentDescription = "Favoris",
                                    tint = AccentGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Messages favoris (${messages.size})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                            }
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    onCloseSearch()
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = AppleSvgIcons.Close,
                                    contentDescription = "Fermer",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else {
                        // search mode with live count & prev/next match jump
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppleSvgIcons.Search,
                                contentDescription = "Rechercher",
                                tint = palette.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                cursorBrush = SolidColor(palette.secondary),
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = palette.textPrimary,
                                    fontSize = 14.sp
                                ),
                                modifier = Modifier.weight(1f),
                                decorationBox = { innerTextField ->
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "Rechercher un mot ou lien…",
                                            fontSize = 13.sp,
                                            color = palette.textMuted
                                        )
                                    }
                                    innerTextField()
                                }
                            )
                            if (searchQuery.isNotEmpty()) {
                                Text(
                                    text = if (messages.isEmpty()) "0" else "${searchCursorIdx + 1}/${messages.size}",
                                    fontSize = 11.sp,
                                    color = palette.textSecondary,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                if (messages.size > 1) {
                                    IconButton(
                                        onClick = {
                                            searchCursorIdx = (searchCursorIdx - 1 + messages.size) % messages.size
                                            jumpToMessageById(messages[searchCursorIdx].id)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Résultat précédent", tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            searchCursorIdx = (searchCursorIdx + 1) % messages.size
                                            jumpToMessageById(messages[searchCursorIdx].id)
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Résultat suivant", tint = palette.textPrimary, modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Icon(
                                        imageVector = AppleSvgIcons.Close,
                                        contentDescription = "Effacer",
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    onCloseSearch()
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Fermer la recherche",
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Pinned Banner
            AnimatedVisibility(
                visible = pinnedMessage != null && selectedMessageIds.isEmpty(),
                enter = fadeIn(tween(180)) + expandVertically(AppleMotion.snappySpring()),
                exit = fadeOut(tween(130)) + shrinkVertically(tween(150))
            ) {
                pinnedMessage?.let { pin ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.5.dp, palette.accent.copy(alpha = 0.45f)),
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                jumpToMessageById(pin.id)
                                if (pinnedMessages.size > 1) {
                                    pinnedCycleIndex = (pinnedCycleIndex + 1) % pinnedMessages.size
                                }
                            }
                            .testTag("pinned_message_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = AppleSvgIcons.Pin,
                                contentDescription = "Épinglé",
                                tint = palette.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val pinHeader = if (pinnedMessages.size > 1) {
                                    "Message épinglé (${pinnedCycleIndex + 1}/${pinnedMessages.size})"
                                } else {
                                    "Message épinglé"
                                }
                                Text(
                                    text = pinHeader,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent
                                )
                                Text(
                                    text = messagePreviewText(pin),
                                    fontSize = 12.sp,
                                    color = palette.textPrimary,
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = { repository.togglePinned(pin.id) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = AppleSvgIcons.Close,
                                    contentDescription = "Détacher",
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Message List + Empty State + Floating Scroll-to-Bottom FAB
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (messages.isEmpty()) {
                    val hasFilterActive = searchMode != null || activeFilterChip != "all" || searchQuery.isNotBlank()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = palette.surfaceElevated,
                            border = BorderStroke(0.5.dp, palette.border),
                            shadowElevation = 2.dp,
                            modifier = Modifier.widthIn(max = 320.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(palette.accentSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (hasFilterActive) AppleSvgIcons.Search else AppleSvgIcons.HeartFilled,
                                        contentDescription = null,
                                        tint = palette.accent,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Text(
                                    text = if (hasFilterActive) "Aucun message trouvé" else "Votre espace privé",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = if (hasFilterActive) {
                                        "Aucun échange ne correspond à ce filtre ou cette recherche."
                                    } else {
                                        "Envoyez un mot doux, un vocal ou lancez un jeu pour commencer."
                                    },
                                    fontSize = 13.sp,
                                    color = palette.textSecondary,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                if (hasFilterActive) {
                                    TextButton(
                                        onClick = {
                                            activeFilterChip = "all"
                                            searchQuery = ""
                                            onCloseSearch()
                                        }
                                    ) {
                                        Text("Tout afficher", color = palette.secondary, fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.horizontalScroll(rememberScrollState())
                                    ) {
                                        listOf("Coucou ❤️", "Tu me manques ✨", "Bonne journée 🌿").forEach { starter ->
                                            Surface(
                                                shape = CircleShape,
                                                color = palette.secondarySoft,
                                                border = BorderStroke(0.5.dp, palette.secondary.copy(alpha = 0.45f)),
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable {
                                                        repository.sendMessage(content = starter, type = "text")
                                                    }
                                            ) {
                                                Text(
                                                    text = starter,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = palette.secondary,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(if (userSettings.uiDensity == "compact") 2.dp else 3.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 14.dp)
                    ) {
                        if (anniversaryText != null && searchMode == null && activeFilterChip == "all") {
                            item(key = "couple_anniversary_card") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = palette.accentSoft,
                                        border = BorderStroke(0.6.dp, palette.accent.copy(alpha = 0.45f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = AppleSvgIcons.HeartFilled,
                                                contentDescription = null,
                                                tint = palette.accent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = anniversaryText,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.accent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (hasOlderHeader) {
                            item(key = "older_messages_header") {
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    TextButton(
                                        enabled = !loadingOlder,
                                        onClick = {
                                            loadingOlder = true
                                            coroutineScope.launch {
                                                val n = repository.loadOlderMessages()
                                                loadingOlder = false
                                                if (n < 0) Toast.makeText(context, "Impossible de charger les anciens messages (réseau)", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    ) {
                                        Text(if (loadingOlder) "Chargement…" else "Afficher les messages précédents", color = palette.secondary)
                                    }
                                }
                            }
                        }
                        itemsIndexed(
                            items = rows,
                            key = { _, row -> row.key },
                            contentType = { _, row ->
                                when (row) {
                                    is com.example.mikayala.ui.chat.ChatRow.Album -> "album"
                                    is com.example.mikayala.ui.chat.ChatRow.Single -> row.message.type
                                }
                            }
                        ) { index, row ->
                            val firstMsg = row.items.first()
                            val currentDay = remember(firstMsg.createdAt) { getDayHeaderText(firstMsg.createdAt) }
                            val prev = rows.getOrNull(index - 1)?.items?.lastOrNull()
                            val previousDay = if (prev != null) {
                                remember(prev.createdAt) { getDayHeaderText(prev.createdAt) }
                            } else null

                            if (previousDay != currentDay) {
                                DateHeaderItem(dayText = currentDay)
                            }

                            val isGroupedWithPrev = prev != null && previousDay == currentDay &&
                                ChatTextHelpers.isGroupedWithPrevious(
                                    previousSenderId = prev.senderId,
                                    previousCreatedAt = prev.createdAt,
                                    previousDeleted = prev.isDeletedForEveryone,
                                    currentSenderId = firstMsg.senderId,
                                    currentCreatedAt = firstMsg.createdAt,
                                    currentDeleted = firstMsg.isDeletedForEveryone
                                )

                            Box(
                                modifier = Modifier.fillMaxWidth().animateItem(
                                    fadeInSpec = androidx.compose.animation.core.tween(if (deviceProfile.tier == com.example.mikayala.util.DeviceProfile.Tier.LOW_END) 110 else 220),
                                    placementSpec = if (deviceProfile.supportsRichMotion) {
                                        androidx.compose.animation.core.spring(
                                            dampingRatio = 0.85f,
                                            stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
                                        )
                                    } else {
                                        androidx.compose.animation.core.tween(140)
                                    },
                                    fadeOutSpec = androidx.compose.animation.core.tween(if (deviceProfile.tier == com.example.mikayala.util.DeviceProfile.Tier.LOW_END) 90 else 160)
                                )
                            ) {
                                when (row) {
                                    is com.example.mikayala.ui.chat.ChatRow.Album -> {
                                        val albumIds = remember(row.items) { row.items.map { it.id }.toSet() }
                                        val isAlbumSelected = row.items.all { it.id in selectedMessageIds }
                                        val isAlbumHighlighted = highlightedMessageId != null && highlightedMessageId in albumIds
                                        com.example.mikayala.ui.chat.AlbumMessageItem(
                                            items = row.items,
                                            isSender = repository.isMessageFromMe(firstMsg),
                                            currentUserId = myUserId,
                                            timeFormatted = timeFormat.format(Date(row.items.last().createdAt)),
                                            isSelected = isAlbumSelected,
                                            isHighlighted = isAlbumHighlighted,
                                            videoThumbnailUrls = videoThumbnailUrls,
                                            onRequestVideoThumbnail = { m -> repository.requestVideoThumbnail(m.id, m.coupleId) },
                                            onItemClick = { clicked ->
                                                if (selectedMessageIds.isNotEmpty()) {
                                                    selectedMessageIds = if (isAlbumSelected) selectedMessageIds - albumIds else selectedMessageIds + albumIds
                                                } else if (!clicked.mediaUrl.isNullOrBlank()) {
                                                    viewerInitialMessageId = clicked.id
                                                } else {
                                                    repository.retryFailedOrRefreshMedia(clicked)
                                                }
                                            },
                                            onRetryItem = { m -> repository.retryFailedOrRefreshMedia(m) },
                                            onLongPress = {
                                                selectedMessageIds = if (isAlbumSelected) {
                                                    selectedMessageIds - albumIds
                                                } else {
                                                    selectedMessageIds + albumIds
                                                }
                                            }
                                        )
                                    }

                                    is com.example.mikayala.ui.chat.ChatRow.Single -> {
                                        val message = row.message
                                        val isSelected = message.id in selectedMessageIds
                                        if (message.type == "call_event" && !message.isDeletedForEveryone) {
                                            CallEventRow(
                                                content = message.content,
                                                isMine = repository.isMessageFromMe(message),
                                                timeFormatted = timeFormat.format(Date(message.createdAt)),
                                                modifier = Modifier.longPressFirst {
                                                    if (selectedMessageIds.isEmpty()) selectedMessageForOptions = message
                                                }
                                            )
                                        } else MessageBubble(
                                            message = message,
                                            repository = repository,
                                            currentUserId = myUserId,
                                            timeFormatted = timeFormat.format(Date(message.createdAt)),
                                            userSettings = userSettings,
                                            videoThumbnailUrls = videoThumbnailUrls,
                                            onRequestVideoThumbnail = { m -> repository.requestVideoThumbnail(m.id, m.coupleId) },
                                            onOpenMediaViewer = { id -> viewerInitialMessageId = id },
                                            searchHighlightQuery = if (searchMode == "search") searchQuery else "",
                                            isHighlighted = highlightedMessageId == message.id,
                                            isGroupedWithPrev = isGroupedWithPrev,
                                            isSelected = isSelected,
                                            isMultiSelectActive = selectedMessageIds.isNotEmpty(),
                                            onJumpToMessage = jumpToMessageById,
                                            onToggleSelect = {
                                                selectedMessageIds = if (isSelected) {
                                                    selectedMessageIds - message.id
                                                } else {
                                                    selectedMessageIds + message.id
                                                }
                                            },
                                            onLongPress = {
                                                if (selectedMessageIds.isEmpty()) {
                                                    selectedMessageForOptions = message
                                                } else {
                                                    selectedMessageIds = if (isSelected) {
                                                        selectedMessageIds - message.id
                                                    } else {
                                                        selectedMessageIds + message.id
                                                    }
                                                }
                                            },
                                            onReply = { replyToMessage = message },
                                            onToggleReaction = { emoji -> repository.toggleReaction(message.id, emoji) },
                                            onViewOnceClicked = {
                                                repository.markViewOnceAsViewed(message.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Bulle d'activité partenaire façon WhatsApp (3 points animés GPU ou micro)
                        if (isPartnerTyping || isPartnerRecording) {
                            item(key = "partner_typing_indicator") {
                                val partnerDisplayName = userSettings.partnerNickname.ifBlank { "Votre partenaire" }
                                PartnerTypingBubble(
                                    partnerName = partnerDisplayName,
                                    isRecording = isPartnerRecording
                                )
                            }
                        }
                    }
                }

                // Floating Apple Frosted Scroll-to-Bottom Button + Unread Count Badge
                androidx.compose.animation.AnimatedVisibility(
                    visible = showScrollToBottom && messages.isNotEmpty(),
                    enter = fadeIn(tween(160)) + scaleIn(AppleMotion.bouncySpring(), initialScale = 0.78f),
                    exit = fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.82f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 10.dp)
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        AppleGlassSurface(
                            shape = CircleShape,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .padding(top = 4.dp, end = 2.dp)
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    val target = rows.size - 1 + if (hasOlderHeader) 1 else 0
                                    if (target >= 0) coroutineScope.launch { listState.animateScrollToItem(target) }
                                }
                                .testTag("chat_scroll_bottom_fab")
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = AppleSvgIcons.Down,
                                    contentDescription = "Aller au dernier message",
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (unreadWhileScrolledUp > 0) {
                            Surface(
                                shape = CircleShape,
                                color = palette.secondary,
                                modifier = Modifier.defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (unreadWhileScrolledUp > 99) "99+" else unreadWhileScrolledUp.toString(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Reply Bar Banner (Spring Reveal)
            AnimatedVisibility(
                visible = replyToMessage != null,
                enter = fadeIn(tween(160)) + slideInVertically(AppleMotion.snappySpring()) { it / 2 } + expandVertically(AppleMotion.snappySpring()),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(140))
            ) {
                replyToMessage?.let { reply ->
                    val partnerReplyName = userSettings.partnerNickname.ifBlank { "votre partenaire" }
                    Surface(
                        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.5.dp, palette.border),
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.accent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (repository.isMessageFromMe(reply)) "Réponse à vous-même" else "Réponse à $partnerReplyName",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent
                                )
                                Text(
                                    text = messagePreviewText(reply),
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                    maxLines = 1
                                )
                            }
                            IconButton(onClick = { replyToMessage = null }) {
                                Icon(AppleSvgIcons.Close, contentDescription = "Annuler", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Editing Bar Banner (Spring Reveal)
            AnimatedVisibility(
                visible = editingMessageId != null,
                enter = fadeIn(tween(160)) + slideInVertically(AppleMotion.snappySpring()) { it / 2 } + expandVertically(AppleMotion.snappySpring()),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(140))
            ) {
                Surface(
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(0.5.dp, palette.border),
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "Modification du message", fontSize = 12.sp, color = palette.accent, fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = {
                            editingMessageId = null
                            chatInput.clear()
                        }) {
                            Icon(AppleSvgIcons.Close, contentDescription = "Annuler", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Ligne discrète des messages programmés
            AnimatedVisibility(visible = scheduledMessages.isNotEmpty()) {
                Surface(
                    onClick = { showScheduledListSheet = true },
                    color = palette.surfaceElevated,
                    border = BorderStroke(0.5.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("chat_scheduled_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (scheduledMessages.size == 1) {
                                "1 message programmé"
                            } else {
                                "${scheduledMessages.size} messages programmés"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.accent,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Voir les messages programmés",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Barre de saisie & Enregistreur vocal WhatsApp haute fidélité
            Box(modifier = Modifier.fillMaxWidth()) {
                VoiceNoteRecorder(
                    manager = voiceNoteManager,
                    input = chatInput,
                    onKeyboardMedia = { uri, mime, keepAlive ->
                        val reply = replyToMessage
                        repository.sendStickerUri(
                            uri = uri,
                            mime = mime,
                            replyToId = reply?.id,
                            replyToContent = reply?.let(::messagePreviewText),
                            keepAlive = keepAlive
                        )
                        replyToMessage = null
                    },
                    inputFocusRequester = inputFocusRequester,
                    onSendText = {
                        val currentEditId = editingMessageId
                        val contentToSend = chatInput.text
                        if (currentEditId != null) {
                            repository.editMessage(currentEditId, contentToSend)
                            editingMessageId = null
                            chatInput.clear()
                        } else {
                            repository.sendMessage(
                                content = contentToSend,
                                type = "text",
                                replyToId = replyToMessage?.id,
                                replyToContent = replyToMessage?.let(::messagePreviewText)
                            )
                            com.example.mikayala.util.DeviceProfile.performConfirmHaptic(hostView)
                            if (com.example.mikayala.ui.effects.LoveEffects.isLoveMessage(contentToSend)) {
                                com.example.mikayala.ui.effects.LoveEffects.burst(com.example.mikayala.ui.effects.LoveEffects.Theme.LOVE)
                            }
                            chatInput.clear()
                            replyToMessage = null
                        }
                    },
                    onSendTextLongClick = if (editingMessageId == null) {
                        { if (chatInput.text.isNotBlank()) showSendOptionsMenu = true }
                    } else null,
                    onSendVoiceNote = { file, duration ->
                        repository.sendVoiceNote(file.absolutePath, duration)
                        Toast.makeText(context, "Vocal en cours d'envoi…", Toast.LENGTH_SHORT).show()
                    },
                    onRequestRecordPermission = {
                        recordAudioLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                    },
                    hasRecordPermission = { hasRecordAudioPermission() },
                    onAttachmentClick = {
                        showEmojiBar = false
                        showAttachmentSheet = true
                    },
                    onCameraClick = {
                        showEmojiBar = false
                        inAppCameraMode = CameraCaptureMode.PHOTO
                        showInAppCamera = true
                    },
                    onEmojiClick = {
                        val opening = !showEmojiBar
                        if (opening) {
                            emojiToggleGuardUntilMs = android.os.SystemClock.uptimeMillis() + 500L
                            emojiSearchFocused = false
                            showEmojiBar = true
                            focusManager.clearFocus(force = true)
                            hideSoftKeyboardNow()
                        } else {
                            emojiToggleGuardUntilMs = 0L
                            emojiSearchFocused = false
                            showEmojiBar = false
                            inputFocusRequester.requestFocus()
                            showSoftKeyboardNow()
                        }
                    },
                    showEmojiBar = showEmojiBar,
                    onInputFocused = {
                        emojiSearchFocused = false
                        // Sous Android 8, clearFocus() peut déclencher un focus tardif qui refermerait aussitôt le panneau
                        val guarded = android.os.SystemClock.uptimeMillis() < emojiToggleGuardUntilMs
                        if (showEmojiBar && !guarded) showEmojiBar = false
                    },
                    enterIsSend = userSettings.enterIsSend
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 12.dp)
                ) {
                    DropdownMenu(
                        expanded = showSendOptionsMenu,
                        onDismissRequest = { showSendOptionsMenu = false },
                        containerColor = palette.modal
                    ) {
                        DropdownMenuItem(
                            text = { Text("Envoyer sans son", color = palette.textPrimary) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsOff,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showSendOptionsMenu = false
                                val contentToSend = chatInput.text
                                if (contentToSend.isNotBlank()) {
                                    repository.sendMessage(
                                        content = contentToSend,
                                        type = "text",
                                        replyToId = replyToMessage?.id,
                                        replyToContent = replyToMessage?.let(::messagePreviewText),
                                        silent = true
                                    )
                                    if (com.example.mikayala.ui.effects.LoveEffects.isLoveMessage(contentToSend)) {
                                        com.example.mikayala.ui.effects.LoveEffects.burst(com.example.mikayala.ui.effects.LoveEffects.Theme.LOVE)
                                    }
                                    chatInput.clear()
                                    replyToMessage = null
                                    Toast.makeText(context, "Message envoyé sans son", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Programmer", color = palette.textPrimary) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = palette.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showSendOptionsMenu = false
                                val contentToSchedule = chatInput.text.trim()
                                if (contentToSchedule.isNotEmpty()) {
                                    scheduleSheetIsEdit = false
                                    scheduleSheetDraft = com.example.mikayala.util.ScheduledMessage(
                                        text = contentToSchedule,
                                        at = System.currentTimeMillis() + 3_600_000L
                                    )
                                }
                            }
                        )
                    }
                }
            }

            if (showScheduledListSheet) {
                com.example.mikayala.ui.components.ScheduledMessagesListSheet(
                    items = scheduledMessages,
                    onEdit = { msg ->
                        showScheduledListSheet = false
                        scheduleSheetIsEdit = true
                        scheduleSheetDraft = msg
                    },
                    onSendNow = { msg ->
                        com.example.mikayala.util.ScheduledMessages.remove(context, msg.id)
                        repository.sendMessage(
                            content = msg.text,
                            type = "text",
                            silent = msg.silent
                        )
                        Toast.makeText(context, "Message envoyé", Toast.LENGTH_SHORT).show()
                        if (scheduledMessages.size <= 1) showScheduledListSheet = false
                    },
                    onCancel = { msg ->
                        com.example.mikayala.util.ScheduledMessages.remove(context, msg.id)
                        Toast.makeText(context, "Message programmé annulé", Toast.LENGTH_SHORT).show()
                        if (scheduledMessages.size <= 1) showScheduledListSheet = false
                    },
                    onDismiss = { showScheduledListSheet = false }
                )
            }

            scheduleSheetDraft?.let { draft ->
                com.example.mikayala.ui.components.ScheduleMessageSheet(
                    initialText = draft.text,
                    initialAtMillis = draft.at,
                    initialSilent = draft.silent,
                    isEditing = scheduleSheetIsEdit,
                    onConfirm = { newText, atMillis, silentFlag ->
                        val item = draft.copy(text = newText, at = atMillis, silent = silentFlag)
                        if (scheduleSheetIsEdit) {
                            com.example.mikayala.util.ScheduledMessages.update(context, item)
                            Toast.makeText(context, "Message programmé mis à jour", Toast.LENGTH_SHORT).show()
                        } else {
                            com.example.mikayala.util.ScheduledMessages.add(context, item)
                            chatInput.clear()
                            replyToMessage = null
                            Toast.makeText(context, "Message programmé", Toast.LENGTH_SHORT).show()
                        }
                        scheduleSheetDraft = null
                    },
                    onDismiss = { scheduleSheetDraft = null }
                )
            }

            // Zone basse unique (clavier <-> panneau Émojis / Stickers dépliable façon WhatsApp)
            ChatBottomArea(
                panelOpen = showEmojiBar,
                searching = emojiSearchFocused && emojiPanelTab == 0,
                savedKeyboardPx = savedKeyboardPx,
                maxContainerHeightPx = chatContainerHeightPx,
                expanded = emojiPanelExpanded,
                onExpandedChange = { emojiPanelExpanded = it },
                hasExternalBottomBar = hasExternalBottomBar,
                onKeyboardHeight = { h ->
                    savedKeyboardPx = h
                    draftPrefs.edit().putInt("keyboard_height_px", h).apply()
                }
            ) { isExpanded, onToggleExpand, dragHandleModifier ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.surface)
                ) {
                    // Poignée façon WhatsApp : glisser vers le haut/bas ou toucher pour déplier/replier
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(dragHandleModifier)
                            .clickable(onClick = onToggleExpand)
                            .testTag("emoji_panel_expand_handle")
                            .padding(top = 6.dp, bottom = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(40.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(palette.borderStrong)
                            )
                            Icon(
                                imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                                contentDescription = if (isExpanded) "Réduire le panneau" else "Agrandir le panneau",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(0 to "Émojis", 1 to "Stickers").forEach { (tabIdx, label) ->
                            val selected = emojiPanelTab == tabIdx
                            Surface(
                                onClick = {
                                    emojiPanelTab = tabIdx
                                    if (tabIdx == 1 && emojiSearchFocused) {
                                        emojiSearchFocused = false
                                        focusManager.clearFocus(force = true)
                                        hideSoftKeyboardNow()
                                    }
                                },
                                shape = CircleShape,
                                color = if (selected) palette.accentSoft else palette.surfaceElevated,
                                border = BorderStroke(0.6.dp, if (selected) palette.accent else palette.border),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) palette.accent else palette.textSecondary
                                    )
                                }
                            }
                        }
                    }
                    if (emojiPanelTab == 0) {
                        EmojiPicker(
                            onEmojiSelected = { emoji ->
                                chatInput.value = chatInput.value.insert(emoji)
                            },
                            onBackspace = {
                                chatInput.value = chatInput.value.backspace()
                            },
                            onSearchFocusChanged = { emojiSearchFocused = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    } else {
                        StickerPickerPanel(
                            onSendBuiltInSticker = { sticker ->
                                repository.sendMessage(
                                    content = encodeSticker(sticker),
                                    type = "sticker",
                                    replyToId = replyToMessage?.id,
                                    replyToContent = replyToMessage?.let(::messagePreviewText)
                                )
                                replyToMessage = null
                            },
                            onSendPhotoSticker = { file ->
                                repository.sendPhotoSticker(
                                    file = file,
                                    replyToId = replyToMessage?.id,
                                    replyToContent = replyToMessage?.let(::messagePreviewText)
                                )
                                replyToMessage = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }
        }

        // Attachment and Chat Games Bottom Sheet Modal (From Trombone 📎)
        if (showAttachmentSheet) {
            ChatAttachmentAndGamesBottomSheet(
                onDismiss = { showAttachmentSheet = false },
                onSendGallery = {
                    showAttachmentSheet = false
                    try {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    } catch (e: Exception) {
                        Toast.makeText(context, "Impossible d'ouvrir la galerie", Toast.LENGTH_SHORT).show()
                    }
                },
                onSendCamera = {
                    showAttachmentSheet = false
                    inAppCameraMode = CameraCaptureMode.PHOTO
                    showInAppCamera = true
                },
                onSendVideo = {
                    showAttachmentSheet = false
                    try {
                        videoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    } catch (e: Exception) {
                        Toast.makeText(context, "Impossible d'ouvrir le sélecteur vidéo", Toast.LENGTH_SHORT).show()
                    }
                },
                onSendLocation = {
                    showAttachmentSheet = false
                    if (com.example.mikayala.util.OneShotLocation.hasPermission(context)) sendRealLocation()
                    else locationPermissionLauncher.launch(arrayOf(
                        android.Manifest.permission.ACCESS_FINE_LOCATION,
                        android.Manifest.permission.ACCESS_COARSE_LOCATION
                    ))
                },
                onSendContact = {
                    showAttachmentSheet = false
                    try {
                        contactLauncher.launch(android.content.Intent(
                            android.content.Intent.ACTION_PICK,
                            android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                        ))
                    } catch (e: Exception) {
                        Toast.makeText(context, "Carnet d'adresses indisponible", Toast.LENGTH_SHORT).show()
                    }
                },
                onSendDocument = {
                    showAttachmentSheet = false
                    try {
                        documentLauncher.launch("*/*")
                    } catch (e: Exception) {
                        Toast.makeText(context, "Impossible d'ouvrir le sélecteur de fichiers", Toast.LENGTH_SHORT).show()
                    }
                },
                onSendAudio = {
                    showAttachmentSheet = false
                    try { audioFileLauncher.launch("audio/*") } catch (e: Exception) {
                        Toast.makeText(context, "Impossible d'ouvrir le sélecteur audio", Toast.LENGTH_SHORT).show()
                    }
                },
                onSendPoll = {
                    showAttachmentSheet = false
                    showPollComposer = true
                },
                onSendEvent = {
                    showAttachmentSheet = false
                    showEventComposer = true
                },
                // « Image IA » retirée : aucune génération d'image n'existe (seul un texte était envoyé)
                onSendAiImage = null,
                // Chat Games
                onSendScratchCard = {
                    showAttachmentSheet = false
                    gameComposer = "scratch"
                },
                onSendTruthOrDare = {
                    showAttachmentSheet = false
                    gameComposer = "truth"
                },
                onSendQuiz = {
                    showAttachmentSheet = false
                    showQuizComposer = true
                },
                onSendTicTacToe = {
                    showAttachmentSheet = false
                    repository.sendMessage(content = "Partie de Morpion de Couple ! ⭕❌", type = "tictactoe", mediaUrl = "---------")
                    Toast.makeText(context, "Partie de Morpion lancée dans le chat ⭕❌", Toast.LENGTH_SHORT).show()
                },
                onSendDilemma = {
                    showAttachmentSheet = false
                    repository.sendMessage(content = "Tu préfères ? ⚖️", type = "dilemma", mediaUrl = com.example.mikayala.util.GameContent.dilemmas.random())
                    Toast.makeText(context, "Dilemme envoyé ⚖️", Toast.LENGTH_SHORT).show()
                },
                onSendLoveCoupon = {
                    showAttachmentSheet = false
                    gameComposer = "coupon"
                },
                onSendWheel = {
                    showAttachmentSheet = false
                    gameComposer = "wheel"
                },
                onSendRps = {
                    showAttachmentSheet = false
                    repository.sendMessage(content = "Pierre, feuille, ciseaux ! Choisis en secret 🤫", type = "rps", mediaUrl = "rps")
                },
                onSendWhoOfUs = {
                    showAttachmentSheet = false
                    gameComposer = "whoofus"
                },
                onSendConnect4 = {
                    showAttachmentSheet = false
                    repository.sendMessage(content = "Partie de Puissance 4 ! 🔴🟢", type = "connect4", mediaUrl = com.example.mikayala.util.Connect4.EMPTY)
                }
            )
        }

        when (gameComposer) {
            "scratch" -> com.example.mikayala.ui.games.TextGameComposer(
                title = "🎁 Ta carte à gratter",
                hint = "Ce que ton amour va gagner…",
                draftKey = "scratch",
                suggestions = com.example.mikayala.util.GameContent.scratchPrizes,
                onDismiss = { gameComposer = null },
                onSend = { prize ->
                    gameComposer = null
                    repository.sendMessage(content = "🎁 Carte mystère : $prize", type = "scratch_card")
                }
            )
            "coupon" -> com.example.mikayala.ui.games.TextGameComposer(
                title = "🎟️ Ton bon d'amour",
                hint = "Bon pour…",
                draftKey = "coupon",
                suggestions = com.example.mikayala.util.GameContent.coupons,
                onDismiss = { gameComposer = null },
                onSend = { text ->
                    gameComposer = null
                    repository.sendMessage(content = "🎟️ Bon d'amour : $text", type = "coupon")
                }
            )
            "whoofus" -> com.example.mikayala.ui.games.TextGameComposer(
                title = "👀 Qui de nous deux ?",
                hint = "Qui de nous deux…",
                draftKey = "whoofus",
                suggestions = com.example.mikayala.util.GameContent.whoOfUs,
                onDismiss = { gameComposer = null },
                onSend = { q ->
                    gameComposer = null
                    repository.sendMessage(content = q, type = "whoofus", mediaUrl = "whoofus")
                }
            )
            "truth" -> com.example.mikayala.ui.games.TruthOrDareComposer(
                truths = com.example.mikayala.util.GameContent.truths,
                dares = com.example.mikayala.util.GameContent.dares,
                onDismiss = { gameComposer = null },
                onSend = { isDare, text ->
                    gameComposer = null
                    repository.sendMessage(content = (if (isDare) "🔥 Action : " else "✨ Vérité : ") + text, type = "truth_or_dare", mediaUrl = if (isDare) "action" else "verite")
                }
            )
            "wheel" -> com.example.mikayala.ui.games.WheelComposer(
                defaults = com.example.mikayala.util.GameContent.wheelDefaults,
                onDismiss = { gameComposer = null },
                onSend = { items ->
                    gameComposer = null
                    repository.sendMessage(content = "Roue de l'amour 🎡", type = "wheel", mediaUrl = items.joinToString("|"))
                }
            )
        }

        if (showPollComposer) {
            com.example.mikayala.ui.components.PollComposerDialog(
                onDismiss = { showPollComposer = false },
                onSend = { question, options ->
                    showPollComposer = false
                    repository.sendMessage(content = question, type = "poll", mediaUrl = options.joinToString("|"))
                }
            )
        }
        if (showQuizComposer) {
            com.example.mikayala.ui.components.QuizComposerDialog(
                onDismiss = { showQuizComposer = false },
                onSend = { question, answer ->
                    showQuizComposer = false
                    repository.sendMessage(content = "🧠 Quiz : $question", type = "quiz", mediaUrl = answer)
                }
            )
        }
        if (showEventComposer) {
            com.example.mikayala.ui.components.EventComposerDialog(
                onDismiss = { showEventComposer = false },
                onSend = { title, whenText ->
                    showEventComposer = false
                    repository.sendMessage(content = if (whenText.isBlank()) title else "$title ($whenText)", type = "event")
                }
            )
        }

        // Visionneuse plein écran (HorizontalPager photos + vidéos)
        viewerInitialMessageId?.let { initialId ->
            com.example.mikayala.ui.chat.MediaViewerDialog(
                items = viewerMediaItems,
                initialMessageId = initialId,
                partnerNickname = userSettings.partnerNickname,
                isFromMe = { repository.isMessageFromMe(it) },
                thumbnailUrls = videoThumbnailUrls,
                onRequestThumbnail = { m -> repository.requestVideoThumbnail(m.id, m.coupleId) },
                onRetryMedia = { m -> repository.retryFailedOrRefreshMedia(m) },
                onReply = { m -> replyToMessage = m },
                onReactHeart = { m -> repository.toggleReaction(m.id, "❤️") },
                onSaveToVault = { m ->
                    if (m.status == "pending" || m.status == "failed") {
                        Toast.makeText(context, "Attends que le message soit envoyé.", Toast.LENGTH_SHORT).show()
                    } else {
                        coroutineScope.launch {
                            val ok = repository.saveMessageToVault(m)
                            Toast.makeText(
                                context,
                                if (ok) "Ajouté au coffre" else "Non ajouté au coffre : vérifiez la connexion",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                onEdit = { m ->
                    val url = m.mediaUrl
                    if (!url.isNullOrBlank()) {
                        viewerInitialMessageId = null
                        activeMediaEditorTarget = MediaEditorTarget.PhotoUrl(url)
                    }
                },
                onShowInChat = { m ->
                    viewerInitialMessageId = null
                    jumpToMessageById(m.id)
                },
                onDelete = { m -> repository.deleteMessage(m.id, false) },
                onDismiss = { viewerInitialMessageId = null }
            )
        }

        // Option Bottom Sheet Modal
        selectedMessageForOptions?.let { message ->
            MessageOptionBottomSheet(
                message = message,
                isFromMe = repository.isMessageFromMe(message),
                onDismiss = { selectedMessageForOptions = null },
                onReply = {
                    replyToMessage = message
                    selectedMessageForOptions = null
                },
                onEdit = {
                    editingMessageId = message.id
                    chatInput.value = TextFieldValue(message.content, TextRange(message.content.length))
                    selectedMessageForOptions = null
                },
                onToggleStar = { repository.toggleStarred(message.id) },
                onTogglePin = { repository.togglePinned(message.id) },
                onSaveToVault = {
                    if (message.status == "pending" || message.status == "failed") {
                        Toast.makeText(context, "Attends que le message soit envoyé.", Toast.LENGTH_SHORT).show()
                    } else {
                        coroutineScope.launch {
                            val ok = repository.saveMessageToVault(message)
                            Toast.makeText(
                                context,
                                if (ok) "Ajouté au coffre" else "Non ajouté au coffre : vérifiez la connexion",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                onDeleteForMe = { repository.deleteMessage(message.id, false) },
                onDeleteForEveryone = { repository.deleteMessage(message.id, true) },
                onToggleReaction = { emoji -> repository.toggleReaction(message.id, emoji) },
                onSelect = { selectedMessageIds = setOf(message.id) }
            )
        }

        // 📷 IN-APP PHOTO & VIDEO CAMERA CAPTURE (Switch tabs + flash + flip)
        if (showInAppCamera) {
            InAppCameraCaptureDialog(
                initialMode = inAppCameraMode,
                onDismiss = { showInAppCamera = false },
                onOpenGallery = {
                    showInAppCamera = false
                    try {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    } catch (_: Exception) {
                        Toast.makeText(context, "Impossible d'ouvrir la galerie", Toast.LENGTH_SHORT).show()
                    }
                },
                onPhotoCaptured = { uri ->
                    showInAppCamera = false
                    activeMediaEditorTarget = MediaEditorTarget.PhotoUri(uri)
                },
                onVideoCaptured = { uri ->
                    showInAppCamera = false
                    activeMediaEditorTarget = MediaEditorTarget.Video(uri)
                }
            )
        }

        // 🎨 NATIVE FULL-SCREEN MULTIMEDIA EDITORS (Before Sending)
        activeMediaEditorTarget?.let { target ->
            val defaultQuality = SendQuality.fromPref(userSettings.photoUploadQuality)
            Dialog(
                onDismissRequest = { activeMediaEditorTarget = null },
                properties = androidx.compose.ui.window.DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false
                )
            ) {
                when (target) {
                    is MediaEditorTarget.PhotoUri -> {
                        PhotoEditorScreen(
                            imageUri = target.uri,
                            initialQuality = defaultQuality,
                            onDismiss = { activeMediaEditorTarget = null },
                            onComplete = { webpBytes, caption, isViewOnce ->
                                activeMediaEditorTarget = null
                                repository.sendEditedImageMedia(webpBytes, caption, isViewOnce)
                                Toast.makeText(context, "Photo en cours d'envoi…", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    is MediaEditorTarget.PhotoBitmap -> {
                        PhotoEditorScreen(
                            bitmap = target.bitmap,
                            initialQuality = defaultQuality,
                            onDismiss = { activeMediaEditorTarget = null },
                            onComplete = { webpBytes, caption, isViewOnce ->
                                activeMediaEditorTarget = null
                                repository.sendEditedImageMedia(webpBytes, caption, isViewOnce)
                                Toast.makeText(context, "Photo en cours d'envoi…", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    is MediaEditorTarget.PhotoUrl -> {
                        PhotoEditorScreen(
                            imageUrl = target.url,
                            initialQuality = defaultQuality,
                            onDismiss = { activeMediaEditorTarget = null },
                            onComplete = { webpBytes, caption, isViewOnce ->
                                activeMediaEditorTarget = null
                                repository.sendEditedImageMedia(webpBytes, caption, isViewOnce)
                                Toast.makeText(context, "Photo en cours d'envoi…", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    is MediaEditorTarget.Video -> {
                        VideoEditorScreen(
                            videoUri = target.uri,
                            initialQuality = defaultQuality,
                            onDismiss = { activeMediaEditorTarget = null },
                            onComplete = { exportedFile, caption, isViewOnce ->
                                activeMediaEditorTarget = null
                                repository.sendEditedVideoMedia(exportedFile, caption, isViewOnce)
                                Toast.makeText(context, "Vidéo en cours d'envoi…", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                    is MediaEditorTarget.Batch -> {
                        MultiMediaEditorScreen(
                            uris = target.uris,
                            initialQuality = defaultQuality,
                            onDismiss = { activeMediaEditorTarget = null },
                            onSendBatch = { drafts, quality ->
                                activeMediaEditorTarget = null
                                repository.sendMediaBatch(drafts, quality)
                                Toast.makeText(context, "${drafts.size} média(s) en cours d'envoi…", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun getDayHeaderText(timestamp: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
    val now = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }

    return when {
        cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
        cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) -> "Aujourd'hui"

        cal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
        cal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) -> "Hier"

        else -> {
            val format = SimpleDateFormat("d MMMM yyyy", Locale.FRANCE)
            format.format(Date(timestamp))
        }
    }
}

private fun messagePreviewText(m: MessageEntity): String = when (m.type) {
    "sticker" -> "Sticker"
    "audio", "voice" -> "Note vocale"
    "image", "photo" -> if (m.isViewOnce) "Photo à vue unique" else m.content.ifBlank { "Photo" }
    "video" -> if (m.isViewOnce) "Vidéo à vue unique" else m.content.ifBlank { "Vidéo" }
    "document" -> m.content.ifBlank { "Document" }
    "location" -> "Position"
    "contact" -> m.content.ifBlank { "Contact" }
    else -> m.content.ifBlank { "Média" }
}

private fun formatShortDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(Locale.FRANCE, min, sec)
}

private fun computeAnniversaryBanner(anniversaryMillis: Long): String? {
    if (anniversaryMillis <= 0L) return null
    val start = Calendar.getInstance().apply { timeInMillis = anniversaryMillis }
    val today = Calendar.getInstance()
    if (today.timeInMillis <= start.timeInMillis) return null
    if (start.get(Calendar.DAY_OF_MONTH) != today.get(Calendar.DAY_OF_MONTH)) return null
    val months = (today.get(Calendar.YEAR) - start.get(Calendar.YEAR)) * 12 +
        (today.get(Calendar.MONTH) - start.get(Calendar.MONTH))
    if (months <= 0) return null
    return if (months % 12 == 0) {
        val years = months / 12
        if (years == 1) "Joyeux 1 an ensemble !" else "Joyeux $years ans ensemble !"
    } else {
        "Joyeux $months mois ensemble !"
    }
}

@Composable
private fun PartnerTypingBubble(
    partnerName: String,
    isRecording: Boolean
) {
    val c = MikayalaColors
    val transition = rememberInfiniteTransition(label = "typing_dots")
    val enterScale = remember { Animatable(0.86f) }
    LaunchedEffect(Unit) {
        enterScale.animateTo(1f, AppleMotion.bouncySpring())
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp)
            .graphicsLayer {
                val s = enterScale.value
                scaleX = s
                scaleY = s
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.06f, 0.9f)
            },
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
            color = c.bubbleIncoming,
            border = if (!c.isDark) BorderStroke(0.5.dp, c.border) else null,
            shadowElevation = 1.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (isRecording) {
                    val pulseScale by transition.animateFloat(
                        initialValue = 0.92f,
                        targetValue = 1.18f,
                        animationSpec = infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                        label = "rec_mic_scale"
                    )
                    val pulseAlpha by transition.animateFloat(
                        initialValue = 0.5f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
                        label = "rec_dot"
                    )
                    Icon(
                        imageVector = AppleSvgIcons.Mic,
                        contentDescription = null,
                        tint = c.secondary.copy(alpha = pulseAlpha),
                        modifier = Modifier
                            .size(15.dp)
                            .graphicsLayer {
                                scaleX = pulseScale
                                scaleY = pulseScale
                            }
                    )
                    Text(
                        text = "$partnerName enregistre un vocal…",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.textSecondary
                    )
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(0, 140, 280).forEach { delayMs ->
                            val wave by transition.animateFloat(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(460, delayMillis = delayMs, easing = FastOutSlowInEasing),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "dot_$delayMs"
                            )
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .graphicsLayer {
                                        translationY = -4.5f * wave
                                        val s = 0.85f + 0.30f * wave
                                        scaleX = s
                                        scaleY = s
                                        alpha = 0.50f + 0.50f * wave
                                    }
                                    .clip(CircleShape)
                                    .background(c.secondary)
                            )
                        }
                    }
                    Text(
                        text = "$partnerName écrit…",
                        fontSize = 11.sp,
                        color = c.textMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun DateHeaderItem(dayText: String) {
    val c = MikayalaColors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = c.surfaceElevated.copy(alpha = 0.94f),
            border = BorderStroke(0.5.dp, c.border),
            shadowElevation = 1.dp
        ) {
            Text(
                text = dayText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.textSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun ReactionsBadgeRow(
    reactions: List<GroupedReaction>,
    onToggleReaction: (String) -> Unit
) {
    val alreadyThere = remember { reactions.map { it.emoji }.toSet() }
    if (reactions.isEmpty()) return
    val c = MikayalaColors
    Row(
        modifier = Modifier
            .padding(top = 3.dp, bottom = 2.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        reactions.forEach { r ->
            key(r.emoji) {
                var shown by remember { mutableStateOf(r.emoji in alreadyThere) }
                LaunchedEffect(Unit) { shown = true }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (r.includesMe) c.accentSoft else c.surfaceElevated,
                    border = BorderStroke(0.5.dp, if (r.includesMe) c.accent else c.border),
                    modifier = Modifier
                        .popWhenShown(r.emoji, shown)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleReaction(r.emoji) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        EmojiGlyph(emoji = r.emoji, size = 16.dp)
                        if (r.count > 1) {
                            Text(
                                text = r.count.toString(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (r.includesMe) c.accent else c.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    repository: MikayalaRepository,
    currentUserId: String,
    timeFormatted: String,
    userSettings: com.example.mikayala.data.model.UserSettingsEntity,
    videoThumbnailUrls: Map<String, String> = emptyMap(),
    onRequestVideoThumbnail: (MessageEntity) -> Unit = {},
    onOpenMediaViewer: (String) -> Unit = {},
    searchHighlightQuery: String = "",
    isHighlighted: Boolean = false,
    isGroupedWithPrev: Boolean = false,
    isSelected: Boolean = false,
    isMultiSelectActive: Boolean = false,
    onJumpToMessage: (String) -> Unit = {},
    onToggleSelect: () -> Unit = {},
    onLongPress: () -> Unit,
    onReply: () -> Unit,
    onToggleReaction: (String) -> Unit,
    onViewOnceClicked: () -> Unit
) {
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val bubbleMaxWidth = remember(screenWidthDp) { (screenWidthDp * 0.78f).coerceIn(200f, 440f).dp }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val isSender = repository.isMessageFromMe(message)
    val palette = MikayalaColors
    val cornerRadius = userSettings.bubbleCornerRadiusDp.coerceIn(10, 26).dp
    val tailRadius = if (userSettings.showBubbleTails) 4.dp else cornerRadius
    val bubbleShape = RoundedCornerShape(
        topStart = if (!isSender && !isGroupedWithPrev) tailRadius else cornerRadius,
        topEnd = if (isSender && !isGroupedWithPrev) tailRadius else cornerRadius,
        bottomStart = cornerRadius,
        bottomEnd = cornerRadius
    )
    val resolvedBubble = SoftChatStyles.bubble(userSettings.bubbleStyle, palette, isSender)
    val isOutgoingSolidBubble = isSender && !resolvedBubble.outlined

    val maxDragPx = remember(density) { with(density) { 64.dp.toPx() } }
    val triggerDragPx = remember(density) { with(density) { 40.dp.toPx() } }
    val swipeAnim = remember(message.id) { Animatable(0f) }
    var replyTriggered by remember { mutableStateOf(false) }

    var showQuickReactionPicker by remember { mutableStateOf(false) }
    // Position de la bulle à l'écran (pas un état observé : aucune recomposition pendant le défilement)
    val bubbleCenter = remember { FloatArray(2) }
    var showCustomEmojiDialog by remember { mutableStateOf(false) }

    val groupedReactions = remember(message.reactions, currentUserId) {
        ChatTextHelpers.groupReactions(message.reactions, currentUserId)
    }

    val highlightAlpha by animateFloatAsState(
        targetValue = if (isHighlighted) 0.24f else if (isSelected) 0.22f else 0f,
        animationSpec = tween(260),
        label = "msg_highlight_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    isHighlighted -> palette.secondary.copy(alpha = highlightAlpha)
                    highlightAlpha > 0f -> palette.accent.copy(alpha = highlightAlpha)
                    else -> Color.Transparent
                }
            )
            .pointerInput(message.id) {
                detectHorizontalDragGestures(
                    onDragStart = { replyTriggered = false },
                    onDragEnd = {
                        coroutineScope.launch {
                            swipeAnim.animateTo(
                                0f,
                                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                            )
                        }
                    },
                    onDragCancel = {
                        coroutineScope.launch { swipeAnim.animateTo(0f, tween(160)) }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val target = (swipeAnim.value + dragAmount).coerceIn(0f, maxDragPx)
                        coroutineScope.launch { swipeAnim.snapTo(target) }
                        if (target > triggerDragPx && !replyTriggered) {
                            replyTriggered = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onReply()
                        }
                    }
                )
            }
    ) {
        // Swipe-to-reply GPU-only indicator
        if (swipeAnim.value > 4f) {
            val progress = (swipeAnim.value / triggerDragPx).coerceIn(0f, 1.15f)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
                    .graphicsLayer {
                        scaleX = progress
                        scaleY = progress
                        alpha = progress.coerceIn(0f, 1f)
                    }
            ) {
                Surface(
                    shape = CircleShape,
                    color = palette.secondary,
                    shadowElevation = 3.dp,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Reply,
                            contentDescription = "Répondre",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Frosted Glass Floating Quick Reaction Popup (Spring Pop-in)
        if (showQuickReactionPicker) {
            Popup(
                alignment = if (isSender) Alignment.TopEnd else Alignment.TopStart,
                offset = IntOffset(0, with(density) { (-52).dp.roundToPx() }),
                onDismissRequest = { showQuickReactionPicker = false },
                properties = PopupProperties(focusable = true)
            ) {
                val popScale = remember { Animatable(0.80f) }
                LaunchedEffect(Unit) {
                    popScale.animateTo(1f, AppleMotion.bouncySpring())
                }
                AppleGlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    tintColor = palette.modal,
                    alpha = if (palette.isDark) 0.84f else 0.92f,
                    shadowElevation = 12.dp,
                    modifier = Modifier.graphicsLayer {
                        val s = popScale.value
                        scaleX = s
                        scaleY = s
                        alpha = ((s - 0.80f) / 0.20f).coerceIn(0f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (isSender) 0.9f else 0.1f, 1f)
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("❤️", "🔥", "🥰", "😂", "😮", "👍", "🙏", "✨").forEach { emoji ->
                            val isSelectedEmoji = groupedReactions.any { it.emoji == emoji && it.includesMe }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelectedEmoji) palette.accentSoft else Color.Transparent)
                                    .clickable {
                                        onToggleReaction(emoji)
                                        showQuickReactionPicker = false
                                    }
                            ) {
                                EmojiGlyph(emoji = emoji, size = 21.dp)
                            }
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(palette.secondarySoft)
                                .clickable {
                                    showQuickReactionPicker = false
                                    showCustomEmojiDialog = true
                                }
                        ) {
                            Icon(
                                imageVector = AppleSvgIcons.Plus,
                                contentDescription = "Ajouter émoji",
                                tint = palette.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Main message container shifted strictly on GPU via graphicsLayer + Apple iMessage send/arrive spring
        Column(
            modifier = Modifier
                .appleMessagePopEntrance(
                    messageId = message.id,
                    createdAt = message.createdAt,
                    isSender = isSender
                )
                .graphicsLayer { translationX = swipeAnim.value }
                .fillMaxWidth()
                .padding(top = if (isGroupedWithPrev) 2.dp else 10.dp),
            horizontalAlignment = if (isSender) Alignment.End else Alignment.Start
        ) {
            // Clickable Bubble (Single tap toggles selection in multi-select mode or reactions, long press selects/options)
            Column(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        val p = coords.positionInRoot()
                        bubbleCenter[0] = p.x + coords.size.width / 2f
                        bubbleCenter[1] = p.y + coords.size.height / 2f
                    }
                    // Appui long pris AVANT le contenu (document, jeu, photo, sondage…) : ouvre toujours le
                    // menu du message. Avant, un document s'ouvrait au lieu du menu de suppression.
                    .longPressFirst(onLongPress)
                    .combinedClickable(
                        onClick = {
                            if (isMultiSelectActive) {
                                onToggleSelect()
                            } else if (message.type == "text" && message.status == "failed") {
                                repository.retryFailedOrRefreshMedia(message)
                            } else {
                                showQuickReactionPicker = !showQuickReactionPicker
                            }
                        },
                        // Double appui = ❤️ (comme Instagram/WhatsApp), avec une pluie de cœurs violets et verts
                        onDoubleClick = if (isMultiSelectActive) null else ({
                            showQuickReactionPicker = false
                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onToggleReaction("❤️")
                            com.example.mikayala.ui.effects.LoveEffects.burst(
                                com.example.mikayala.ui.effects.LoveEffects.Theme.LOVE, bubbleCenter[0], bubbleCenter[1], count = 14
                            )
                        })
                    ),
                horizontalAlignment = if (isSender) Alignment.End else Alignment.Start
            ) {
                val msgType = if (message.isDeletedForEveryone) "deleted_for_everyone" else message.type
                val usesExternalQuote = msgType in setOf("image", "photo", "video", "poll", "event", "calendar", "wheel", "roue", "scratch_card", "truth_or_dare", "rps", "whoofus", "connect4", "quiz", "tictactoe", "dilemma", "coupon")

                // Citations externes uniquement pour les cartes/jeux/médias spéciaux ; les bulles texte/vocaux/etc. intègrent la citation dedans comme WhatsApp
                if (usesExternalQuote && message.replyToContent != null) {
                    InlineReplyQuote(
                        replySender = message.replyToSender,
                        replyContent = message.replyToContent,
                        onOutgoingSolidBubble = false,
                        modifier = Modifier
                            .widthIn(max = bubbleMaxWidth)
                            .padding(bottom = 3.dp),
                        onClick = if (!message.replyToId.isNullOrBlank()) ({ message.replyToId?.let(onJumpToMessage) }) else null
                    )
                }

        // Message Content Variants (un message supprimé pour tous n'affiche plus son document, jeu, photo…)
        when (msgType) {
            "deleted_for_everyone" -> {
                Surface(
                    shape = bubbleShape,
                    color = palette.surfaceElevated.copy(alpha = 0.78f),
                    border = BorderStroke(0.5.dp, palette.border)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Block, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isSender) "Vous avez supprimé ce message" else "Ce message a été supprimé",
                            fontSize = 13.sp,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                            color = palette.textMuted
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = timeFormatted, fontSize = 11.sp, color = palette.textMuted)
                    }
                }
            }
            "image", "photo" -> {
                ImageMessageItem(
                    message = message,
                    isSender = isSender,
                    timeFormatted = timeFormatted,
                    groupedReactions = groupedReactions,
                    onToggleReaction = onToggleReaction,
                    onOpenViewer = { onOpenMediaViewer(message.id) },
                    onRetryMedia = { repository.retryFailedOrRefreshMedia(message) },
                    onViewOnceOpened = { onViewOnceClicked() }
                )
            }

            "video" -> {
                VideoMessageItem(
                    message = message,
                    isSender = isSender,
                    timeFormatted = timeFormatted,
                    thumbnailUrl = videoThumbnailUrls[message.id],
                    onRequestThumbnail = { onRequestVideoThumbnail(message) },
                    groupedReactions = groupedReactions,
                    onToggleReaction = onToggleReaction,
                    onOpenViewer = { onOpenMediaViewer(message.id) },
                    onRetryMedia = { repository.retryFailedOrRefreshMedia(message) },
                    onViewOnceOpened = { onViewOnceClicked() }
                )
            }

            "audio", "voice" -> {
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = bubbleShape,
                        color = resolvedBubble.background,
                        border = BorderStroke(0.5.dp, if (resolvedBubble.outlined) palette.borderStrong else palette.border),
                        shadowElevation = 1.dp,
                        modifier = Modifier.widthIn(min = minOf(238.dp, bubbleMaxWidth), max = bubbleMaxWidth)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) {
                            if (message.replyToContent != null) {
                                InlineReplyQuote(
                                    replySender = message.replyToSender,
                                    replyContent = message.replyToContent,
                                    onOutgoingSolidBubble = isOutgoingSolidBubble,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                    onClick = if (!message.replyToId.isNullOrBlank()) ({ message.replyToId?.let(onJumpToMessage) }) else null
                                )
                            }
                            VoicePlayerWaveform(
                                durationSeconds = message.duration,
                                isSender = isSender,
                                audioUrl = message.mediaUrl ?: message.storagePath,
                                messageId = message.id,
                                onRetryFetch = {
                                    val path = message.storagePath ?: ""
                                    if (path.isNotEmpty()) {
                                        repository.retryFetchMediaUrl(message.id, path)
                                    }
                                },
                                onOutgoingBubble = isOutgoingSolidBubble,
                                showAvatarBadge = true,
                                senderAvatarUrl = if (isSender) userSettings.avatarUrl else userSettings.partnerAvatarUrl,
                                isListened = message.isViewed,
                                isLoveTheme = userSettings.chatTheme.startsWith("love_"),
                                initialSpeed = userSettings.voicePlaybackSpeed,
                                onSpeedChanged = { repository.setVoicePlaybackSpeed(it) },
                                onStartedPlaying = { repository.markVoiceAsListened(message.id) },
                                metaContent = {
                                    BubbleMetaRow(
                                        timeFormatted = timeFormatted,
                                        isStarred = message.isStarred,
                                        isEdited = false,
                                        isSender = isSender,
                                        status = message.status,
                                        onOutgoingSolidBubble = isOutgoingSolidBubble
                                    )
                                }
                            )
                        }
                    }

                    ReactionsBadgeRow(
                        reactions = groupedReactions,
                        onToggleReaction = onToggleReaction
                    )
                }
            }

            "sticker" -> {
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    StickerMessageItem(
                        message = message,
                        isSender = isSender,
                        timeFormatted = timeFormatted,
                        metaContent = {
                            BubbleMetaRow(
                                timeFormatted = timeFormatted,
                                isStarred = message.isStarred,
                                isEdited = false,
                                isSender = isSender,
                                status = message.status,
                                onOutgoingSolidBubble = false,
                                onMediaOverlay = true
                            )
                        },
                        onSavedToMyStickers = {
                            Toast.makeText(context, "Ajouté à « Mes stickers »", Toast.LENGTH_SHORT).show()
                        }
                    )
                    ReactionsBadgeRow(
                        reactions = groupedReactions,
                        onToggleReaction = onToggleReaction
                    )
                }
            }

            "location" -> {
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = bubbleShape,
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.75.dp, palette.secondary.copy(alpha = 0.45f)),
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .widthIn(min = minOf(220.dp, bubbleMaxWidth), max = bubbleMaxWidth)
                            .clip(bubbleShape)
                            .clickable {
                                try {
                                    val coords = message.mediaUrl?.takeIf { it.contains(",") }
                                    val uri = if (coords != null) {
                                        Uri.parse("geo:$coords?q=$coords(${Uri.encode(message.content)})")
                                    } else {
                                        Uri.parse("geo:0,0?q=${Uri.encode(message.content)}")
                                    }
                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Aucune application de carte trouvée", Toast.LENGTH_SHORT).show()
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (message.replyToContent != null) {
                                InlineReplyQuote(
                                    replySender = message.replyToSender,
                                    replyContent = message.replyToContent,
                                    onOutgoingSolidBubble = false,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                    onClick = if (!message.replyToId.isNullOrBlank()) ({ message.replyToId?.let(onJumpToMessage) }) else null
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(palette.secondarySoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(AppleSvgIcons.Location, contentDescription = "Position", tint = palette.secondary, modifier = Modifier.size(20.dp))
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(text = "Position partagée", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.secondary)
                                    Text(text = message.content, fontSize = 13.sp, color = palette.textPrimary)
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false)
                            }
                        }
                    }
                    ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
                }
            }

            "contact" -> {
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = bubbleShape,
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.75.dp, palette.accent.copy(alpha = 0.45f)),
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .widthIn(min = minOf(220.dp, bubbleMaxWidth), max = bubbleMaxWidth)
                            .clip(bubbleShape)
                            .clickable {
                                val rawNumber = (message.mediaUrl ?: message.content).filter { it.isDigit() || it == '+' }
                                if (rawNumber.isNotBlank()) {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$rawNumber")))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Numéro : $rawNumber", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, "Aucun numéro détecté", Toast.LENGTH_SHORT).show()
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (message.replyToContent != null) {
                                InlineReplyQuote(
                                    replySender = message.replyToSender,
                                    replyContent = message.replyToContent,
                                    onOutgoingSolidBubble = false,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                    onClick = if (!message.replyToId.isNullOrBlank()) ({ message.replyToId?.let(onJumpToMessage) }) else null
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(palette.accentSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(AppleSvgIcons.Contact, contentDescription = "Contact", tint = palette.accent, modifier = Modifier.size(21.dp))
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(text = "Fiche Contact • Appeler", fontSize = 11.sp, color = palette.accent)
                                    Text(text = message.content, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false)
                            }
                        }
                    }
                    ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
                }
            }

            "document" -> {
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = bubbleShape,
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.75.dp, palette.accent.copy(alpha = 0.45f)),
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .widthIn(min = minOf(220.dp, bubbleMaxWidth), max = bubbleMaxWidth)
                            .clip(bubbleShape)
                            .clickable {
                                val docUrl = message.mediaUrl
                                if (!docUrl.isNullOrBlank()) {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(docUrl)))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "Impossible d'ouvrir ce fichier", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, "Lien du document indisponible", Toast.LENGTH_SHORT).show()
                                }
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (message.replyToContent != null) {
                                InlineReplyQuote(
                                    replySender = message.replyToSender,
                                    replyContent = message.replyToContent,
                                    onOutgoingSolidBubble = false,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                    onClick = if (!message.replyToId.isNullOrBlank()) ({ message.replyToId?.let(onJumpToMessage) }) else null
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(palette.accentSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(AppleSvgIcons.Document, contentDescription = "Document", tint = palette.accent, modifier = Modifier.size(21.dp))
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(text = "Document partagé • Ouvrir", fontSize = 11.sp, color = palette.textSecondary)
                                    Text(text = message.content, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false)
                            }
                        }
                    }
                    ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
                }
            }

            "poll" -> {
                val pollScope = rememberCoroutineScope()
                val pollContext = LocalContext.current
                val options = com.example.mikayala.util.ChatGames.base(message.mediaUrl).split("|").filter { it.isNotBlank() }
                    .ifEmpty { listOf("Oui", "Non") }
                val pollIsSender = repository.isMessageFromMe(message)
                val (senderVote, partnerVote) = com.example.mikayala.util.ChatGames.dilemmaChoices(message.mediaUrl)
                val myVote = if (pollIsSender) senderVote else partnerVote
                val otherVote = if (pollIsSender) partnerVote else senderVote
                val selectedOptionIndex: Int? = myVote.takeIf { it >= 0 }
                val vote: (Int) -> Unit = { idx ->
                    if (idx != myVote) pollScope.launch {
                        val ok = repository.playGameMove(
                            message.id,
                            com.example.mikayala.util.ChatGames.dilemmaChoose(message.mediaUrl, pollIsSender, idx),
                            "Sondage"
                        )
                        if (!ok) Toast.makeText(pollContext, "Vote non enregistré", Toast.LENGTH_SHORT).show()
                    }
                }

                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.75.dp, AccentGold.copy(alpha = 0.45f)),
                        shadowElevation = 1.dp,
                        modifier = Modifier.widthIn(min = minOf(240.dp, bubbleMaxWidth), max = bubbleMaxWidth)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Poll, contentDescription = null, tint = AccentGold, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Sondage de Couple", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AccentGold)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(text = message.content, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                            Spacer(modifier = Modifier.height(10.dp))

                            options.forEachIndexed { idx, opt ->
                                val isSelected = selectedOptionIndex == idx
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) AccentGold.copy(alpha = 0.18f) else palette.surfaceSunken,
                                    border = BorderStroke(if (isSelected) 1.dp else 0.5.dp, if (isSelected) AccentGold else palette.border),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                        .clickable { vote(idx) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { vote(idx) },
                                            colors = RadioButtonDefaults.colors(selectedColor = AccentGold),
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(text = opt, fontSize = 12.sp, color = palette.textPrimary, modifier = Modifier.weight(1f))
                                        if (otherVote == idx) {
                                            Text(text = "Partenaire ✓", fontSize = 11.sp, color = palette.textSecondary)
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false)
                            }
                        }
                    }
                    ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
                }
            }

            "event", "calendar" -> {
                CalendarEventMessageItem(
                    message = message,
                    isSender = isSender,
                    timeFormatted = timeFormatted,
                    groupedReactions = groupedReactions,
                    onToggleReaction = onToggleReaction
                )
            }

            "wheel", "roue" -> {
                WheelOfFortuneMessageItem(
                    message = message,
                    repository = repository,
                    isSender = isSender,
                    timeFormatted = timeFormatted,
                    groupedReactions = groupedReactions,
                    onToggleReaction = onToggleReaction
                )
            }

            "ai_image" -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(0.75.dp, palette.secondary.copy(alpha = 0.45f)),
                    modifier = Modifier.widthIn(min = minOf(220.dp, bubbleMaxWidth), max = bubbleMaxWidth)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Création Studio d'IA ✨", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.secondary)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = message.content, fontSize = 12.sp, color = palette.textPrimary)
                    }
                }
            }

            "scratch_card", "truth_or_dare", "rps", "whoofus", "connect4" -> {
                // Jeux à deux, synchronisés en direct (état dans media_url, voir util/ChatGames.kt)
                val gameScope = rememberCoroutineScope()
                val gameContext = LocalContext.current
                val gameTitle = when (message.type) {
                    "scratch_card" -> "Carte à gratter"
                    "truth_or_dare" -> "Action ou vérité"
                    "rps" -> "Pierre, feuille, ciseaux"
                    "whoofus" -> "Qui de nous deux ?"
                    else -> "Puissance 4"
                }
                fun save(newMedia: String) {
                    gameScope.launch {
                        if (!repository.playGameMove(message.id, newMedia, gameTitle)) {
                            android.widget.Toast.makeText(gameContext, "Non enregistré : vérifiez la connexion", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                when (message.type) {
                    "scratch_card" -> com.example.mikayala.ui.games.ScratchCardGame(message, isSender, ::save)
                    "truth_or_dare" -> com.example.mikayala.ui.games.TruthOrDareGame(message, isSender, ::save, onAnswer = onReply)
                    "rps" -> com.example.mikayala.ui.games.RockPaperScissorsGame(message, isSender, ::save) {
                        repository.sendMessage(content = "Pierre, feuille, ciseaux : revanche !", type = "rps", mediaUrl = "rps")
                    }
                    "whoofus" -> com.example.mikayala.ui.games.WhoOfUsGame(message, isSender, ::save) {
                        val next = com.example.mikayala.util.GameContent.whoOfUs.filter { it != message.content }.random()
                        repository.sendMessage(content = next, type = "whoofus", mediaUrl = "whoofus")
                    }
                    else -> com.example.mikayala.ui.games.Connect4Game(message, isSender, ::save) {
                        repository.sendMessage(content = "Puissance 4 : revanche !", type = "connect4", mediaUrl = com.example.mikayala.util.Connect4.EMPTY)
                    }
                }
                ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
            }

            "quiz" -> {
                val gameScope = rememberCoroutineScope()
                val gameContext = LocalContext.current
                fun save(newMedia: String, title: String) {
                    gameScope.launch {
                        if (!repository.playGameMove(message.id, newMedia, title)) {
                            android.widget.Toast.makeText(gameContext, "Non enregistré : vérifiez la connexion", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                val expected = com.example.mikayala.util.ChatGames.base(message.mediaUrl)
                val reply = com.example.mikayala.util.ChatGames.quizReply(message.mediaUrl)
                var draft by remember(message.id) { mutableStateOf("") }
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.5.dp, palette.borderStrong),
                        shadowElevation = 1.dp,
                        modifier = Modifier.widthIn(min = 220.dp, max = 300.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Psychology, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Quiz complicité", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accent)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(text = message.content, fontSize = 14.sp, color = palette.textPrimary)
                            Spacer(modifier = Modifier.height(8.dp))
                            when {
                                reply != null -> {
                                    Text("Réponse de ${if (isSender) "votre partenaire" else "vous"} : $reply", fontSize = 13.sp, color = palette.textPrimary, fontWeight = FontWeight.Medium)
                                    if (expected.isNotBlank()) Text("Réponse attendue : $expected", fontSize = 12.sp, color = palette.textSecondary, modifier = Modifier.padding(top = 4.dp))
                                }
                                isSender -> Text("En attente de la réponse de votre partenaire…", fontSize = 12.sp, color = palette.textSecondary)
                                else -> {
                                    OutlinedTextField(
                                        value = draft,
                                        onValueChange = { draft = it.take(200).replace("§", "") },
                                        placeholder = { Text("Votre réponse", fontSize = 13.sp) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    TextButton(enabled = draft.isNotBlank(), onClick = { save(com.example.mikayala.util.ChatGames.with(message.mediaUrl, draft.trim()), "Quiz complicité") }) {
                                        Text("Répondre", color = palette.accent)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false)
                            }
                        }
                    }
                    ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
                }
            }

            "tictactoe" -> {
                val gameScope = rememberCoroutineScope()
                val gameContext = LocalContext.current
                val state = com.example.mikayala.util.TicTacToe.normalize(message.mediaUrl)
                val mySymbol = if (isSender) 'X' else 'O'
                val result = com.example.mikayala.util.TicTacToe.result(state)
                val myTurn = result == null && com.example.mikayala.util.TicTacToe.nextSymbol(state) == mySymbol
                var sending by remember(message.id) { mutableStateOf(false) }
                val status = when (result) {
                    'D' -> "Match nul"
                    mySymbol -> "Vous avez gagné 🎉"
                    null -> if (myTurn) "À vous de jouer (${if (mySymbol == 'X') "❌" else "⭕"})" else "Au tour de votre partenaire"
                    else -> "Votre partenaire a gagné"
                }

                com.example.mikayala.ui.games.CelebrateOnFinish(message.id, result == mySymbol)
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(if (myTurn) 1.5.dp else 0.5.dp, if (myTurn) palette.accent else palette.borderStrong),
                        shadowElevation = 1.dp,
                        modifier = Modifier.width(240.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Grid3x3, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Morpion", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                            }
                            Text(text = status, fontSize = 12.sp, color = if (myTurn) palette.accent else palette.textSecondary, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (row in 0..2) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        for (col in 0..2) {
                                            val idx = row * 3 + col
                                            val cell = state[idx]
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = palette.surfaceSunken,
                                                border = BorderStroke(0.5.dp, palette.border),
                                                modifier = Modifier
                                                    .size(56.dp)
                                                    .clickable(enabled = myTurn && cell == '-' && !sending) {
                                                        val next = com.example.mikayala.util.TicTacToe.play(state, idx, mySymbol) ?: return@clickable
                                                        sending = true
                                                        gameScope.launch {
                                                            val ok = repository.playGameMove(message.id, next, "Morpion")
                                                            sending = false
                                                            if (!ok) android.widget.Toast.makeText(gameContext, "Coup non enregistré : vérifiez la connexion", android.widget.Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                            ) {
                                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = when (cell) { 'X' -> "❌"; 'O' -> "⭕"; else -> "" },
                                                        fontSize = 22.sp,
                                                        modifier = Modifier.popWhenShown("${message.id}-$idx", cell != '-')
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (result != null) {
                                TextButton(onClick = {
                                    repository.sendMessage(content = "Revanche au morpion ! ⭕❌", type = "tictactoe", mediaUrl = com.example.mikayala.util.TicTacToe.EMPTY)
                                }) { Text("Rejouer", color = palette.accent) }
                            }
                        }
                    }
                    ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
                }
            }

            "dilemma" -> {
                val gameScope = rememberCoroutineScope()
                val gameContext = LocalContext.current
                fun save(newMedia: String, title: String) {
                    gameScope.launch {
                        if (!repository.playGameMove(message.id, newMedia, title)) {
                            android.widget.Toast.makeText(gameContext, "Non enregistré : vérifiez la connexion", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                val parts = com.example.mikayala.util.ChatGames.base(message.mediaUrl).split("|").filter { it.isNotBlank() }.ifEmpty { listOf("Option A", "Option B") }
                val (senderChoice, partnerChoice) = com.example.mikayala.util.ChatGames.dilemmaChoices(message.mediaUrl)
                val mine = if (isSender) senderChoice else partnerChoice
                val theirs = if (isSender) partnerChoice else senderChoice
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.5.dp, palette.borderStrong),
                        shadowElevation = 1.dp,
                        modifier = Modifier.widthIn(min = 220.dp, max = 300.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Balance, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Tu préfères ?", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.secondary)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            parts.forEachIndexed { idx, part ->
                                val isChosen = mine == idx
                                val partnerHere = mine >= 0 && theirs == idx
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isChosen) palette.secondarySoft else palette.surfaceSunken,
                                    border = BorderStroke(if (isChosen) 1.dp else 0.5.dp, if (isChosen) palette.secondary else palette.border),
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                        .clickable(enabled = mine < 0) { save(com.example.mikayala.util.ChatGames.dilemmaChoose(message.mediaUrl, isSender, idx), "Tu préfères") }
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(text = part, fontSize = 13.sp, fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Normal, color = palette.textPrimary, modifier = Modifier.weight(1f))
                                        if (isChosen) Text("vous", fontSize = 11.sp, color = palette.secondary)
                                        if (partnerHere) Text(" · partenaire", fontSize = 11.sp, color = palette.textSecondary)
                                    }
                                }
                            }
                            Text(
                                text = when {
                                    mine < 0 -> "Choisissez votre réponse"
                                    theirs < 0 -> "En attente de votre partenaire…"
                                    mine == theirs -> "Mêmes goûts 💞"
                                    else -> "Vous n'êtes pas d'accord 😄"
                                },
                                fontSize = 12.sp, color = palette.textSecondary, modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                    ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
                }
            }

            "coupon" -> {
                val gameScope = rememberCoroutineScope()
                val gameContext = LocalContext.current
                fun save(newMedia: String, title: String) {
                    gameScope.launch {
                        if (!repository.playGameMove(message.id, newMedia, title)) {
                            android.widget.Toast.makeText(gameContext, "Non enregistré : vérifiez la connexion", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                val used = com.example.mikayala.util.ChatGames.isDone(message.mediaUrl)
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.5.dp, palette.accent.copy(alpha = 0.45f)),
                        shadowElevation = 1.dp,
                        modifier = Modifier.widthIn(min = 220.dp, max = 300.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = "🎟️ Bon d'amour", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.accent)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(text = message.content, fontSize = 13.sp, color = palette.textPrimary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Spacer(modifier = Modifier.height(8.dp))
                            when {
                                used -> Text("Bon utilisé ✅", fontSize = 12.sp, color = palette.secondary, fontWeight = FontWeight.Medium)
                                isSender -> Text("Pas encore utilisé", fontSize = 12.sp, color = palette.textSecondary)
                                else -> Button(
                                    onClick = { save(com.example.mikayala.util.ChatGames.with(message.mediaUrl, "1"), "Bon d'amour") },
                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(text = "Utiliser ce bon", fontSize = 13.sp, color = Color.White) }
                            }
                        }
                    }
                    ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
                }
            }

            else -> {
                // Bulle Texte WhatsApp avec citation & horodatage/accusés intégrés à l'intérieur
                val linkColor = if (isOutgoingSolidBubble) Color(0xFFBDF7DF) else palette.secondary
                val searchBg = palette.secondary.copy(alpha = 0.35f)
                val richText = remember(message.content, searchHighlightQuery, linkColor, searchBg) {
                    val content = message.content
                    val urlRanges = ChatTextHelpers.findUrlRanges(content)
                    val searchRanges = ChatTextHelpers.findSearchRanges(content, searchHighlightQuery)
                    buildAnnotatedString {
                        appendWithAppleEmoji(content)
                        urlRanges.forEach { range ->
                            val rawUrl = content.substring(range.first, range.last + 1)
                            addLink(
                                url = LinkAnnotation.Url(
                                    url = ChatTextHelpers.normalizeUrl(rawUrl),
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = linkColor,
                                            textDecoration = TextDecoration.Underline,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                ),
                                start = range.first,
                                end = range.last + 1
                            )
                        }
                        searchRanges.forEach { range ->
                            addStyle(
                                style = SpanStyle(
                                    background = searchBg,
                                    fontWeight = FontWeight.Bold
                                ),
                                start = range.first,
                                end = range.last + 1
                            )
                        }
                    }
                }
                val richInline = rememberAppleInline(message.content)
                // 1 à 3 émojis seuls (sans citation) : affichés en grand sans bulle (comme WhatsApp)
                val bigEmojiCount = remember(message.content, message.replyToContent) {
                    if (message.replyToContent != null) 0 else ChatTextHelpers.emojiOnlyCount(message.content)
                }
                Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
                    if (bigEmojiCount in 1..3 && searchHighlightQuery.isBlank()) {
                        val isSingleRedHeart = message.content.trim() == "❤️"
                        val animationsEnabled = remember {
                            try {
                                android.provider.Settings.Global.getFloat(
                                    context.contentResolver,
                                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                                    1f
                                ) > 0f
                            } catch (_: Throwable) { true }
                        }
                        val heartBeatScale = if (isSingleRedHeart && animationsEnabled) {
                            val inf = rememberInfiniteTransition(label = "single_heart_beat")
                            val s by inf.animateFloat(
                                initialValue = 1f,
                                targetValue = 1.09f,
                                animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                                label = "single_heart_scale"
                            )
                            s
                        } else 1f
                        val bigEmojis = remember(message.content) {
                            ChatTextHelpers.splitEmojiGraphemes(message.content)
                        }
                        val bigSize = when (bigEmojiCount) { 1 -> 56.dp; 2 -> 46.dp; else -> 38.dp }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .graphicsLayer {
                                    scaleX = heartBeatScale
                                    scaleY = heartBeatScale
                                }
                        ) {
                            bigEmojis.forEach { glyph ->
                                EmojiGlyph(emoji = glyph, size = bigSize)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.surfaceElevated.copy(alpha = 0.88f),
                            border = BorderStroke(0.5.dp, palette.border)
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                                BubbleMetaRow(
                                    timeFormatted = timeFormatted,
                                    isStarred = message.isStarred,
                                    isEdited = message.editedAt != null,
                                    isSender = isSender,
                                    status = message.status,
                                    onOutgoingSolidBubble = false
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = bubbleShape,
                            color = if (resolvedBubble.brush != null) Color.Transparent else resolvedBubble.background,
                            border = if (resolvedBubble.outlined) BorderStroke(0.6.dp, palette.borderStrong) else if (!palette.isDark && !isSender) BorderStroke(0.5.dp, palette.border) else null,
                            shadowElevation = 1.dp,
                            modifier = Modifier.widthIn(min = minOf(88.dp, bubbleMaxWidth), max = bubbleMaxWidth)
                        ) {
                            Column(
                                modifier = Modifier
                                    .then(if (resolvedBubble.brush != null) Modifier.background(resolvedBubble.brush) else Modifier)
                                    .padding(
                                        start = 12.dp,
                                        end = 11.dp,
                                        top = 8.dp,
                                        bottom = 6.dp
                                    )
                            ) {
                                if (message.replyToContent != null) {
                                    InlineReplyQuote(
                                        replySender = message.replyToSender,
                                        replyContent = message.replyToContent,
                                        onOutgoingSolidBubble = isOutgoingSolidBubble,
                                        modifier = Modifier.padding(bottom = 6.dp),
                                        onClick = if (!message.replyToId.isNullOrBlank()) ({ message.replyToId?.let(onJumpToMessage) }) else null
                                    )
                                }
                                Text(
                                    text = richText,
                                    inlineContent = richInline,
                                    fontSize = 14.5.sp,
                                    color = resolvedBubble.text,
                                    lineHeight = 20.sp
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    BubbleMetaRow(
                                        timeFormatted = timeFormatted,
                                        isStarred = message.isStarred,
                                        isEdited = message.editedAt != null,
                                        isSender = isSender,
                                        status = message.status,
                                        onOutgoingSolidBubble = isOutgoingSolidBubble
                                    )
                                }
                            }
                        }
                    }

                    ReactionsBadgeRow(
                        reactions = groupedReactions,
                        onToggleReaction = onToggleReaction
                    )
                }
            }
        }
    }

    // Custom Emoji Picker Dialog
    if (showCustomEmojiDialog) {
        Dialog(onDismissRequest = { showCustomEmojiDialog = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = palette.modal,
                border = BorderStroke(0.5.dp, palette.borderStrong),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
                    .heightIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp, start = 16.dp, end = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Réagir avec un émoji",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                    }
                    EmojiPicker(
                        onEmojiSelected = { emoji ->
                            onToggleReaction(emoji)
                            showCustomEmojiDialog = false
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
}
}

@Composable
private fun InlineReplyQuote(
    replySender: String?,
    replyContent: String,
    onOutgoingSolidBubble: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val c = MikayalaColors
    val bgColor = if (onOutgoingSolidBubble) Color.Black.copy(alpha = 0.22f) else c.surfaceSunken.copy(alpha = 0.85f)
    val barColor = if (onOutgoingSolidBubble) Color(0xFF6EE7B7) else c.secondary
    val titleColor = if (onOutgoingSolidBubble) Color(0xFF86EFAC) else c.secondary
    val textColor = if (onOutgoingSolidBubble) Color.White.copy(alpha = 0.88f) else c.textSecondary

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(barColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = replySender ?: "Citation",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1
                )
                val replyRich = remember(replyContent) { buildAnnotatedString { appendWithAppleEmoji(replyContent) } }
                val replyInline = rememberAppleInline(replyContent)
                Text(
                    text = replyRich,
                    inlineContent = replyInline,
                    fontSize = 12.sp,
                    color = textColor,
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
private fun BubbleMetaRow(
    timeFormatted: String,
    isStarred: Boolean,
    isEdited: Boolean,
    isSender: Boolean,
    status: String,
    onOutgoingSolidBubble: Boolean,
    onMediaOverlay: Boolean = false
) {
    val c = MikayalaColors
    val textColor = when {
        onMediaOverlay -> Color.White.copy(alpha = 0.92f)
        onOutgoingSolidBubble -> Color.White.copy(alpha = 0.78f)
        else -> c.textMuted
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (isStarred) {
            Icon(
                AppleSvgIcons.Star,
                contentDescription = "Favori",
                tint = AccentGold,
                modifier = Modifier.size(10.dp)
            )
        }
        if (isEdited) {
            Text(text = "modifié", fontSize = 11.sp, color = textColor)
        }
        Text(
            text = timeFormatted,
            fontSize = 11.sp,
            color = textColor
        )
        if (isSender) {
            MessageStatusIndicator(
                status = status,
                onOutgoingBubble = onOutgoingSolidBubble,
                onMediaOverlay = onMediaOverlay
            )
        }
    }
}

@Composable
private fun ViewOnceBubble(
    isVideo: Boolean,
    isSender: Boolean,
    isViewed: Boolean,
    isStarred: Boolean,
    status: String,
    timeFormatted: String,
    onClick: () -> Unit
) {
    val c = MikayalaColors
    val canOpen = !isSender && !isViewed
    val label = when {
        isViewed -> "Ouverte"
        isSender && isVideo -> "Vidéo à vue unique"
        isSender -> "Photo à vue unique"
        isVideo -> "Vidéo"
        else -> "Photo"
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isViewed) c.surfaceSunken else c.surfaceElevated,
        border = BorderStroke(1.dp, if (isViewed) c.border else c.accent),
        shadowElevation = 1.dp,
        modifier = Modifier
            .widthIn(min = 190.dp, max = 250.dp)
            .clickable(enabled = canOpen) { onClick() }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isViewed) c.surfaceElevated else c.accentSoft)
                        .border(1.2.dp, if (isViewed) c.textMuted else c.accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "1",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isViewed) c.textMuted else c.accent
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = if (isViewed) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (isViewed) c.textMuted else c.textPrimary
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                BubbleMetaRow(timeFormatted, isStarred, false, isSender, status, false)
            }
        }
    }
}

@Composable
fun ImageMessageItem(
    message: MessageEntity,
    isSender: Boolean,
    timeFormatted: String,
    groupedReactions: List<GroupedReaction> = emptyList(),
    onToggleReaction: (String) -> Unit = {},
    onOpenViewer: () -> Unit = {},
    onRetryMedia: () -> Unit,
    onViewOnceOpened: () -> Unit
) {
    val context = LocalContext.current
    val c = MikayalaColors
    var showViewOnceDialog by remember { mutableStateOf(false) }
    var loadState by remember(message.mediaUrl) { mutableStateOf("INIT") }

    val hasCaption = message.content.isNotBlank() &&
        message.content != "Photo partagée 🖼️" &&
        message.content != "Photo éphémère 📸" &&
        message.content != "Photo instantanée 📸"

    Column(
        horizontalAlignment = if (isSender) Alignment.End else Alignment.Start,
        modifier = Modifier.widthIn(max = 264.dp)
    ) {
        if (message.isViewOnce) {
            ViewOnceBubble(
                isVideo = false,
                isSender = isSender,
                isViewed = message.isViewed,
                isStarred = message.isStarred,
                status = message.status,
                timeFormatted = timeFormatted,
                onClick = {
                    if (!isSender && !message.isViewed) {
                        if (message.mediaUrl.isNullOrBlank() && !message.storagePath.isNullOrBlank()) {
                            onRetryMedia()
                        }
                        showViewOnceDialog = true
                    }
                }
            )
        } else {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = c.surfaceElevated,
                border = BorderStroke(0.5.dp, c.borderStrong),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .width(248.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        if (message.status == "failed") {
                            onRetryMedia()
                        } else if (!message.mediaUrl.isNullOrEmpty()) {
                            onOpenViewer()
                        } else if (!message.storagePath.isNullOrEmpty()) {
                            onRetryMedia()
                        }
                    }
            ) {
                var imageAspectRatio by remember(message.id) { mutableFloatStateOf(4f / 3f) }
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(imageAspectRatio)
                            .padding(3.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(c.surfaceSunken),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!message.mediaUrl.isNullOrEmpty()) {
                            coil.compose.AsyncImage(
                                model = com.example.mikayala.util.mediaRequest(context, message.mediaUrl, message.storagePath),
                                contentDescription = "Photo partagée",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                onLoading = { loadState = "LOADING" },
                                onSuccess = { st ->
                                    loadState = "SUCCESS"
                                    val s = st.painter.intrinsicSize
                                    if (s.width > 0f && s.height > 0f) {
                                        imageAspectRatio = (s.width / s.height).coerceIn(0.75f, 16f / 9f)
                                    }
                                },
                                onError = { loadState = "ERROR" },
                                modifier = Modifier.fillMaxSize()
                            )
                            if (message.status == "pending" || loadState == "LOADING") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.35f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            } else if (message.status == "failed" || loadState == "ERROR") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(c.surfaceElevated.copy(alpha = 0.90f))
                                        .padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.BrokenImage,
                                        contentDescription = "Erreur",
                                        tint = c.danger,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = if (message.status == "failed") "Échec d’envoi" else "Erreur de chargement",
                                        fontSize = 11.sp,
                                        color = c.textSecondary
                                    )
                                    TextButton(
                                        onClick = onRetryMedia,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(text = "Réessayer", fontSize = 12.sp, color = c.secondary)
                                    }
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    color = c.secondary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Chargement de la photo…",
                                    fontSize = 11.sp,
                                    color = c.textSecondary
                                )
                                if (!message.storagePath.isNullOrEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    TextButton(
                                        onClick = onRetryMedia,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(text = "Rafraîchir", fontSize = 11.sp, color = c.secondary)
                                    }
                                }
                            }
                        }

                        if (!hasCaption) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Black.copy(alpha = 0.56f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                                    BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false, onMediaOverlay = true)
                                }
                            }
                        }
                    }

                    if (hasCaption) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = message.content,
                                fontSize = 13.5.sp,
                                color = c.textPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false)
                            }
                        }
                    }
                }
            }
        }

        ReactionsBadgeRow(
            reactions = groupedReactions,
            onToggleReaction = onToggleReaction
        )
    }

    if (showViewOnceDialog) {
        com.example.mikayala.ui.chat.ViewOnceDialog(
            url = message.mediaUrl,
            isVideo = false,
            onRetryFetch = onRetryMedia,
            onConsumedAndClosed = {
                showViewOnceDialog = false
                onViewOnceOpened()
            },
            onDismissWithoutConsuming = { showViewOnceDialog = false }
        )
    }
}

@Composable
fun VideoMessageItem(
    message: MessageEntity,
    isSender: Boolean,
    timeFormatted: String,
    thumbnailUrl: String? = null,
    onRequestThumbnail: () -> Unit = {},
    groupedReactions: List<GroupedReaction> = emptyList(),
    onToggleReaction: (String) -> Unit = {},
    onOpenViewer: () -> Unit = {},
    onRetryMedia: () -> Unit,
    onViewOnceOpened: () -> Unit = {}
) {
    val context = LocalContext.current
    val c = MikayalaColors
    var showViewOnceDialog by remember { mutableStateOf(false) }
    val hasCaption = message.content.isNotBlank() &&
        message.content != "Vidéo partagée 🎬" &&
        message.content != "Vidéo éphémère 🎬"

    LaunchedEffect(message.id, message.isViewOnce) {
        if (!message.isViewOnce) onRequestThumbnail()
    }

    Column(
        horizontalAlignment = if (isSender) Alignment.End else Alignment.Start,
        modifier = Modifier.widthIn(max = 264.dp)
    ) {
        if (message.isViewOnce) {
            ViewOnceBubble(
                isVideo = true,
                isSender = isSender,
                isViewed = message.isViewed,
                isStarred = message.isStarred,
                status = message.status,
                timeFormatted = timeFormatted,
                onClick = {
                    if (!isSender && !message.isViewed) {
                        if (message.mediaUrl.isNullOrBlank() && !message.storagePath.isNullOrBlank()) {
                            onRetryMedia()
                        }
                        showViewOnceDialog = true
                    }
                }
            )
        } else {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = c.surfaceElevated,
                border = BorderStroke(0.5.dp, c.borderStrong),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .width(248.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        if (message.status == "failed") {
                            onRetryMedia()
                        } else if (!message.mediaUrl.isNullOrEmpty()) {
                            onOpenViewer()
                        } else if (!message.storagePath.isNullOrEmpty()) {
                            onRetryMedia()
                        }
                    }
            ) {
                var videoAspectRatio by remember(message.id) { mutableFloatStateOf(4f / 3f) }
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(videoAspectRatio)
                            .padding(3.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(c.surfaceSunken),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!thumbnailUrl.isNullOrBlank()) {
                            val thumbKey = if (message.coupleId.isNotBlank()) {
                                com.example.mikayala.util.ImageDecode.videoThumbnailPath(message.coupleId, message.id)
                            } else null
                            coil.compose.AsyncImage(
                                model = com.example.mikayala.util.mediaRequest(context, thumbnailUrl, thumbKey),
                                contentDescription = "Aperçu vidéo",
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                onSuccess = { st ->
                                    val s = st.painter.intrinsicSize
                                    if (s.width > 0f && s.height > 0f) {
                                        videoAspectRatio = (s.width / s.height).coerceIn(0.75f, 16f / 9f)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        when {
                            message.status == "pending" -> {
                                Box(
                                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            message.status == "failed" -> {
                                Column(
                                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.56f)),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Réessayer", tint = Color.White, modifier = Modifier.size(26.dp))
                                    TextButton(onClick = onRetryMedia) {
                                        Text("Réessayer", fontSize = 12.sp, color = Color.White)
                                    }
                                }
                            }
                            !message.mediaUrl.isNullOrEmpty() -> {
                                Surface(
                                    shape = CircleShape,
                                    color = c.secondary.copy(alpha = 0.92f),
                                    shadowElevation = 6.dp,
                                    modifier = Modifier.size(52.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Lire vidéo",
                                            tint = Color.White,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.Black.copy(alpha = 0.6f),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Videocam,
                                            contentDescription = null,
                                            tint = c.secondary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (message.duration > 0) {
                                                "%d:%02d".format(message.duration / 60, message.duration % 60)
                                            } else {
                                                "VIDÉO"
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                            else -> {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = c.secondary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text("Préparation de la vidéo…", fontSize = 11.sp, color = c.textSecondary)
                                    if (!message.storagePath.isNullOrEmpty()) {
                                        TextButton(
                                            onClick = onRetryMedia,
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text("Rafraîchir", fontSize = 11.sp, color = c.secondary)
                                        }
                                    }
                                }
                            }
                        }

                        if (!hasCaption) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Black.copy(alpha = 0.56f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                                    BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false, onMediaOverlay = true)
                                }
                            }
                        }
                    }

                    if (hasCaption) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = message.content,
                                fontSize = 13.5.sp,
                                color = c.textPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                BubbleMetaRow(timeFormatted, message.isStarred, false, isSender, message.status, false)
                            }
                        }
                    }
                }
            }
        }

        ReactionsBadgeRow(
            reactions = groupedReactions,
            onToggleReaction = onToggleReaction
        )
    }

    if (showViewOnceDialog) {
        com.example.mikayala.ui.chat.ViewOnceDialog(
            url = message.mediaUrl,
            isVideo = true,
            onRetryFetch = onRetryMedia,
            onConsumedAndClosed = {
                showViewOnceDialog = false
                onViewOnceOpened()
            },
            onDismissWithoutConsuming = { showViewOnceDialog = false }
        )
    }
}

/**
 * Automatically capitalizes the first letter of a message or sentence.
 */
internal fun autoCapitalizeMessageInput(input: String, previousText: String): String {
    if (input.isEmpty()) return input

    // Ensure the very first non-whitespace character of the message is capitalized
    val firstCharIdx = input.indexOfFirst { !it.isWhitespace() }
    val base = if (firstCharIdx != -1 && input[firstCharIdx].isLowerCase()) {
        val chars = input.toCharArray()
        chars[firstCharIdx] = chars[firstCharIdx].titlecaseChar()
        String(chars)
    } else {
        input
    }

    // If typing a new character right after a sentence boundary (. ! ? or newline) + whitespace, capitalize it
    if (base.length == previousText.length + 1 && base.last().isLowerCase()) {
        val prefix = base.dropLast(1)
        val trimmedPrefix = prefix.trimEnd()
        if (trimmedPrefix.isNotEmpty() && (trimmedPrefix.endsWith('.') || trimmedPrefix.endsWith('!') || trimmedPrefix.endsWith('?') || prefix.endsWith('\n'))) {
            return prefix + base.last().titlecaseChar()
        }
    }

    return base
}

@Composable
fun ChatBottomArea(
    panelOpen: Boolean,
    searching: Boolean,
    savedKeyboardPx: Int,
    maxContainerHeightPx: Int,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    hasExternalBottomBar: Boolean,
    onKeyboardHeight: (Int) -> Unit,
    panel: @Composable (isExpanded: Boolean, onToggleExpand: () -> Unit, dragHandleModifier: Modifier) -> Unit
) {
    val d = LocalDensity.current
    val ime = WindowInsets.ime.getBottom(d)
    val nav = WindowInsets.navigationBars.getBottom(d)
    val minKeyboard = with(d) { 180.dp.roundToPx() }
    LaunchedEffect(ime) {
        delay(250)
        if (ime > minKeyboard) onKeyboardHeight(ime)
    }
    val defaultCollapsedPx = with(d) { 330.dp.roundToPx() }
    val rawCollapsedPx = if (savedKeyboardPx > defaultCollapsedPx) savedKeyboardPx else defaultCollapsedPx
    // Garde la barre de saisie + le bouton émojis toujours visibles sur les petits écrans Android 8
    val maxSafePanelPx = if (maxContainerHeightPx > 0) {
        (maxContainerHeightPx - with(d) { 128.dp.roundToPx() }).coerceAtLeast(with(d) { 220.dp.roundToPx() })
    } else Int.MAX_VALUE
    val collapsedPx = if (maxContainerHeightPx > 0) {
        minOf(rawCollapsedPx, (maxContainerHeightPx * 0.56f).toInt().coerceAtLeast(with(d) { 220.dp.roundToPx() }), maxSafePanelPx)
    } else rawCollapsedPx
    val fallbackExpandedPx = with(d) { 540.dp.roundToPx() }
    val expandedPx = if (maxContainerHeightPx > 0) {
        minOf((maxContainerHeightPx * 0.72f).toInt(), maxSafePanelPx).coerceAtLeast(collapsedPx)
    } else {
        maxOf(collapsedPx, fallbackExpandedPx)
    }
    var dragging by remember { mutableStateOf(false) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val basePanelPx = if (expanded) expandedPx else collapsedPx
    val rawTargetPx = (basePanelPx - dragOffsetPx).toInt().coerceIn(collapsedPx, expandedPx)
    val animatedPanelPx by animateIntAsState(
        targetValue = rawTargetPx,
        animationSpec = if (dragging) snap() else tween(200, easing = FastOutSlowInEasing),
        label = "emoji_panel_height"
    )
    val dragHandleModifier = Modifier.pointerInput(collapsedPx, expandedPx, expanded) {
        detectVerticalDragGestures(
            onDragStart = { dragging = true },
            onDragCancel = {
                dragging = false
                dragOffsetPx = 0f
            },
            onDragEnd = {
                val threshold = (expandedPx - collapsedPx) * 0.25f
                if (threshold > 0f) {
                    val shouldExpand = when {
                        !expanded && -dragOffsetPx > threshold -> true
                        expanded && dragOffsetPx > threshold -> false
                        else -> expanded
                    }
                    onExpandedChange(shouldExpand)
                }
                dragging = false
                dragOffsetPx = 0f
            },
            onVerticalDrag = { _, dragAmount ->
                dragOffsetPx += dragAmount
            }
        )
    }
    val total = when {
        panelOpen && searching && ime > nav -> {
            val wanted = ime + with(d) { 260.dp.roundToPx() }
            if (maxContainerHeightPx > 0) minOf(wanted, (maxContainerHeightPx * 0.85f).toInt()) else wanted
        }
        panelOpen -> maxOf(ime, animatedPanelPx)
        hasExternalBottomBar && ime <= nav -> 0
        else -> maxOf(ime, nav)
    }
    Box(Modifier.fillMaxWidth().height(with(d) { total.toDp() })) {
        if (panelOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(bottom = with(d) { (if (searching) maxOf(ime, nav) else nav).toDp() })
            ) {
                panel(expanded, { onExpandedChange(!expanded) }, dragHandleModifier)
            }
        }
    }
}

@Composable
fun WheelOfFortuneMessageItem(
    message: MessageEntity,
    repository: MikayalaRepository,
    isSender: Boolean,
    timeFormatted: String,
    groupedReactions: List<GroupedReaction> = emptyList(),
    onToggleReaction: (String) -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val baseMedia = remember(message.mediaUrl) {
        ChatGames.base(message.mediaUrl)
    }
    val items = remember(baseMedia) {
        val parsed = baseMedia.split("|").map { it.trim() }.filter { it.isNotBlank() }
        if (parsed.isNotEmpty()) parsed else listOf("Massage 💆", "Dîner 🍷", "Film 🎬", "Cuisiner 🍳", "Baiser 💋", "Vérité 🤫")
    }

    val syncedResultIndex = remember(message.mediaUrl) {
        ChatGames.wheelResult(message.mediaUrl)
    }
    val spinCount = remember(message.mediaUrl) { ChatGames.wheelSpinCount(message.mediaUrl) }
    val wheelContext = LocalContext.current

    val wheelColors = remember {
        listOf(
            Color(0xFF7B3FF2), Color(0xFF10B981), Color(0xFFF59E0B),
            Color(0xFF9C27B0), Color(0xFF00C853), Color(0xFFEC4899)
        )
    }

    val rotation = remember {
        androidx.compose.animation.core.Animatable(
            if (syncedResultIndex != null && syncedResultIndex in items.indices)
                ChatGames.wheelAngleFor(syncedResultIndex, items.size) else 0f
        )
    }
    var lastShownSpin by remember { mutableIntStateOf(spinCount) }
    var isSpinning by remember { mutableStateOf(false) }
    var requestPending by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(spinCount, syncedResultIndex) {
        val idx = syncedResultIndex
        if (spinCount > lastShownSpin && idx != null && idx in items.indices) {
            lastShownSpin = spinCount
            isSpinning = true
            val current = rotation.value
            val target = ChatGames.wheelAngleFor(idx, items.size)
            val delta = ((target - current % 360f) % 360f + 360f) % 360f
            rotation.animateTo(
                current + 5 * 360f + delta,
                androidx.compose.animation.core.tween(durationMillis = 3200, easing = FastOutSlowInEasing)
            )
            isSpinning = false
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            com.example.mikayala.ui.effects.LoveEffects.burst(com.example.mikayala.ui.effects.LoveEffects.Theme.CELEBRATION, count = 14)
        } else if (spinCount < lastShownSpin) {
            lastShownSpin = spinCount
        }
    }

    val currentResultLabel = remember(syncedResultIndex, items) {
        if (syncedResultIndex != null && syncedResultIndex in items.indices) {
            items[syncedResultIndex]
        } else null
    }

    val c = MikayalaColors

    Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = c.surfaceElevated,
            border = BorderStroke(0.5.dp, Brush.linearGradient(listOf(c.accent, c.secondary))),
            modifier = Modifier.widthIn(min = 250.dp, max = 310.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Casino, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Roue de la Fortune",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.accent
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))

                val wheelDensity = androidx.compose.ui.platform.LocalDensity.current
                val wheelTextPaint = remember(wheelDensity) {
                    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textAlign = android.graphics.Paint.Align.CENTER
                        textSize = with(wheelDensity) { 11.sp.toPx() }
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                    }
                }

                Box(
                    modifier = Modifier.size(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rotation.value }
                    ) {
                        val sweepAngle = 360f / items.size
                        items.forEachIndexed { index, label ->
                            drawArc(
                                color = wheelColors[index % wheelColors.size],
                                startAngle = index * sweepAngle - 90f,
                                sweepAngle = sweepAngle,
                                useCenter = true
                            )
                            val middle = index * sweepAngle - 90f + sweepAngle / 2f
                            val radius = size.minDimension / 2f
                            rotate(index * sweepAngle - 90f) {
                                drawLine(Color.White.copy(alpha = 0.6f), center, Offset(center.x + radius, center.y), strokeWidth = 1.dp.toPx())
                            }
                            rotate(middle) {
                                drawContext.canvas.nativeCanvas.drawText(
                                    if (label.length > 11) label.take(10).trimEnd { it.isHighSurrogate() } + "…" else label,
                                    center.x + radius * 0.63f,
                                    center.y + wheelTextPaint.textSize / 3f,
                                    wheelTextPaint
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = c.modal,
                        border = BorderStroke(2.dp, Color.White),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = "💖", fontSize = 18.sp)
                        }
                    }

                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        tint = c.textPrimary,
                        modifier = Modifier
                            .size(32.dp)
                            .align(Alignment.TopCenter)
                            .offset(y = (-10).dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (currentResultLabel != null && !isSpinning) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = c.secondarySoft,
                        border = BorderStroke(0.5.dp, c.secondary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Résultat : $currentResultLabel",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                val hasAlreadySpun = syncedResultIndex != null
                Button(
                    onClick = {
                        if (!isSpinning && !requestPending) {
                            requestPending = true
                            val idx = items.indices.random()
                            coroutineScope.launch {
                                val ok = repository.playGameMove(message.id, ChatGames.wheelSpin(message.mediaUrl, idx), "Roue de la Fortune")
                                requestPending = false
                                if (!ok) Toast.makeText(wheelContext, "Tour non enregistré : vérifiez la connexion", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = !isSpinning && !requestPending,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = when {
                            isSpinning || requestPending -> "La roue tourne…"
                            hasAlreadySpun -> "Rejouer"
                            else -> "Tourner la roue"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
        ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
    }
}

@Composable
fun CalendarEventMessageItem(
    message: MessageEntity,
    isSender: Boolean,
    timeFormatted: String,
    groupedReactions: List<GroupedReaction> = emptyList(),
    onToggleReaction: (String) -> Unit = {}
) {
    var isConfirmed by remember(message.id) { mutableStateOf(false) }
    val c = MikayalaColors

    Column(horizontalAlignment = if (isSender) Alignment.End else Alignment.Start) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = c.surfaceElevated,
            border = BorderStroke(0.5.dp, c.accent.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(min = 240.dp, max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = c.accentSoft,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = AppleSvgIcons.Calendar,
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Événement de Couple",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.accent
                        )
                        Text(
                            text = message.content,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.textPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = { isConfirmed = !isConfirmed },
                    colors = ButtonDefaults.buttonColors(containerColor = if (isConfirmed) c.secondary else c.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = if (isConfirmed) AppleSvgIcons.Check else AppleSvgIcons.Plus,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isConfirmed) "Confirmé dans la conversation" else "Confirmer le rendez-vous",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
        ReactionsBadgeRow(reactions = groupedReactions, onToggleReaction = onToggleReaction)
    }
}

/** Bulle « appel » centrée dans la conversation (appel manqué, refusé, terminé), comme WhatsApp. */
@Composable
private fun CallEventRow(content: String, isMine: Boolean, timeFormatted: String, modifier: Modifier = Modifier) {
    val parts = content.split('|')
    val kind = parts.getOrNull(1) ?: "missed"
    val isVideo = parts.getOrNull(2) == "video"
    val duration = parts.getOrNull(3)?.toIntOrNull() ?: 0
    val callWord = if (isVideo) "Appel vidéo" else "Appel vocal"
    val label = when (kind) {
        "ended" -> if (duration > 0) "$callWord · %d:%02d".format(duration / 60, duration % 60) else callWord
        "declined" -> if (isMine) "$callWord refusé" else "$callWord refusé par vous"
        else -> if (isMine) "$callWord sans réponse" else "$callWord manqué"
    }
    val isAlert = kind != "ended" && !isMine
    val palette = MikayalaColors
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(14.dp),
            color = if (isAlert) palette.danger.copy(alpha = 0.14f) else palette.surfaceElevated,
            border = BorderStroke(0.5.dp, if (isAlert) palette.danger.copy(alpha = 0.4f) else palette.borderStrong)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = if (isVideo) AppleSvgIcons.Video else AppleSvgIcons.Phone,
                    contentDescription = null,
                    tint = if (isAlert) palette.danger else palette.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isAlert) palette.danger else palette.textPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = timeFormatted, fontSize = 11.sp, color = palette.textSecondary)
            }
        }
    }
}

@Composable
private fun ChatVoiceMiniPlayer(
    messages: List<MessageEntity>,
    repository: MikayalaRepository
) {
    val voicePlayerState by VoicePlayer.state.collectAsStateWithLifecycle()
    val palette = MikayalaColors
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    AnimatedVisibility(visible = voicePlayerState.id != null) {
        val activeDur = voicePlayerState.durationMs.coerceAtLeast(1L)
        val progress = (voicePlayerState.positionMs.toFloat() / activeDur.toFloat()).coerceIn(0f, 1f)
        Surface(
            color = palette.surfaceElevated,
            border = BorderStroke(0.5.dp, palette.border),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (voicePlayerState.isPlaying) {
                                VoicePlayer.pause()
                            } else {
                                val msg = messages.firstOrNull { it.id == voicePlayerState.id }
                                val ref = msg?.mediaUrl ?: msg?.storagePath
                                if (msg != null && !ref.isNullOrBlank()) {
                                    coroutineScope.launch {
                                        val file = com.example.mikayala.util.VoiceFiles.ensureLocalFile(context, msg.id, ref)
                                        if (file != null) VoicePlayer.toggle(context, msg.id, file)
                                    }
                                }
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (voicePlayerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (voicePlayerState.isPlaying) "Pause" else "Lecture",
                            tint = palette.accent
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Note vocale",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "${formatShortDuration(voicePlayerState.positionMs)} / ${formatShortDuration(voicePlayerState.durationMs)}",
                            fontSize = 11.sp,
                            color = palette.textSecondary
                        )
                    }
                    Surface(
                        onClick = {
                            val nextSpeed = when (voicePlayerState.speed) {
                                1f -> 1.5f
                                1.5f -> 2f
                                else -> 1f
                            }
                            VoicePlayer.setSpeed(nextSpeed)
                            repository.setVoicePlaybackSpeed(nextSpeed)
                        },
                        shape = CircleShape,
                        color = palette.accentSoft,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = when (voicePlayerState.speed) {
                                1.5f -> "1,5×"
                                2f -> "2×"
                                else -> "1×"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = { VoicePlayer.stop() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = AppleSvgIcons.Close,
                            contentDescription = "Arrêter la lecture",
                            tint = palette.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { progress },
                    color = palette.accent,
                    trackColor = palette.border,
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            }
        }
    }
}

/**
 * Appui long détecté AVANT les éléments contenus dans la bulle (document, jeu, photo, sondage…),
 * qui sinon prenaient le geste pour eux. Après l'appui long, le reste du geste est ignoré par
 * le contenu (le document ne s'ouvre pas en relâchant le doigt).
 */
private fun Modifier.longPressFirst(onLongPress: () -> Unit): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
            }
            true
        }
        if (cancelled == null) {
            onLongPress()
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
                if (event.changes.none { it.pressed }) break
            }
        }
    }
}
