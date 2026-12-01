package com.example.mikayala.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.mikayala.data.SupabaseService
import com.example.mikayala.data.firebase.FirebaseAuthManager
import com.example.mikayala.data.firebase.FirebaseCoupleRepository
import com.example.mikayala.data.firebase.FirebaseCoupleSpace
import com.example.mikayala.data.firebase.FirebaseService
import com.example.mikayala.data.model.*
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.UUID

private val localGamesJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }

class MikayalaRepository(private val context: Context) {

    private val repositoryScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    val supabaseService = SupabaseService.getInstance()
    val firebaseService = FirebaseService.getInstance(context)
    val firebaseRepository: FirebaseCoupleRepository = firebaseService.coupleRepository
    private var firebaseListenersJob: Job? = null
    @Volatile private var firebaseListeningCoupleId: String = ""
    @Volatile private var lastIncomingFirebaseSignalId: String = ""
    @Volatile private var activeFirebaseIncomingCall: Pair<Boolean, Boolean>? = null
    @Volatile private var lastFirebaseTypingSentAt: Long = 0L
    @Volatile private var lastFirebaseRecordingSentAt: Long = 0L

    fun isFirebaseMode(): Boolean = _userSettings.value.backendProvider == "firebase"

    fun getActiveFirebaseUser() = FirebaseAuthManager.currentUser()

    fun syncPendingPushToken() {
        repositoryScope.launch {
            try {
                com.example.mikayala.services.MyFirebaseMessagingService.syncPendingAndCurrentToken(context)
            } catch (e: Exception) {
                Log.w("MikayalaRepo", "Erreur synchronisation jeton push: ${e.message}")
            }
        }
    }

    /** Aperçu lisible dans la notification pour les types spéciaux (jeu, position, document…). */
    private fun pushPreviewFor(type: String, content: String): String = when (type.lowercase()) {
        "text", "chat_message" -> content
        "location" -> "📍 Position partagée"
        "document", "file" -> "📄 Document"
        "sticker" -> "Autocollant"
        "tictactoe", "morpion" -> "🎮 Partie de morpion"
        "wheel", "roue" -> "🎡 Roue de l'amour"
        "scratch", "scratch_card" -> "🎁 Carte à gratter"
        else -> if (content.isNotBlank() && content.length < 200 && !content.trimStart().startsWith("{")) content else "Nouveau message"
    }

    /** Types acceptés par l'Edge Function send-fcm ; tout autre type (document, jeux, position…) devient chat_message. */
    private val PUSH_TYPES = setOf(
        "chat_message", "call", "missed_call", "audio", "image", "video", "vault_add", "game", "game_turn",
        "anniversary", "mood_update", "poll_created", "love_bomb", "calendar_event", "cycle",
        "call_declined", "call_cancelled", "call_ended"
    )

    private fun notifyPartnerAfterInsert(rawType: String, previewText: String, messageId: String = "") {
        // Avant : un document ou un coup de jeu renvoyé après coupure partait avec son type brut,
        // refusé par send-fcm (HTTP 400) → aucune notification.
        val type = if (rawType in PUSH_TYPES) rawType else "chat_message"
        // Aperçu de notification chiffré lui aussi : le serveur de notifications ne lit rien
        val previewText = if (type == "chat_message") com.example.mikayala.util.E2ECrypto.encrypt(previewText) ?: previewText else previewText
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (couple.id.isNotBlank() && partnerId.isNotBlank() && myUserId != partnerId) {
            // Le destinataire choisit localement le camouflage ; l'expéditeur n'impose rien.
            val hidePreview = false
            val myName = _userSettings.value.displayName.ifBlank { "Mon Amour" }
            repositoryScope.launch {
                if (isFirebaseMode()) {
                    val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    dispatchFirebaseModePush(
                        coupleId = couple.id,
                        memberUids = memberUids,
                        recipientId = partnerId,
                        type = type,
                        title = "Mikayla",
                        body = previewText,
                        extraData = mapOf(
                            "messageId" to messageId,
                            "coupleId" to couple.id,
                            "senderName" to myName
                        ),
                        hidePreview = hidePreview
                    )
                } else {
                    supabaseService.sendFcmPush(
                        coupleId = couple.id,
                        recipientId = partnerId,
                        type = type,
                        title = "Mikayla",
                        body = previewText,
                        extraData = mapOf(
                            "messageId" to messageId,
                            "coupleId" to couple.id,
                            "senderName" to myName
                        ),
                        hidePreview = hidePreview
                    )
                }
            }
        }
    }

    /**
     * Envoi de notification gratuit pour le mode Firebase :
     * 1) Si Supabase est configuré, appelle l'Edge Function `send-fcm` (gratuit, sans forfait Blaze)
     *    avec le jeton Firebase ID Token de l'utilisateur ;
     * 2) En complément/repli, dépose la requête dans Firestore `push_requests`.
     */
    private suspend fun dispatchFirebaseModePush(
        coupleId: String,
        memberUids: List<String>,
        recipientId: String,
        type: String,
        title: String = "Mikayla",
        body: String = "",
        extraData: Map<String, String> = emptyMap(),
        hidePreview: Boolean = false
    ): Boolean {
        if (supabaseService.isConfigured()) {
            val idToken = firebaseService.getCurrentIdToken()
            if (!idToken.isNullOrBlank()) {
                val ok = supabaseService.sendFcmPushWithFirebaseToken(
                    firebaseIdToken = idToken,
                    coupleId = coupleId,
                    recipientId = recipientId,
                    type = type,
                    title = title,
                    body = body,
                    extraData = extraData,
                    hidePreview = hidePreview
                )
                if (ok) return true
            }
        }
        return firebaseService.sendFcmPush(
            coupleId = coupleId,
            memberUids = memberUids,
            recipientId = recipientId,
            type = type,
            title = title,
            body = body,
            extraData = extraData,
            hidePreview = hidePreview
        )
    }

    /**
     * Stockage média hybride pour le mode Firebase (gratuit sans forfait Blaze) :
     * tente Firebase Storage s'il est activé, sinon bascule automatiquement sur Supabase Storage
     * (préfixe `supa:` enregistré dans Firestore pour que les deux téléphones résolvent le lien).
     */
    private suspend fun uploadFirebaseOrSupabaseMedia(
        coupleId: String,
        rawStoragePath: String,
        bytes: ByteArray,
        mimeType: String
    ): Result<Pair<String, String>> {
        if (!firebaseService.storageUnavailable) {
            val fbRes = firebaseService.uploadMessageMedia(rawStoragePath, bytes, mimeType)
            val fbUrl = fbRes.getOrNull()
            if (fbUrl != null) {
                return Result.success(rawStoragePath to fbUrl)
            }
            if (!firebaseService.storageUnavailable && !supabaseService.isConfigured()) {
                return Result.failure(fbRes.exceptionOrNull() ?: IllegalStateException("Envoi média Firebase échoué."))
            }
        }

        if (supabaseService.isConfigured()) {
            val idToken = firebaseService.getCurrentIdToken()
            val supaUrl = supabaseService.uploadMediaViaSupabaseHybrid(
                firebaseIdToken = idToken,
                bucket = "messages-media",
                storagePath = rawStoragePath,
                coupleId = coupleId,
                bytes = bytes,
                mimeType = mimeType
            )
            if (!supaUrl.isNullOrBlank()) {
                return Result.success("supa:$rawStoragePath" to supaUrl)
            }
            return Result.failure(IllegalStateException("Échec de l'envoi sur Supabase Storage. Vérifiez le bucket messages-media ou media-bridge."))
        }

        return Result.failure(
            IllegalStateException("Stockage non disponible : configurez Supabase (gratuit) dans Paramètres > Serveur Supabase.")
        )
    }

    private suspend fun resolveFirebaseOrSupabaseMediaUrl(coupleId: String, storagePath: String): String? {
        if (storagePath.startsWith("supa:")) {
            val clean = storagePath.removePrefix("supa:")
            val idToken = firebaseService.getCurrentIdToken()
            return supabaseService.getSignedUrlViaSupabaseHybrid(
                firebaseIdToken = idToken,
                bucket = "messages-media",
                storagePath = clean,
                coupleId = coupleId
            )
        }
        return firebaseService.getDownloadUrl(storagePath)
    }

    private suspend fun deleteFirebaseOrSupabaseMedia(coupleId: String, storagePath: String): Boolean {
        if (storagePath.startsWith("supa:")) {
            val clean = storagePath.removePrefix("supa:")
            val idToken = firebaseService.getCurrentIdToken()
            return supabaseService.deleteMediaViaSupabaseHybrid(
                firebaseIdToken = idToken,
                bucket = "messages-media",
                storagePath = clean,
                coupleId = coupleId
            )
        }
        return firebaseService.deleteMessageMedia(storagePath)
    }

    // --- StateFlows ---
    private val _coupleSpace = MutableStateFlow(CoupleSpaceEntity())
    val activeCoupleSpace: StateFlow<CoupleSpaceEntity> = _coupleSpace.asStateFlow()

    private val _messages = MutableStateFlow<List<MessageEntity>>(emptyList())
    val allMessages: StateFlow<List<MessageEntity>> = _messages.asStateFlow()

    /**
     * Badge « non lus » : date (ms) du dernier message reçu affiché à l'écran sur CE téléphone.
     * Indépendant de l'accusé « lu » envoyé au partenaire (qui peut être désactivé ou échouer) :
     * avant, le badge restait à « 5 » alors que les messages avaient été lus.
     */
    private val _chatSeenUpTo by lazy { MutableStateFlow(prefs.getLong("chat_seen_up_to", 0L)) }
    val chatSeenUpTo: StateFlow<Long> get() = _chatSeenUpTo

    fun markChatSeenLocally() {
        val latest = _messages.value.maxOfOrNull { it.createdAt } ?: 0L
        val v = maxOf(latest, _chatSeenUpTo.value)
        if (v != _chatSeenUpTo.value) {
            _chatSeenUpTo.value = v
            prefs.edit().putLong("chat_seen_up_to", v).apply()
        }
    }

    fun countUnreadFromPartner(list: List<MessageEntity>, seenUpTo: Long): Int =
        list.count { !it.isDeletedForEveryone && it.status != "read" && it.createdAt > seenUpTo && !isMessageFromMe(it) }
    private val mediaUrlCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val _partnerIsTyping = MutableStateFlow(false)
    val partnerIsTyping: StateFlow<Boolean> = _partnerIsTyping.asStateFlow()
    val isPartnerTyping: StateFlow<Boolean> get() = partnerIsTyping

    private val _partnerIsRecordingAudio = MutableStateFlow(false)
    val partnerIsRecordingAudio: StateFlow<Boolean> = _partnerIsRecordingAudio.asStateFlow()
    val isPartnerRecordingAudio: StateFlow<Boolean> get() = partnerIsRecordingAudio

    private val _isPartnerOnline = MutableStateFlow(false)
    val isPartnerOnline: StateFlow<Boolean> = _isPartnerOnline.asStateFlow()

    private var typingResetJob: Job? = null
    private var recordingResetJob: Job? = null

    private val _vaultItems = MutableStateFlow<List<VaultItemEntity>>(emptyList())
    val allVaultItems: StateFlow<List<VaultItemEntity>> = _vaultItems.asStateFlow()

    private val _userSettings = MutableStateFlow(UserSettingsEntity())
    val userSettings: StateFlow<UserSettingsEntity> = _userSettings.asStateFlow()

    private val _callLogs = MutableStateFlow<List<CallLogEntity>>(emptyList())
    val allCallLogs: StateFlow<List<CallLogEntity>> = _callLogs.asStateFlow()
    private val _currentCallStatus = MutableStateFlow("")
    /** Statut serveur de l'appel en cours (sortant ou décroché) : ringing, accepted, declined, cancelled, ended. */
    val currentCallStatus: StateFlow<String> = _currentCallStatus.asStateFlow()

    private val _quizItems = MutableStateFlow<List<QuizItemEntity>>(emptyList())
    val allQuizItems: StateFlow<List<QuizItemEntity>> = _quizItems.asStateFlow()

    private val _events = MutableStateFlow<List<CoupleEventEntity>>(emptyList())
    val allEvents: StateFlow<List<CoupleEventEntity>> = _events.asStateFlow()

    private val _milestones = MutableStateFlow<List<LoveMilestoneEntity>>(emptyList())
    val allMilestones: StateFlow<List<LoveMilestoneEntity>> = _milestones.asStateFlow()

    private val _coupons = MutableStateFlow<List<LoveCouponEntity>>(emptyList())
    val allCoupons: StateFlow<List<LoveCouponEntity>> = _coupons.asStateFlow()

    private val _bucketList = MutableStateFlow<List<CoupleBucketItemEntity>>(emptyList())
    val allBucketList: StateFlow<List<CoupleBucketItemEntity>> = _bucketList.asStateFlow()

    private val _truthOrDare = MutableStateFlow<List<TruthOrDareEntity>>(emptyList())
    val allTruthOrDare: StateFlow<List<TruthOrDareEntity>> = _truthOrDare.asStateFlow()

    private val _dilemmas = MutableStateFlow<List<CoupleDilemmaEntity>>(emptyList())
    val allDilemmas: StateFlow<List<CoupleDilemmaEntity>> = _dilemmas.asStateFlow()

    private val _loveCapsules = MutableStateFlow<List<LoveCapsuleEntity>>(emptyList())
    val allLoveCapsules: StateFlow<List<LoveCapsuleEntity>> = _loveCapsules.asStateFlow()

    private val _cycleInfo = MutableStateFlow(MenstrualCycleInfo())
    val cycleInfo: StateFlow<MenstrualCycleInfo> = _cycleInfo.asStateFlow()

    private val syncMutex = kotlinx.coroutines.sync.Mutex()
    @Volatile private var lastRemoteCreatedAtIso: String? = null
    @Volatile private var lastRemoteCreatedAtMs: Long = 0L
    @Volatile private var lastFullSyncAt = 0L
    @Volatile private var lastProfilesSyncAt = 0L
    @Volatile private var lastVaultSyncAt = 0L
    @Volatile private var fullSyncRequested = true
    @Volatile private var syncedCoupleId: String = ""

    private val _hasOlderMessages = MutableStateFlow(true)
    /** Il reste peut-être des messages plus anciens sur le serveur (pagination). */
    val hasOlderMessages: StateFlow<Boolean> = _hasOlderMessages.asStateFlow()

    // --- Envois en cours (évite qu'une synchronisation publie un message pendant son propre envoi) ---
    private val outgoingInFlight = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Renvoi espacé des messages qui échouent encore (évite de renvoyer une vidéo toutes les 4 s). */
    private val retryNotBefore = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val retryAttempts = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val signingInFlight: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    private val prefs = context.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)

    // Messages éphémères : réglage du couple (0 = désactivé)
    private val _disappearingSeconds = MutableStateFlow(prefs.getInt("disappearing_seconds", 0))
    val disappearingSeconds: StateFlow<Int> = _disappearingSeconds.asStateFlow()

    // Messages envoyés en P2P (Wi-Fi direct, sans Internet) pas encore copiés sur Supabase.
    // Avant : ils passaient « envoyé / lu » via P2P et n'étaient JAMAIS publiés sur le serveur.
    private val p2pUnsyncedIds: MutableSet<String> = java.util.Collections.synchronizedSet(
        (prefs.getStringSet("p2p_unsynced_ids", emptySet()) ?: emptySet()).toMutableSet()
    )
    private fun markP2PUnsynced(id: String) {
        p2pUnsyncedIds.add(id)
        prefs.edit().putStringSet("p2p_unsynced_ids", HashSet(p2pUnsyncedIds)).apply()
    }
    private fun clearP2PUnsynced(id: String): Boolean {
        val removed = p2pUnsyncedIds.remove(id)
        if (removed) prefs.edit().putStringSet("p2p_unsynced_ids", HashSet(p2pUnsyncedIds)).apply()
        return removed
    }

    /** Favoris et messages masqués « pour moi » : propres à ce téléphone. */
    private val starredIds: MutableSet<String> = HashSet(prefs.getStringSet("starred_message_ids", emptySet()) ?: emptySet())
    private val hiddenIds: MutableSet<String> = HashSet(prefs.getStringSet("hidden_message_ids", emptySet()) ?: emptySet())

    /** Échecs d'actions du chat (réaction, modification, suppression…) à afficher à l'utilisateur. */
    private val _actionErrors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val actionErrors: SharedFlow<String> = _actionErrors.asSharedFlow()

    init {
        // Chiffrement de bout en bout : clés de ce téléphone (créées au premier lancement)
        try { com.example.mikayala.util.E2ECrypto.init(context) } catch (_: Exception) {}
        val savedSupaUrl = prefs.getString("supabase_url", "").orEmpty()
        val savedSupaKey = prefs.getString("supabase_key", "").orEmpty()
        if (savedSupaUrl.isNotBlank() && savedSupaKey.isNotBlank()) {
            supabaseService.setCredentials(savedSupaUrl, savedSupaKey)
        }
        // Préférences d'interface de l'appareil : restaurées avant tout, puis enregistrées à chaque changement
        _userSettings.value = com.example.mikayala.data.UiPreferencesStore.load(prefs, _userSettings.value)
        restoreAndPersistLocalGames()
        repositoryScope.launch {
            _userSettings.collect { com.example.mikayala.data.UiPreferencesStore.save(prefs, it) }
        }
        val storedUserId = prefs.getString("user_id", "") ?: ""
        val storedToken = prefs.getString("access_token", "") ?: ""
        val storedEmail = prefs.getString("user_email", "") ?: ""
        val storedDisplayName = prefs.getString("display_name", "") ?: ""
        val storedPairingCode = prefs.getString("pairing_code", "") ?: ""
        val storedPartnerName = prefs.getString("partner_name", "Mon Partenaire") ?: "Mon Partenaire"
        val storedCoupleId = prefs.getString("couple_id", "") ?: ""
        val storedUser1Id = prefs.getString("user1_id", "") ?: ""
        val storedUser2Id = prefs.getString("user2_id", "") ?: ""
        val storedCoupleStatus = prefs.getString("couple_status", "none") ?: "none"

        val storedPinCode = prefs.getString("pin_code", "") ?: ""
        val storedFakePinCode = prefs.getString("fake_pin_code", "") ?: ""
        val storedHasPassword = prefs.getBoolean("has_local_password", false) && storedPinCode.isNotEmpty()
        val storedPairingSetupCompleted = prefs.getBoolean("pairing_setup_completed", false)
        val storedConnModeStr = prefs.getString("connection_mode", "ONLINE") ?: "ONLINE"
        val storedConnMode = try {
            com.example.mikayala.data.model.ConnectionMode.valueOf(storedConnModeStr)
        } catch (e: Exception) {
            com.example.mikayala.data.model.ConnectionMode.ONLINE
        }

        val storedNotifPrivacyMode = prefs.getString("notification_privacy_mode", "romantic") ?: "romantic"
        if (isFirebaseMode()) {
            val fbUser = FirebaseAuthManager.currentUser()
            val fbUid = fbUser?.uid ?: ""
            val fbPairingCode = prefs.getString("fb_pairing_code", "") ?: ""
            val fbCoupleId = prefs.getString("fb_couple_id", "") ?: ""
            val fbUser1Id = prefs.getString("fb_user1_id", "") ?: ""
            val fbUser2Id = prefs.getString("fb_user2_id", "") ?: ""
            val fbCoupleStatus = prefs.getString("fb_couple_status", "none") ?: "none"
            val fbPartnerName = prefs.getString("fb_partner_name", "Mon Partenaire") ?: "Mon Partenaire"
            _userSettings.value = _userSettings.value.copy(
                userId = fbUid,
                displayName = storedDisplayName.ifEmpty { fbUser?.displayName ?: "Moi" },
                pinCode = storedPinCode,
                fakePinCode = storedFakePinCode,
                hasLocalPassword = storedHasPassword,
                hasCompletedPairingSetup = storedPairingSetupCompleted,
                connectionMode = storedConnMode,
                notificationPrivacyMode = storedNotifPrivacyMode,
                notificationSound = com.example.mikayala.util.NotificationPrefs.sound(context),
                heartHapticEnabled = com.example.mikayala.util.NotificationPrefs.vibration(context),
                cyclePartnerAlertsEnabled = com.example.mikayala.util.NotificationPrefs.isEnabled(context, com.example.mikayala.util.NotificationPrefs.Category.CYCLE),
                loveWidgetEnabled = prefs.getBoolean("love_widget_enabled", true)
            )
            if (fbUid.isNotEmpty() && fbPairingCode.isNotEmpty()) {
                _coupleSpace.value = _coupleSpace.value.copy(
                    id = fbCoupleId,
                    pairingCode = fbPairingCode,
                    partner1Id = fbUser1Id,
                    partner2Id = fbUser2Id,
                    partner1Name = storedDisplayName.ifEmpty { fbUser?.displayName ?: "Moi" },
                    partner2Name = fbPartnerName,
                    status = fbCoupleStatus
                )
            }
        } else {
            if (storedUserId.isNotEmpty()) {
                _userSettings.value = _userSettings.value.copy(
                    userId = storedUserId,
                    displayName = storedDisplayName.ifEmpty { "Moi" },
                    pinCode = storedPinCode,
                    fakePinCode = storedFakePinCode,
                    hasLocalPassword = storedHasPassword,
                    hasCompletedPairingSetup = storedPairingSetupCompleted,
                    connectionMode = storedConnMode,
                    notificationPrivacyMode = storedNotifPrivacyMode,
                    notificationSound = com.example.mikayala.util.NotificationPrefs.sound(context),
                    heartHapticEnabled = com.example.mikayala.util.NotificationPrefs.vibration(context),
                    cyclePartnerAlertsEnabled = com.example.mikayala.util.NotificationPrefs.isEnabled(context, com.example.mikayala.util.NotificationPrefs.Category.CYCLE),
                    loveWidgetEnabled = prefs.getBoolean("love_widget_enabled", true)
                )
                // Stored state is loaded purely as cache, status starts unverified until Supabase sync
                if (storedPairingCode.isNotEmpty()) {
                    _coupleSpace.value = _coupleSpace.value.copy(
                        id = storedCoupleId,
                        pairingCode = storedPairingCode,
                        partner1Id = storedUser1Id,
                        partner2Id = storedUser2Id,
                        partner1Name = storedDisplayName.ifEmpty { "Moi" },
                        partner2Name = storedPartnerName,
                        status = storedCoupleStatus
                    )
                }
            }
            // Love Time : date d'anniversaire et citation mises en cache (le compteur ne repart plus de zéro)
            val cachedAnniversary = prefs.getLong(KEY_LOVE_ANNIVERSARY, 0L)
            val cachedQuote = prefs.getString(KEY_LOVE_QUOTE, "") ?: ""
            if (cachedAnniversary > 0L || cachedQuote.isNotBlank()) {
                _coupleSpace.update {
                    it.copy(
                        anniversaryDate = if (cachedAnniversary > 0L) cachedAnniversary else it.anniversaryDate,
                        loveQuote = cachedQuote.ifBlank { it.loveQuote }
                    )
                }
            }
            // Load local message cache (P2P + offline messages)
            loadLocalMessagesCache()
            loadLocalVaultCache()
            loadLocalCallLogs()
        }

        // Bind P2P socket receiver to store incoming P2P messages locally
        com.example.mikayala.util.P2PSocketManager.onP2PMessageReceived = { msgId, createdAt, _, content ->
            // Même identifiant que chez l'expéditeur : quand Internet revient, la copie du serveur
            // remplace celle-ci au lieu de créer un doublon. Ordre conservé grâce à la date d'origine.
            if (_messages.value.none { it.id == msgId }) {
                val (myUserId, partnerId) = resolveCoupleMembers()
                val rcvdMsg = MessageEntity(
                    id = msgId,
                    coupleId = _coupleSpace.value.id,
                    senderId = partnerId,
                    receiverId = myUserId,
                    content = content,
                    type = "text",
                    createdAt = createdAt,
                    status = "delivered",
                    deliveredAt = System.currentTimeMillis()
                )
                _messages.update { cur -> if (cur.any { it.id == msgId }) cur else (cur + rcvdMsg).sortedBy { it.createdAt } }
                saveLocalMessagesCache()
            }
        }

        com.example.mikayala.util.P2PSocketManager.onP2PStatusUpdated = { msgId, status ->
            _messages.update { cur -> cur.map {
                if (it.id == msgId) it.copy(status = status) else it
            } }
            saveLocalMessagesCache()
        }

        com.example.mikayala.util.P2PSocketManager.onP2PAllReadReceived = {
            _messages.update { cur -> cur.map { msg ->
                if (isMessageFromMe(msg) && msg.status != "read") msg.copy(status = "read") else msg
            } }
            saveLocalMessagesCache()
        }

        // Register network restoration listener for instant auto-sync when internet returns
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            if (cm != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                cm.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: android.net.Network) {
                        Log.d("MikayalaRepository", "[NETWORK] Internet revenu -> synchronisation complète")
                        retryNotBefore.clear() // renvoyer tout de suite ce qui attendait
                        requestFullSync()
                    }
                })
            }
        } catch (e: Exception) {
            Log.w("MikayalaRepository", "Could not register NetworkCallback: ${e.message}")
        }

        // Launch periodic background sync loop (Supabase sync + Firebase foreground presence heartbeat)
        repositoryScope.launch {
            var lastFirebasePresenceMs = 0L
            while (isActive) {
                kotlinx.coroutines.delay(4000)
                try {
                    if (!isFirebaseMode()) {
                        syncWithSupabase()
                    } else {
                        val couple = _coupleSpace.value
                        val now = System.currentTimeMillis()
                        if (couple.isPaired &&
                            couple.id.isNotBlank() &&
                            com.example.mikayala.util.AppForeground.isResumed &&
                            _userSettings.value.lastSeenPrivacy != "nobody" &&
                            now - lastFirebasePresenceMs >= 30_000L
                        ) {
                            val uid = FirebaseAuthManager.currentUid()
                            if (uid.isNotBlank()) {
                                val isP1 = uid == couple.partner1Id
                                firebaseService.touchPresence(couple.id, isP1, now)
                                lastFirebasePresenceMs = now
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w("MikayalaRepository", "Background sync loop iteration skipped: ${e.message}")
                }
            }
        }
    }

    // --- Offline & P2P Local Storage Helper Methods ---
    fun saveLocalMessagesCache() {
        try {
            val array = JSONArray()
            val list = _messages.value.takeLast(250)
            for (msg in list) {
                val obj = JSONObject().apply {
                    put("id", msg.id)
                    put("couple_id", msg.coupleId)
                    put("sender_id", msg.senderId)
                    put("receiver_id", msg.receiverId)
                    put("content", msg.content)
                    put("type", msg.type)
                    put("media_url", msg.mediaUrl ?: "")
                    put("storage_path", msg.storagePath ?: "")
                    put("duration", msg.duration)
                    put("created_at", msg.createdAt)
                    put("status", msg.status)
                    put("delivered_at", msg.deliveredAt ?: 0)
                    put("read_at", msg.readAt ?: 0)
                    put("is_ephemeral", msg.isViewOnce)
                    put("expires_at", msg.expiresAt ?: 0)
                    put("is_viewed", msg.isViewed)
                    put("is_starred", msg.isStarred)
                    put("is_pinned", msg.isPinned)
                    put("is_deleted_for_everyone", msg.isDeletedForEveryone)
                    put("deleted_for", JSONArray(msg.deletedFor))
                    put("reactions", msg.reactions)
                    put("reply_to_id", msg.replyToId ?: "")
                    put("reply_to_sender", msg.replyToSender ?: "")
                    put("reply_to_content", msg.replyToContent ?: "")
                }
                array.put(obj)
            }
            prefs.edit().putString("cached_local_messages", array.toString()).apply()
        } catch (e: Exception) {
            Log.e("MikayalaRepository", "Error saving cached local messages: ${e.message}")
        }
    }

    fun loadLocalMessagesCache() {
        try {
            val jsonStr = prefs.getString("cached_local_messages", null) ?: return
            val array = JSONArray(jsonStr)
            val loaded = mutableListOf<MessageEntity>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val deletedForArr = obj.optJSONArray("deleted_for")
                val deletedForList = if (deletedForArr != null) {
                    (0 until deletedForArr.length()).map { deletedForArr.getString(it) }
                } else emptyList<String>()

                val msg = MessageEntity(
                    id = obj.optString("id"),
                    coupleId = obj.optString("couple_id"),
                    senderId = obj.optString("sender_id"),
                    receiverId = obj.optString("receiver_id"),
                    content = obj.optString("content"),
                    type = obj.optString("type", "text"),
                    // Lien signé expiré : retiré, il sera régénéré à la synchronisation
                    mediaUrl = obj.optString("media_url").ifEmpty { null }
                        ?.takeIf { !it.startsWith("http") || com.example.mikayala.util.SignedUrls.isUsable(it) },
                    storagePath = obj.optString("storage_path").ifEmpty { null },
                    duration = obj.optInt("duration", 0),
                    createdAt = obj.optLong("created_at", System.currentTimeMillis()),
                    status = obj.optString("status", "sent"),
                    deliveredAt = if (obj.optLong("delivered_at", 0) > 0) obj.optLong("delivered_at") else null,
                    readAt = if (obj.optLong("read_at", 0) > 0) obj.optLong("read_at") else null,
                    isViewOnce = obj.optBoolean("is_ephemeral", false),
                    isViewed = obj.optBoolean("is_viewed", false),
                    isStarred = obj.optBoolean("is_starred", false),
                    isPinned = obj.optBoolean("is_pinned", false),
                    isDeletedForEveryone = obj.optBoolean("is_deleted_for_everyone", false),
                    deletedFor = deletedForList,
                    reactions = obj.optString("reactions", "{}"),
                    replyToId = obj.optString("reply_to_id").ifEmpty { null },
                    replyToSender = obj.optString("reply_to_sender").ifEmpty { null },
                    replyToContent = obj.optString("reply_to_content").ifEmpty { null }
                )
                loaded.add(msg)
            }
            // Première version avec favoris locaux : reprendre ceux déjà marqués sur ce téléphone
            if (!prefs.contains("starred_message_ids")) {
                synchronized(starredIds) { loaded.filter { it.isStarred }.forEach { starredIds.add(it.id) } }
                prefs.edit().putStringSet("starred_message_ids", HashSet(starredIds)).apply()
            }
            if (loaded.isNotEmpty()) {
                _messages.value = loaded.sortedBy { it.createdAt }
                Log.d("MikayalaRepository", "Loaded ${loaded.size} local cached messages from disk with full properties.")
            }
        } catch (e: Exception) {
            Log.e("MikayalaRepository", "Error loading cached local messages: ${e.message}")
        }
    }

    // --- Auth Session & Preferences Helpers ---
    fun saveSession(userId: String, token: String, email: String, displayName: String) {
        prefs.edit().apply {
            putString("user_id", userId)
            putString("access_token", token)
            putString("user_email", email)
            putString("display_name", displayName)
            apply()
        }
        _userSettings.value = _userSettings.value.copy(
            userId = userId,
            displayName = displayName
        )
    }

    fun getPrefs(): android.content.SharedPreferences {
        return prefs
    }

    suspend fun ensureAnonymousSession(displayName: String = "Moi"): Boolean {
        Log.d("MikayalaAuth", "ensureAnonymousSession starting for $displayName...")
        val success = supabaseService.ensureAnonymousSession()
        if (success) {
            val session = supabaseService.supabase.auth.currentSessionOrNull()
            val userId = session?.user?.id ?: ""
            Log.d("MikayalaAuth", "ensureAnonymousSession SUCCESS. Session UID: $userId")
            if (userId.isNotEmpty()) {
                prefs.edit().putString("user_id", userId).apply()
                _userSettings.value = _userSettings.value.copy(userId = userId)
                syncPendingPushToken()
            }
        } else {
            Log.e("MikayalaAuth", "ensureAnonymousSession FAILED")
        }
        return success
    }

    suspend fun restoreSupabaseSession(): String? {
        return try {
            val session = supabaseService.supabase.auth.currentSessionOrNull()
            val uid = session?.user?.id
            if (uid != null && uid.isNotEmpty()) {
                Log.d("MikayalaAuth", "[SESSION] Session Supabase restaurée avec succès pour UID: $uid")
                prefs.edit().putString("user_id", uid).apply()
                val email = session.user?.email ?: ""
                if (email.isNotEmpty()) {
                    prefs.edit().putString("user_email", email).apply()
                }
                _userSettings.value = _userSettings.value.copy(userId = uid)
                syncPendingPushToken()
                uid
            } else {
                Log.d("MikayalaAuth", "[SESSION] Aucune session Supabase active trouvée en mémoire.")
                null
            }
        } catch (e: Exception) {
            Log.e("MikayalaAuth", "[SESSION] Erreur lors de la vérification de session: ${e.message}")
            null
        }
    }

    suspend fun signIn(email: String, pass: String): Pair<Boolean, String?> {
        val result = supabaseService.signInWithEmail(email, pass)
        if (result.first) {
            val uid = supabaseService.getCurrentSessionUid() ?: ""
            if (uid.isNotEmpty()) {
                prefs.edit().putString("user_id", uid).putString("user_email", email).apply()
                _userSettings.value = _userSettings.value.copy(userId = uid)
                // Sync profile
                val profile = supabaseService.getProfile(uid)
                val disp = profile?.optString("display_name", "") ?: ""
                if (disp.isNotEmpty()) {
                    prefs.edit().putString("display_name", disp).apply()
                    _userSettings.value = _userSettings.value.copy(displayName = disp)
                }
                syncPendingPushToken()
            }
        }
        return result
    }

    /** Code de récupération : permet de retrouver CE compte (couple, messages) après réinstallation. */
    suspend fun createRecoveryCode(): String? {
        val code = supabaseService.createRecoveryCode() ?: return null
        prefs.edit().putBoolean("recovery_code_created", true).apply()
        return code
    }

    fun hasRecoveryCode(): Boolean = prefs.getBoolean("recovery_code_created", false)

    /**
     * Se reconnecte au compte lié au code. En cas de succès, le couple local est oublié pour être
     * rechargé depuis le serveur au redémarrage de l'application.
     */
    suspend fun restoreWithRecoveryCode(code: String): Pair<Boolean, String?> {
        var n = code.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        if (!n.startsWith("MIKA")) n = "MIKA$n" // le préfixe MIKA- est facultatif à la saisie
        if (n.length != 16) return Pair(false, "Code incomplet : il a la forme MIKA-XXXX-XXXX-XXXX.")
        val (email, pass) = supabaseService.recoveryCredentials(n)
        val result = signIn(email, pass)
        if (!result.first) {
            return Pair(false, if (result.second?.contains("incorrect") == true) "Code de récupération inconnu." else result.second)
        }
        clearCoupleCache()
        prefs.edit().remove("pairing_code").putBoolean("recovery_code_created", true).apply()
        return Pair(true, null)
    }

    suspend fun signUp(email: String, pass: String, displayName: String): Pair<Boolean, String?> {
        val result = supabaseService.signUpWithEmail(email, pass, displayName)
        if (result.first) {
            val uid = supabaseService.getCurrentSessionUid() ?: ""
            if (uid.isNotEmpty()) {
                prefs.edit().putString("user_id", uid)
                    .putString("user_email", email)
                    .putString("display_name", displayName)
                    .apply()
                _userSettings.value = _userSettings.value.copy(userId = uid, displayName = displayName)
                syncPendingPushToken()
            }
        }
        return result
    }

    sealed class CoupleRecoveryResult {
        object NoSession : CoupleRecoveryResult()
        object NoCoupleFound : CoupleRecoveryResult()
        data class SingleCoupleFound(val couple: CoupleSpaceEntity) : CoupleRecoveryResult()
        data class MultipleCouplesFound(val couples: List<CoupleSummaryItem>) : CoupleRecoveryResult()
        data class WaitingCouple(val pairingCode: String) : CoupleRecoveryResult()
        /**
         * Supabase n'a pas pu répondre de façon fiable (réseau, serveur, RLS, session pas encore chargée).
         * Le couple enregistré sur le téléphone est CONSERVÉ tel quel.
         */
        data class ServerUnavailable(val reason: String, val keptCachedCouple: Boolean) : CoupleRecoveryResult()
    }

    suspend fun recoverCoupleFromSupabase(): CoupleRecoveryResult {
        // Attendre le rechargement de la session enregistrée AVANT toute requête (cause du bug
        // « retour à la création d'un couple après fermeture complète »).
        val hasSession = supabaseService.awaitSessionReady()
        var myUserId = getCurrentUserId()
        if (!hasSession) {
            val cached = _coupleSpace.value
            Log.w("MikayalaRecovery", "[RECOVERY] Aucune session Supabase chargée (couple local conservé : ${cached.isPaired}).")
            return if (myUserId.isEmpty()) CoupleRecoveryResult.NoSession
            else CoupleRecoveryResult.ServerUnavailable("session absente", cached.isPaired)
        }
        restoreSupabaseSession()?.let { myUserId = it }
        if (myUserId.isEmpty()) return CoupleRecoveryResult.NoSession

        Log.d("MikayalaRecovery", "[RECOVERY] Interrogation de Supabase (source de vérité) pour UID: $myUserId")
        val fetch = supabaseService.fetchCouplesForUser(myUserId)
        val rawCouples = when (fetch) {
            is SupabaseService.CoupleFetch.Failed -> {
                // Une erreur n'est PAS une absence de couple : on ne touche à rien.
                val cached = _coupleSpace.value
                Log.w("MikayalaRecovery", "[RECOVERY] Supabase indisponible (${fetch.reason}) : couple local conservé (${cached.isPaired}).")
                return CoupleRecoveryResult.ServerUnavailable(fetch.reason, cached.isPaired)
            }
            is SupabaseService.CoupleFetch.Found -> fetch.couples
        }
        if (rawCouples.isEmpty()) {
            // Réponse fiable, avec le jeton de CET utilisateur : il n'a réellement aucun couple.
            Log.d("MikayalaRecovery", "[RECOVERY] Aucun couple trouvé (réponse fiable) pour cet UID.")
            clearCoupleCache()
            return CoupleRecoveryResult.NoCoupleFound
        }

        val pairedSummaries = mutableListOf<CoupleSummaryItem>()
        var waitingCoupleObj: JSONObject? = null

        for (space in rawCouples) {
            val pairingCode = space.optString("pairing_code", "")
            val status = space.optString("status", "")
            val u1Id = space.optString("user1_id", "")
            val u2Id = space.optString("user2_id", "")
            val coupleId = space.optString("id", "")
            val createdAt = space.optString("created_at", "")

            val isPaired = (status == "paired") &&
                    u1Id.isNotBlank() && u1Id != "null" &&
                    u2Id.isNotBlank() && u2Id != "null" &&
                    coupleId.isNotBlank() &&
                    (myUserId == u1Id || myUserId == u2Id)

            if (isPaired) {
                val isP1 = (myUserId == u1Id)
                val partnerId = if (isP1) u2Id else u1Id
                var pName = if (isP1) {
                    space.optString("partner_2_name", space.optString("partner2_name", "Partenaire"))
                } else {
                    space.optString("partner_1_name", space.optString("partner1_name", "Partenaire"))
                }
                if (pName.isBlank() || pName == "En attente...") {
                    val partnerProfile = supabaseService.getProfile(partnerId)
                    if (partnerProfile != null) {
                        pName = partnerProfile.optString("display_name", pName)
                    }
                }
                pairedSummaries.add(
                    CoupleSummaryItem(
                        coupleId = coupleId,
                        pairingCode = pairingCode,
                        status = "paired",
                        partnerId = partnerId,
                        partnerName = pName.ifEmpty { "Mon Partenaire" },
                        user1Id = u1Id,
                        user2Id = u2Id,
                        createdAt = createdAt,
                        isPaired = true
                    )
                )
            } else if (status == "waiting" && waitingCoupleObj == null) {
                waitingCoupleObj = space
            }
        }

        if (pairedSummaries.size > 1) {
            Log.d("MikayalaRecovery", "[RECOVERY] Plusieurs couples connectés trouvés (${pairedSummaries.size}). Choix requis.")
            return CoupleRecoveryResult.MultipleCouplesFound(pairedSummaries)
        } else if (pairedSummaries.size == 1) {
            val selected = pairedSummaries.first()
            Log.d("MikayalaRecovery", "[RECOVERY] Un seul couple connecté trouvé. Activation: ${selected.coupleId}")
            activateCouple(selected)
            return CoupleRecoveryResult.SingleCoupleFound(_coupleSpace.value)
        } else if (waitingCoupleObj != null) {
            val wCode = waitingCoupleObj.optString("pairing_code", "")
            val cId = waitingCoupleObj.optString("id", "")
            savePairingCode(
                code = wCode,
                partnerName = "En attente...",
                coupleId = cId,
                status = "waiting",
                u1Id = waitingCoupleObj.optString("user1_id", myUserId),
                u2Id = ""
            )
            return CoupleRecoveryResult.WaitingCouple(wCode)
        } else {
            clearCoupleCache()
            return CoupleRecoveryResult.NoCoupleFound
        }
    }

    suspend fun activateCouple(summary: CoupleSummaryItem) {
        val myUserId = getCurrentUserId()
        val isP1 = (myUserId == summary.user1Id)
        val pName = summary.partnerName

        savePairingCode(
            code = summary.pairingCode,
            partnerName = pName,
            coupleId = summary.coupleId,
            status = "paired",
            u1Id = summary.user1Id,
            u2Id = summary.user2Id
        )
        syncWithSupabase()
    }

    suspend fun setBackendProvider(provider: String) {
        val normalized = "supabase" // mode Firebase abandonné : Supabase seul
        if (_userSettings.value.backendProvider == normalized) return
        stopFirebaseListeners()
        disconnectRealtime()
        activeFirebaseIncomingCall = null
        lastIncomingFirebaseSignalId = ""
        _coupleSpace.value = CoupleSpaceEntity()
        _messages.value = emptyList()
        _vaultItems.value = emptyList()
        _userSettings.update { it.copy(backendProvider = normalized, userId = "") }
        if (normalized == "firebase") {
            val fbUser = FirebaseAuthManager.currentUser()
            if (fbUser != null) {
                _userSettings.update {
                    it.copy(
                        userId = fbUser.uid,
                        displayName = it.displayName.takeIf { d -> d.isNotBlank() && d != "Moi" } ?: (fbUser.displayName ?: "Moi"),
                        avatarUrl = it.avatarUrl.ifBlank { fbUser.photoUrl?.toString().orEmpty() }
                    )
                }
                syncPendingPushToken()
                findExistingCoupleSpace()
            }
        } else {
            val restored = restoreSupabaseSession()
            if (!restored.isNullOrBlank()) {
                loadLocalMessagesCache()
                loadLocalVaultCache()
                syncPendingPushToken()
                findExistingCoupleSpace()
            }
        }
    }

    suspend fun attemptFirebaseAutoSignIn(): Boolean {
        if (!isFirebaseMode()) return false // Supabase seul : plus de connexion Firebase automatique
        val res = FirebaseAuthManager.attemptAutoSignIn(context)
        val user = res.getOrNull() ?: return false
        _userSettings.update {
            it.copy(
                backendProvider = "firebase",
                userId = user.uid,
                displayName = it.displayName.takeIf { d -> d.isNotBlank() && d != "Moi" } ?: (user.displayName ?: "Moi"),
                avatarUrl = it.avatarUrl.ifBlank { user.photoUrl?.toString().orEmpty() }
            )
        }
        firebaseRepository.upsertMyProfile(
            displayName = _userSettings.value.displayName,
            bio = _userSettings.value.customStatus,
            avatarUrl = _userSettings.value.avatarUrl,
            moodEmoji = _userSettings.value.moodEmoji
        )
        return true
    }

    suspend fun signInWithGoogle(activityContext: Context): Result<String> {
        val result = FirebaseAuthManager.signInWithGoogle(activityContext)
        return result.map { user ->
            val name = _userSettings.value.displayName.takeIf { it.isNotBlank() && it != "Moi" }
                ?: user.displayName.orEmpty().ifBlank { "Moi" }
            val avatar = _userSettings.value.avatarUrl.ifBlank { user.photoUrl?.toString().orEmpty() }
            _userSettings.update {
                it.copy(
                    backendProvider = "firebase",
                    userId = user.uid,
                    displayName = name,
                    avatarUrl = avatar
                )
            }
            prefs.edit().putString("display_name", name).apply()
            firebaseRepository.upsertMyProfile(
                displayName = name,
                bio = _userSettings.value.customStatus,
                avatarUrl = avatar,
                moodEmoji = _userSettings.value.moodEmoji,
                email = user.email.orEmpty()
            )
            syncPendingPushToken()
            user.uid
        }
    }

    private fun applyFirebaseCoupleSpace(space: FirebaseCoupleSpace) {
        val myUid = FirebaseAuthManager.currentUid()
        if (myUid.isBlank()) return
        val isP1 = myUid == space.partner1Id
        val partnerId = if (isP1) space.partner2Id else space.partner1Id
        val partnerName = if (isP1) space.partner2Name else space.partner1Name
        val partnerAvatar = if (isP1) space.partner2Avatar else space.partner1Avatar
        val partnerBio = if (isP1) space.partner2Bio else space.partner1Bio
        val partnerLastSeen = if (isP1) space.partner2LastSeenMs else space.partner1LastSeenMs
        val partnerTypingAt = if (isP1) space.partner2TypingAtMs else space.partner1TypingAtMs
        val partnerRecordingAt = if (isP1) space.partner2RecordingAtMs else space.partner1RecordingAtMs
        val myName = if (isP1) space.partner1Name else space.partner2Name
        val myAvatar = if (isP1) space.partner1Avatar else space.partner2Avatar
        val isPaired = space.status == "paired" && space.partner1Id.isNotBlank() && space.partner2Id.isNotBlank()
        val localNickname = if (partnerId.isNotBlank()) {
            prefs.getString("partner_custom_nickname_$partnerId", "")?.takeIf { it.isNotBlank() }
        } else null
        val displayPartner = localNickname ?: partnerName.ifBlank { if (isPaired) "Mon Partenaire" else "En attente..." }
        val nowMs = System.currentTimeMillis()
        val lastSeenLabel = when {
            !isPaired -> "Hors ligne"
            partnerLastSeen > 0L && nowMs - partnerLastSeen < 90_000L -> "En ligne"
            partnerLastSeen > 0L -> formatLastSeen(partnerLastSeen.toString())
            else -> partnerBio.ifBlank { "Connecté" }
        }
        _isPartnerOnline.value = isPaired && partnerLastSeen > 0L && (nowMs - partnerLastSeen < 90_000L)

        val typingActive = isPaired && partnerTypingAt > 0L && (nowMs - partnerTypingAt) in 0L..6_000L
        _partnerIsTyping.value = typingActive
        typingResetJob?.cancel()
        if (typingActive) {
            val remaining = (6_000L - (nowMs - partnerTypingAt)).coerceIn(500L, 6_000L)
            typingResetJob = repositoryScope.launch {
                delay(remaining)
                _partnerIsTyping.value = false
            }
        }

        val recordingActive = isPaired && partnerRecordingAt > 0L && (nowMs - partnerRecordingAt) in 0L..10_000L
        _partnerIsRecordingAudio.value = recordingActive
        recordingResetJob?.cancel()
        if (recordingActive) {
            val remaining = (10_000L - (nowMs - partnerRecordingAt)).coerceIn(500L, 10_000L)
            recordingResetJob = repositoryScope.launch {
                delay(remaining)
                _partnerIsRecordingAudio.value = false
            }
        }

        _coupleSpace.value = CoupleSpaceEntity(
            id = space.id,
            pairingCode = space.pairingCode,
            status = if (isPaired) "paired" else space.status,
            partner1Id = space.partner1Id,
            partner2Id = space.partner2Id,
            partner1Name = myName.ifBlank { _userSettings.value.displayName.ifBlank { "Moi" } },
            partner2Name = displayPartner,
            partner1Avatar = myAvatar,
            partner2Avatar = partnerAvatar,
            partner1Status = _userSettings.value.customStatus.ifBlank { "En ligne" },
            partner2Status = lastSeenLabel,
            anniversaryDate = if (space.anniversaryDate > 0L) space.anniversaryDate else _coupleSpace.value.anniversaryDate,
            loveQuote = space.loveQuote.ifBlank { _coupleSpace.value.loveQuote }
        )
        cacheLoveTime(_coupleSpace.value.anniversaryDate, _coupleSpace.value.loveQuote)
        _userSettings.update {
            it.copy(
                coupleId = space.id,
                displayName = myName.ifBlank { it.displayName },
                avatarUrl = myAvatar.ifBlank { it.avatarUrl },
                partnerNickname = displayPartner,
                partnerAvatarUrl = partnerAvatar,
                partnerBio = partnerBio,
                partnerStatus = lastSeenLabel
            )
        }
        prefs.edit().apply {
            putString("fb_pairing_code", space.pairingCode)
            putString("fb_couple_id", space.id)
            putString("fb_couple_status", if (isPaired) "paired" else space.status)
            putString("fb_partner_name", displayPartner)
            putString("fb_user1_id", space.partner1Id)
            putString("fb_user2_id", space.partner2Id)
            apply()
        }
    }

    private fun mapFirebaseMessage(fm: com.example.mikayala.data.firebase.FirebaseMessage, uid: String): MessageEntity {
        val createdMs = fm.createdAt?.toDate()?.time ?: System.currentTimeMillis()
        val cachedMedia = fm.storagePath?.takeIf { it.isNotBlank() }?.let { mediaUrlCache[it] }
        return MessageEntity(
            id = fm.id,
            coupleId = fm.coupleId,
            senderId = fm.senderId,
            receiverId = fm.receiverId,
            content = if (fm.isDeletedForEveryone) "Ce message a été supprimé" else fm.content,
            type = fm.type,
            mediaUrl = fm.mediaUrl?.takeIf { it.isNotBlank() } ?: cachedMedia,
            storagePath = fm.storagePath,
            duration = fm.duration.toInt(),
            createdAt = createdMs,
            status = fm.status,
            deliveredAt = fm.deliveredAtMs,
            readAt = fm.readAtMs,
            isViewOnce = fm.isViewOnce,
            isViewed = fm.isViewed,
            isStarred = synchronized(starredIds) { fm.id in starredIds },
            isPinned = fm.isPinned,
            isDeletedForEveryone = fm.isDeletedForEveryone,
            deletedFor = if (synchronized(hiddenIds) { fm.id in hiddenIds }) listOf(uid) else emptyList(),
            editedAt = fm.editedAtMs,
            reactions = fm.reactions,
            replyToId = fm.replyToId,
            replyToSender = fm.replyToSender,
            replyToContent = fm.replyToContent
        )
    }

    fun startFirebaseListeners(coupleId: String) {
        val uid = FirebaseAuthManager.currentUid()
        if (uid.isBlank() || coupleId.isBlank()) return
        if (firebaseListeningCoupleId == coupleId && firebaseListenersJob?.isActive == true) return
        stopFirebaseListeners()
        firebaseListeningCoupleId = coupleId
        firebaseListenersJob = repositoryScope.launch {
            launch {
                firebaseRepository.observeCoupleSpace(coupleId)
                    .catch { Log.w("FirebaseSync", "Couple observer stopped: ${it.message}") }
                    .collect { space ->
                        if (space != null) applyFirebaseCoupleSpace(space)
                    }
            }
            launch {
                firebaseRepository.observeMessages(coupleId, uid)
                    .catch { Log.w("FirebaseSync", "Messages observer stopped: ${it.message}") }
                    .collect { list ->
                        val mapped = list.map { fm -> mapFirebaseMessage(fm, uid) }
                        if (mapped.size < 200) _hasOlderMessages.value = false
                        val liveIds = mapped.mapTo(HashSet(mapped.size)) { it.id }
                        val minLiveCreatedAt = mapped.minOfOrNull { it.createdAt } ?: Long.MAX_VALUE
                        _messages.update { cur ->
                            val olderKept = cur.filter {
                                it.id !in liveIds && it.createdAt < minLiveCreatedAt && (it.coupleId == coupleId || it.coupleId.isEmpty())
                            }
                            (olderKept + mapped).sortedBy { it.createdAt }
                        }
                        for (m in mapped) {
                            if (!m.storagePath.isNullOrBlank() && m.mediaUrl.isNullOrBlank()) {
                                fetchAndApplySignedUrl(m.id, m.storagePath)
                            }
                        }
                        val toDeliver = mapped.filter { it.senderId != uid && it.status == "sent" }.map { it.id }
                        if (toDeliver.isNotEmpty()) {
                            markMessagesDelivered(coupleId)
                        }
                    }
            }
            launch {
                firebaseRepository.observeVaultItems(coupleId, uid)
                    .catch { Log.w("FirebaseSync", "Vault observer stopped: ${it.message}") }
                    .collect { items ->
                        _vaultItems.value = items.map { fv ->
                            VaultItemEntity(
                                id = fv.id,
                                coupleId = fv.coupleId,
                                title = fv.title,
                                type = fv.type,
                                category = fv.category,
                                caption = fv.caption,
                                mediaUrl = fv.mediaUrl,
                                addedBy = fv.addedBy,
                                addedByName = fv.addedByName,
                                dateAdded = if (fv.dateAddedMs > 0L) fv.dateAddedMs else (fv.createdAt?.toDate()?.time ?: System.currentTimeMillis())
                            )
                        }.sortedByDescending { it.dateAdded }
                    }
            }
            launch {
                firebaseRepository.observeEvents(coupleId, uid)
                    .catch { Log.w("FirebaseSync", "Events observer stopped: ${it.message}") }
                    .collect { evs ->
                        val mapped = evs.map { fe ->
                            CoupleEventEntity(
                                id = fe.id,
                                title = fe.title,
                                date = fe.dateMs,
                                category = fe.category,
                                note = fe.note,
                                isRecurring = fe.isRecurring
                            )
                        }.sortedBy { it.date }
                        _events.value = mapped
                        mapped.forEach { scheduleEventReminder(it) }
                    }
            }
            launch {
                firebaseRepository.observeGames(coupleId, uid)
                    .catch { Log.w("FirebaseSync", "Games observer stopped: ${it.message}") }
                    .collect { items ->
                        val coupons = mutableListOf<LoveCouponEntity>()
                        val buckets = mutableListOf<CoupleBucketItemEntity>()
                        val quizzes = mutableListOf<QuizItemEntity>()
                        val dilemmas = mutableListOf<CoupleDilemmaEntity>()
                        val truths = mutableListOf<TruthOrDareEntity>()
                        val milestones = mutableListOf<LoveMilestoneEntity>()
                        val capsules = mutableListOf<LoveCapsuleEntity>()
                        for (g in items) {
                            try {
                                when (g.kind) {
                                    "coupon" -> coupons.add(localGamesJson.decodeFromString(LoveCouponEntity.serializer(), g.payloadJson))
                                    "bucket" -> buckets.add(localGamesJson.decodeFromString(CoupleBucketItemEntity.serializer(), g.payloadJson))
                                    "quiz" -> quizzes.add(localGamesJson.decodeFromString(QuizItemEntity.serializer(), g.payloadJson))
                                    "dilemma" -> dilemmas.add(localGamesJson.decodeFromString(CoupleDilemmaEntity.serializer(), g.payloadJson))
                                    "truth_dare" -> truths.add(localGamesJson.decodeFromString(TruthOrDareEntity.serializer(), g.payloadJson))
                                    "milestone" -> milestones.add(localGamesJson.decodeFromString(LoveMilestoneEntity.serializer(), g.payloadJson))
                                    "capsule" -> capsules.add(localGamesJson.decodeFromString(LoveCapsuleEntity.serializer(), g.payloadJson))
                                }
                            } catch (e: Exception) {
                                Log.w("FirebaseSync", "Game decode error (${g.kind}): ${e.message}")
                            }
                        }
                        // Liste serveur = vérité partagée : une suppression faite par le partenaire disparaît aussi ici
                        // (avant, une catégorie vidée gardait ses anciens éléments locaux).
                        if (items.isEmpty()) return@collect
                        _coupons.value = coupons
                        _bucketList.value = buckets
                        _quizItems.value = quizzes
                        _dilemmas.value = dilemmas
                        _truthOrDare.value = truths
                        _milestones.value = milestones
                        _loveCapsules.value = capsules
                    }
            }
            launch {
                firebaseRepository.observeCallSignals(coupleId, uid)
                    .catch { Log.w("FirebaseSync", "Calls observer stopped: ${it.message}") }
                    .collect { signals -> handleFirebaseCallSignals(signals, uid) }
            }
        }
    }

    fun stopFirebaseListeners() {
        firebaseListenersJob?.cancel()
        firebaseListenersJob = null
        firebaseListeningCoupleId = ""
        activeFirebaseIncomingCall = null
    }

    suspend fun recoverCoupleFromFirebase(): CoupleRecoveryResult {
        val uid = FirebaseAuthManager.currentUid()
        if (uid.isBlank()) return CoupleRecoveryResult.NoSession
        val res = firebaseRepository.findMyCoupleSpaces()
        if (res.isFailure) {
            return CoupleRecoveryResult.ServerUnavailable(
                res.exceptionOrNull()?.message ?: "Firebase indisponible",
                _coupleSpace.value.isPaired
            )
        }
        val spaces = res.getOrNull().orEmpty()
        val paired = spaces.filter { it.status == "paired" && it.partner1Id.isNotBlank() && it.partner2Id.isNotBlank() }
        val waiting = spaces.firstOrNull { it.status == "waiting" }
        return when {
            paired.size > 1 -> {
                val items = paired.map { s ->
                    val pId = if (s.partner1Id == uid) s.partner2Id else s.partner1Id
                    val pName = if (s.partner1Id == uid) s.partner2Name else s.partner1Name
                    CoupleSummaryItem(
                        coupleId = s.id,
                        pairingCode = s.pairingCode,
                        status = "paired",
                        partnerId = pId,
                        partnerName = pName.ifBlank { "Mon Partenaire" },
                        user1Id = s.partner1Id,
                        user2Id = s.partner2Id,
                        isPaired = true
                    )
                }
                CoupleRecoveryResult.MultipleCouplesFound(items)
            }
            paired.size == 1 -> {
                val selected = paired.first()
                applyFirebaseCoupleSpace(selected)
                startFirebaseListeners(selected.id)
                CoupleRecoveryResult.SingleCoupleFound(_coupleSpace.value)
            }
            waiting != null -> {
                applyFirebaseCoupleSpace(waiting)
                CoupleRecoveryResult.WaitingCouple(waiting.pairingCode)
            }
            else -> {
                clearCoupleCache()
                CoupleRecoveryResult.NoCoupleFound
            }
        }
    }

    suspend fun findExistingCoupleSpace(): Boolean {
        if (isFirebaseMode()) {
            val result = recoverCoupleFromFirebase()
            return when (result) {
                is CoupleRecoveryResult.SingleCoupleFound -> true
                is CoupleRecoveryResult.MultipleCouplesFound -> {
                    val first = result.couples.first()
                    activateCouple(first)
                    true
                }
                is CoupleRecoveryResult.ServerUnavailable -> result.keptCachedCouple
                else -> false
            }
        }
        val result = recoverCoupleFromSupabase()
        return when (result) {
            is CoupleRecoveryResult.SingleCoupleFound -> true
            is CoupleRecoveryResult.MultipleCouplesFound -> {
                // By default activate the most recent paired couple if not explicitly selected
                val first = result.couples.first()
                activateCouple(first)
                true
            }
            // Réseau / serveur indisponible : le couple enregistré reste actif (messages en cache,
            // envoi différé). Avant, l'utilisateur était renvoyé vers la création d'un couple.
            is CoupleRecoveryResult.ServerUnavailable -> result.keptCachedCouple
            else -> false
        }
    }

    fun clearCoupleCache() {
        prefs.edit().apply {
            if (isFirebaseMode()) {
                remove("fb_pairing_code")
                remove("fb_couple_id")
                remove("fb_couple_status")
                remove("fb_partner_name")
                remove("fb_user1_id")
                remove("fb_user2_id")
            } else {
                remove("pairing_code")
                remove("couple_id")
                remove("couple_status")
                remove("partner_name")
                remove("user1_id")
                remove("user2_id")
                remove("partner_1_id")
                remove("partner_2_id")
            }
            apply()
        }
        _coupleSpace.value = CoupleSpaceEntity()
    }

    fun savePairingCode(
        code: String,
        partnerName: String = "Mon Partenaire",
        coupleId: String = "",
        status: String = "waiting",
        u1Id: String = "",
        u2Id: String = ""
    ) {
        val myUserId = getCurrentUserId()
        val hasU1 = u1Id.isNotBlank() && u1Id != "null"
        val hasU2 = u2Id.isNotBlank() && u2Id != "null"
        val hasValidId = coupleId.isNotBlank()
        val isUserInCouple = (myUserId.isEmpty() || myUserId == u1Id || myUserId == u2Id)
        val isPaired = (status == "paired") && hasU1 && hasU2 && hasValidId && isUserInCouple
        val normalizedStatus = if (isPaired) "paired" else if (code.isNotEmpty()) "waiting" else "none"

        prefs.edit().apply {
            if (isFirebaseMode()) {
                putString("fb_pairing_code", code)
                putString("fb_partner_name", partnerName)
                putString("fb_couple_status", normalizedStatus)
                if (coupleId.isNotEmpty()) putString("fb_couple_id", coupleId)
                if (u1Id.isNotEmpty()) putString("fb_user1_id", u1Id)
                if (u2Id.isNotEmpty()) putString("fb_user2_id", u2Id)
            } else {
                putString("pairing_code", code)
                putString("partner_name", partnerName)
                putString("couple_status", normalizedStatus)
                if (coupleId.isNotEmpty()) {
                    putString("couple_id", coupleId)
                }
                if (u1Id.isNotEmpty()) {
                    putString("user1_id", u1Id)
                }
                if (u2Id.isNotEmpty()) {
                    putString("user2_id", u2Id)
                }
            }
            apply()
        }
        _coupleSpace.value = _coupleSpace.value.copy(
            id = coupleId.ifEmpty { _coupleSpace.value.id },
            pairingCode = code,
            partner1Id = if (u1Id.isNotEmpty()) u1Id else _coupleSpace.value.partner1Id,
            partner2Id = if (u2Id.isNotEmpty()) u2Id else _coupleSpace.value.partner2Id,
            partner2Name = partnerName,
            status = normalizedStatus
        )
    }

    fun clearSession() {
        prefs.edit().clear().apply()
        synchronized(starredIds) { starredIds.clear() }
        synchronized(hiddenIds) { hiddenIds.clear() }
        _userSettings.value = UserSettingsEntity()
        _coupleSpace.value = CoupleSpaceEntity()
        _messages.value = emptyList()
        _vaultItems.value = emptyList()
        _callLogs.value = emptyList()
        _quizItems.value = emptyList()
        _events.value = emptyList()
        _milestones.value = emptyList()
        _coupons.value = emptyList()
        _bucketList.value = emptyList()
        _truthOrDare.value = emptyList()
        _dilemmas.value = emptyList()
        _loveCapsules.value = emptyList()
    }

    fun isNetworkAvailable(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            if (cm != null) {
                val activeNetwork = cm.activeNetwork ?: return false
                val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
                capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    fun isP2PConnected(): Boolean {
        return com.example.mikayala.util.P2PSocketManager.p2pState.value is com.example.mikayala.util.P2PState.Connected
    }

    fun getCurrentUserId(): String {
        if (isFirebaseMode()) {
            return FirebaseAuthManager.currentUid()
        }
        val sessionUid = supabaseService.getCurrentSessionUid()
        val cachedUid = prefs.getString("user_id", "") ?: ""
        if (!sessionUid.isNullOrEmpty()) {
            if (sessionUid != cachedUid) {
                Log.i("MikayalaRepository", "[MIKAYALA_IDENTITY] Syncing user_id cache with auth session: old=$cachedUid -> auth=$sessionUid")
                prefs.edit().putString("user_id", sessionUid).apply()
            }
            return sessionUid
        }
        return cachedUid
    }

    fun isMessageFromMe(message: MessageEntity): Boolean {
        if (message.senderId == "me") return true
        if (message.senderId == "partner") return false

        val myUserId = getCurrentUserId()
        if (myUserId.isNotEmpty() && message.senderId == myUserId) return true
        if (isFirebaseMode()) return false

        val authUid = supabaseService.getCurrentSessionUid()
        if (!authUid.isNullOrEmpty() && message.senderId == authUid) return true

        val settingsUid = _userSettings.value.userId
        if (settingsUid.isNotEmpty() && message.senderId == settingsUid) return true

        val cachedUid = prefs.getString("user_id", "") ?: ""
        if (cachedUid.isNotEmpty() && message.senderId == cachedUid) return true

        val couple = _coupleSpace.value
        if (couple.isPaired) {
            val p1 = couple.partner1Id
            val p2 = couple.partner2Id
            val isP1 = (myUserId == p1 || authUid == p1 || settingsUid == p1 || cachedUid == p1)
            val isP2 = (myUserId == p2 || authUid == p2 || settingsUid == p2 || cachedUid == p2)
            if (isP1 && message.senderId == p1) return true
            if (isP2 && message.senderId == p2) return true
        }

        return false
    }

    fun resolveCoupleMembers(): Pair<String, String> {
        val authUid = if (isFirebaseMode()) FirebaseAuthManager.currentUid() else (supabaseService.getCurrentSessionUid() ?: getCurrentUserId())
        val cachedUid = prefs.getString("user_id", "") ?: ""
        val couple = _coupleSpace.value
        val user1 = couple.partner1Id
        val user2 = couple.partner2Id

        val myUserId = authUid
        val partnerUserId = when {
            myUserId == user1 && user2.isNotEmpty() -> user2
            myUserId == user2 && user1.isNotEmpty() -> user1
            user1.isNotEmpty() && myUserId != user1 -> user1
            user2.isNotEmpty() && myUserId != user2 -> user2
            else -> ""
        }

        Log.d("MikayalaRepository", "[MIKAYALA_IDENTITY] auth.uid=$authUid cached.user_id=$cachedUid couple.user1_id=$user1 couple.user2_id=$user2 resolved.myUserId=$myUserId resolved.partnerUserId=$partnerUserId")

        return Pair(myUserId, partnerUserId)
    }

    fun getAccessToken(): String {
        return prefs.getString("access_token", "") ?: ""
    }

    fun getPairingCode(): String {
        return prefs.getString("pairing_code", "") ?: ""
    }

    // --- Realtime Connection & Handlers ---
    fun connectRealtime() {
        val couple = _coupleSpace.value
        val (myUserId, partnerUserId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank()) return
        if (isFirebaseMode()) {
            startFirebaseListeners(couple.id)
            return
        }

        supabaseService.subscribeToMessagesRealtime(
            coupleId = couple.id,
            myUserId = myUserId,
            onInsert = { obj -> handleRealtimeMessageInsert(obj) },
            onUpdate = { obj -> handleRealtimeMessageUpdate(obj) },
            onDelete = { id -> handleRealtimeMessageDelete(id) },
            onTyping = { senderId, isTyping ->
                val currentAuthUid = getCurrentUserId()
                val isPartner = senderId.isNotEmpty() && senderId != currentAuthUid
                Log.d("MikayalaRepository", "[MIKAYALA_TYPING] senderId=$senderId currentAuthUid=$currentAuthUid isPartner=$isPartner isTyping=$isTyping")
                if (isPartner) {
                    _partnerIsTyping.value = isTyping
                    typingResetJob?.cancel()
                    if (isTyping) {
                        typingResetJob = repositoryScope.launch {
                            delay(4000)
                            _partnerIsTyping.value = false
                        }
                    }
                }
            },
            onRecording = { senderId, isRecording ->
                val currentAuthUid = getCurrentUserId()
                val isPartner = senderId.isNotEmpty() && senderId != currentAuthUid
                Log.d("MikayalaRepository", "[MIKAYALA_TYPING] senderId=$senderId currentAuthUid=$currentAuthUid isPartner=$isPartner isRecording=$isRecording")
                if (isPartner) {
                    _partnerIsRecordingAudio.value = isRecording
                    recordingResetJob?.cancel()
                    if (isRecording) {
                        recordingResetJob = repositoryScope.launch {
                            delay(6000)
                            _partnerIsRecordingAudio.value = false
                        }
                    }
                }
            },
            // Chaque (ré)abonnement : synchronisation complète pour récupérer les messages,
            // accusés et modifications survenus pendant la coupure (Realtime ne les rejoue pas).
            onSubscribed = { requestFullSync() }
        )

        // Présence publiée seulement si l'app est visible et que l'utilisateur ne la masque pas
        supabaseService.presenceTrackingEnabled =
            com.example.mikayala.util.AppForeground.isResumed && _userSettings.value.lastSeenPrivacy != "nobody"
        supabaseService.subscribeToPresenceRealtime(
            coupleId = couple.id,
            myUserId = myUserId,
            onPresenceUpdate = { list ->
                val (resolvedMy, resolvedPartner) = resolveCoupleMembers()
                val isPartnerOnline = if (resolvedPartner.isNotBlank()) {
                    list.contains(resolvedPartner)
                } else {
                    list.any { it != resolvedMy }
                }
                Log.d("MikayalaRepository", "[MIKAYALA_PRESENCE] myUserId=$resolvedMy partnerUserId=$resolvedPartner presenceUsers=$list isPartnerOnline=$isPartnerOnline")
                _isPartnerOnline.value = isPartnerOnline
            }
        )
    }

    fun disconnectRealtime() {
        stopFirebaseListeners()
        supabaseService.unsubscribeRealtime()
        _isPartnerOnline.value = false
        _partnerIsTyping.value = false
        _partnerIsRecordingAudio.value = false
    }

    fun untrackPresence() {
        supabaseService.untrackPresence()
    }

    fun onAppBackground() {
        if (isFirebaseMode()) {
            val couple = _coupleSpace.value
            val uid = FirebaseAuthManager.currentUid()
            if (couple.id.isNotBlank() && uid.isNotBlank()) {
                val isP1 = uid == couple.partner1Id
                val fields = mutableMapOf<String, Any>(
                    (if (isP1) "partner1TypingAtMs" else "partner2TypingAtMs") to 0L,
                    (if (isP1) "partner1RecordingAtMs" else "partner2RecordingAtMs") to 0L
                )
                if (_userSettings.value.lastSeenPrivacy != "nobody") {
                    fields[if (isP1) "partner1LastSeenMs" else "partner2LastSeenMs"] = System.currentTimeMillis()
                }
                repositoryScope.launch {
                    firebaseRepository.updateCoupleProfileAndMeta(couple.id, fields)
                }
            }
            return
        }
        supabaseService.untrackPresence()
        repositoryScope.launch {
            try {
                if (supabaseService.hasActiveSession() && _userSettings.value.lastSeenPrivacy != "nobody") {
                    supabaseService.touchUserActivity()
                }
            } catch (_: Exception) {}
        }
    }

    fun onAppForeground() {
        if (isFirebaseMode()) {
            val couple = _coupleSpace.value
            val uid = FirebaseAuthManager.currentUid()
            if (couple.isPaired && couple.id.isNotBlank() && uid.isNotBlank()) {
                startFirebaseListeners(couple.id)
                if (_userSettings.value.lastSeenPrivacy != "nobody") {
                    val isP1 = uid == couple.partner1Id
                    repositoryScope.launch {
                        firebaseService.touchPresence(couple.id, isP1)
                    }
                }
            }
            return
        }
        val myUserId = getCurrentUserId()
        if (_userSettings.value.lastSeenPrivacy != "nobody") supabaseService.retrackPresence(myUserId)
        lastProfilesSyncAt = 0L // statut du partenaire rafraîchi à la prochaine synchronisation
        requestFullSync()
    }

    fun sendTypingBroadcast(isTyping: Boolean) {
        if (isFirebaseMode()) {
            val couple = _coupleSpace.value
            val uid = FirebaseAuthManager.currentUid()
            if (!couple.isPaired || couple.id.isBlank() || uid.isBlank()) return
            val now = System.currentTimeMillis()
            if (isTyping && now - lastFirebaseTypingSentAt < 2_500L) return
            lastFirebaseTypingSentAt = if (isTyping) now else 0L
            val isP1 = uid == couple.partner1Id
            repositoryScope.launch { firebaseService.setTypingState(couple.id, isP1, isTyping) }
            return
        }
        val myUserId = getCurrentUserId()
        supabaseService.broadcastTyping(isTyping, myUserId)
    }

    fun sendRecordingBroadcast(isRecording: Boolean) {
        if (isFirebaseMode()) {
            val couple = _coupleSpace.value
            val uid = FirebaseAuthManager.currentUid()
            if (!couple.isPaired || couple.id.isBlank() || uid.isBlank()) return
            val now = System.currentTimeMillis()
            if (isRecording && now - lastFirebaseRecordingSentAt < 2_500L) return
            lastFirebaseRecordingSentAt = if (isRecording) now else 0L
            val isP1 = uid == couple.partner1Id
            repositoryScope.launch { firebaseService.setRecordingState(couple.id, isP1, isRecording) }
            return
        }
        val myUserId = getCurrentUserId()
        supabaseService.broadcastRecording(isRecording, myUserId)
    }

    fun retryFetchMediaUrl(messageId: String, storagePath: String) {
        fetchAndApplySignedUrl(messageId, storagePath, forceRefresh = true)
    }

    fun fetchAndApplySignedUrl(messageId: String, storagePath: String, forceRefresh: Boolean = false) {
        if (storagePath.isBlank()) return
        // Un seul calcul de lien à la fois par fichier (la synchronisation peut en demander plusieurs)
        if (!signingInFlight.add(storagePath)) return
        repositoryScope.launch {
            try {
                if (isFirebaseMode()) {
                    if (!forceRefresh) {
                        val cached = mediaUrlCache[storagePath]?.takeIf {
                            !storagePath.startsWith("supa:") || com.example.mikayala.util.SignedUrls.isUsable(it)
                        }
                        if (cached != null) {
                            _messages.update { cur -> cur.map {
                                if (it.id == messageId) it.copy(mediaUrl = cached) else it
                            } }
                            return@launch
                        }
                    }
                    val url = resolveFirebaseOrSupabaseMediaUrl(_coupleSpace.value.id, storagePath)
                    if (url != null) {
                        mediaUrlCache[storagePath] = url
                        _messages.update { cur -> cur.map {
                            if (it.id == messageId) it.copy(mediaUrl = url) else it
                        } }
                    }
                    return@launch
                }
                if (!forceRefresh) {
                    val cached = mediaUrlCache[storagePath]?.takeIf { com.example.mikayala.util.SignedUrls.isUsable(it) }
                    if (cached != null) {
                        _messages.update { cur -> cur.map {
                            if (it.id == messageId) it.copy(mediaUrl = cached) else it
                        } }
                        return@launch
                    }
                }
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] Generating signed URL for messageId=$messageId, storagePath=$storagePath, forceRefresh=$forceRefresh")
                val signed = supabaseService.getSignedMessageMediaUrl(storagePath)
                if (signed != null) {
                    mediaUrlCache[storagePath] = signed
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(mediaUrl = signed) else it
                    } }
                    Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] Successfully updated mediaUrl for messageId=$messageId")
                } else {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA_ERROR] Failed to generate signed URL for messageId=$messageId storagePath=$storagePath")
                }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "[MIKAYALA_MEDIA_ERROR] Exception in fetchAndApplySignedUrl for $messageId: ${e.message}", e)
            } finally {
                signingInFlight.remove(storagePath)
            }
        }
    }

    private fun handleRealtimeMessageInsert(obj: JSONObject) {
        val newEntity = parseMessageJson(obj) ?: return
        val myUserId = getCurrentUserId()

        Log.d("MikayalaRepository", "[MIKAYALA_REALTIME] INSERT RECEIVED id=${newEntity.id}, sender=${newEntity.senderId}, myUserId=$myUserId, type=${newEntity.type}")

        if (newEntity.senderId != myUserId && (newEntity.status == "sent" || newEntity.deliveredAt == null)) {
            repositoryScope.launch {
                // Accusé « reçu » pour CE message uniquement
                supabaseService.markMessagesDeliveredIds(_coupleSpace.value.id, listOf(newEntity.id))
            }
        }

        _messages.update { cur -> cur.let { currentList ->
            val existingIndex = currentList.indexOfFirst { it.id == newEntity.id }
            if (existingIndex >= 0) {
                currentList.toMutableList().apply { set(existingIndex, newEntity) }
            } else {
                (currentList + newEntity).sortedBy { it.createdAt }
            }
        } }
        saveLocalMessagesCache()

        if (!newEntity.storagePath.isNullOrEmpty() && newEntity.mediaUrl.isNullOrEmpty()) {
            fetchAndApplySignedUrl(newEntity.id, newEntity.storagePath)
        }
    }

    private fun handleRealtimeMessageUpdate(obj: JSONObject) {
        val updatedEntity = parseMessageJson(obj) ?: return
        Log.d("MikayalaRepository", "[MIKAYALA_REALTIME] UPDATE RECEIVED id=${updatedEntity.id}, status=${updatedEntity.status}")
        _messages.update { cur -> cur.map { local ->
            if (local.id == updatedEntity.id) {
                // Keep local valid mediaUrl if remote mediaUrl was not resolved yet
                if (updatedEntity.mediaUrl.isNullOrEmpty() && !local.mediaUrl.isNullOrEmpty()) {
                    updatedEntity.copy(mediaUrl = local.mediaUrl)
                } else {
                    updatedEntity
                }
            } else {
                local
            }
        } }
        saveLocalMessagesCache()
        if (!updatedEntity.storagePath.isNullOrEmpty() && updatedEntity.mediaUrl.isNullOrEmpty()) {
            fetchAndApplySignedUrl(updatedEntity.id, updatedEntity.storagePath)
        }
    }

    private fun handleRealtimeMessageDelete(id: String) {
        _messages.update { cur -> cur.filterNot { it.id == id } }
        saveLocalMessagesCache()
    }

    private fun parseMessageJson(obj: JSONObject): MessageEntity? {
        try {
            val id = obj.optString("id", "")
            if (id.isEmpty()) return null
            val coupleId = obj.optString("couple_id", _coupleSpace.value.id)
            val rawSenderId = obj.optString("sender_id", "")
            val myUserId = getCurrentUserId()
            val authUid = supabaseService.getCurrentSessionUid()
            val settingsUid = _userSettings.value.userId
            val cachedUid = prefs.getString("user_id", "") ?: ""

            val isSenderMe = (rawSenderId == "me") ||
                    (rawSenderId.isNotEmpty() && (rawSenderId == myUserId || (authUid != null && rawSenderId == authUid) || rawSenderId == settingsUid || rawSenderId == cachedUid)) ||
                    (_coupleSpace.value.partner1Id.isNotEmpty() && (_coupleSpace.value.partner1Id == myUserId || _coupleSpace.value.partner1Id == authUid) && rawSenderId == _coupleSpace.value.partner1Id) ||
                    (_coupleSpace.value.partner2Id.isNotEmpty() && (_coupleSpace.value.partner2Id == myUserId || _coupleSpace.value.partner2Id == authUid) && rawSenderId == _coupleSpace.value.partner2Id)

            val senderId = if (isSenderMe) (if (myUserId.isNotEmpty()) myUserId else "me") else rawSenderId
            val partnerId = if (_coupleSpace.value.partner1Id == myUserId) _coupleSpace.value.partner2Id else _coupleSpace.value.partner1Id
            val receiverId = if (isSenderMe) partnerId else myUserId

            // Type réel éventuellement conservé par étiquette invisible (base limitée aux types de base)
            val (taggedType, storedContent) = com.example.mikayala.util.MessageTypeTag.decode(obj.optString("content", ""))
            // Message chiffré de bout en bout : déchiffré ici, sur le téléphone (le serveur ne voit que du chiffré)
            val content = if (com.example.mikayala.util.E2ECrypto.isEncrypted(storedContent))
                com.example.mikayala.util.E2ECrypto.decryptForDisplay(storedContent) else storedContent
            val type = taggedType ?: obj.optString("message_type", obj.optString("type", "text"))

            val storagePath = obj.optString("storage_path", "").ifEmpty { null }
            var mediaUrl = obj.optString("media_url", "").ifEmpty { null }

            if (!storagePath.isNullOrEmpty()) {
                val cached = mediaUrlCache[storagePath]?.takeIf { com.example.mikayala.util.SignedUrls.isUsable(it) }
                if (cached != null) {
                    mediaUrl = cached
                } else if (mediaUrl.isNullOrEmpty() || mediaUrl.contains("/storage/v1/object/public/messages-media/") ||
                    !com.example.mikayala.util.SignedUrls.isUsable(mediaUrl)) {
                    // Lien absent, public (bucket privé) ou EXPIRÉ (signé 7 jours à l'envoi) : nouveau lien
                    mediaUrl = null
                    fetchAndApplySignedUrl(id, storagePath)
                } else if (mediaUrl.startsWith("http")) {
                    mediaUrlCache[storagePath] = mediaUrl
                }
            }

            val duration = if (obj.has("audio_duration")) obj.optInt("audio_duration", 0) else obj.optInt("duration", 0)

            val createdAt = when {
                obj.has("created_at") && obj.optLong("created_at", 0L) > 0L -> obj.optLong("created_at")
                obj.has("created_at") -> parseTimestamp(obj.optString("created_at")) ?: System.currentTimeMillis()
                else -> System.currentTimeMillis()
            }
            val editedAt = if (obj.has("edited_at") && !obj.isNull("edited_at")) {
                obj.optLong("edited_at", 0L).takeIf { it > 0L } ?: parseTimestamp(obj.optString("edited_at"))
            } else null

            val deliveredAtRaw = obj.optString("delivered_at", "null")
            val readAtRaw = obj.optString("read_at", "null")
            val parsedDeliveredAt = parseTimestamp(if (deliveredAtRaw != "null" && deliveredAtRaw.isNotEmpty()) deliveredAtRaw else null)
            val parsedReadAt = parseTimestamp(if (readAtRaw != "null" && readAtRaw.isNotEmpty()) readAtRaw else null)

            val status = when {
                parsedReadAt != null || (readAtRaw != "null" && readAtRaw.isNotEmpty()) -> "read"
                parsedDeliveredAt != null || (deliveredAtRaw != "null" && deliveredAtRaw.isNotEmpty()) -> "delivered"
                else -> obj.optString("status", "sent")
            }

            val isViewOnce = obj.optBoolean("is_ephemeral", obj.optBoolean("is_view_once", false))
            val expiresAt: Long? = when {
                !obj.has("expires_at") || obj.isNull("expires_at") -> null
                obj.optLong("expires_at", 0L) > 0L -> obj.optLong("expires_at")
                else -> parseTimestamp(obj.optString("expires_at"))
            }
            val isViewed = obj.optBoolean("is_viewed", false)
            // Favoris et « supprimé pour moi » : propres à ce téléphone
            val isStarred = synchronized(starredIds) { id in starredIds }
            val isPinned = obj.optBoolean("is_pinned", false)
            val isDeletedForEveryone = obj.optBoolean("is_deleted_for_everyone", obj.optBoolean("deleted_for_everyone", false))
            val deletedForArray = obj.optJSONArray("deleted_for")
            val deletedForList = (if (deletedForArray != null) {
                (0 until deletedForArray.length()).map { deletedForArray.getString(it) }
            } else emptyList<String>()).let { list ->
                if (synchronized(hiddenIds) { id in hiddenIds } && myUserId.isNotEmpty()) (list + myUserId).distinct() else list
            }
            val reactions = when {
                obj.has("reactions") && !obj.isNull("reactions") -> {
                    val r = obj.opt("reactions")
                    when (r) {
                        is JSONObject -> r.toString()
                        is String -> if (r.isBlank()) "{}" else r
                        else -> r?.toString() ?: "{}"
                    }
                }
                else -> "{}"
            }
            val replyToId = obj.optString("reply_to_id", "").ifEmpty { null }?.takeIf { it != "null" }
            // Aperçu de la réponse : colonnes souvent absentes du serveur → retrouvé depuis le message cité
            val quoted = replyToId?.let { rid -> _messages.value.firstOrNull { it.id == rid } }
            val replyToSender = obj.optString("reply_to_sender", "").ifEmpty { null }?.takeIf { it != "null" }
                ?: quoted?.let { q -> if (isMessageFromMe(q)) "Vous" else (_userSettings.value.partnerNickname.ifBlank { "Partenaire" }) }
            val replyToContent = obj.optString("reply_to_content", "").ifEmpty { null }?.takeIf { it != "null" }
                ?: quoted?.content

            return MessageEntity(
                id = id,
                coupleId = coupleId,
                senderId = senderId,
                receiverId = receiverId,
                content = if (isDeletedForEveryone) "Ce message a été supprimé" else content,
                type = type,
                mediaUrl = mediaUrl,
                storagePath = storagePath,
                thumbnailUrl = null,
                duration = duration,
                createdAt = createdAt,
                editedAt = editedAt,
                status = status,
                deliveredAt = parsedDeliveredAt,
                readAt = parsedReadAt,
                isViewOnce = isViewOnce,
                isViewed = isViewed,
                expiresAt = expiresAt,
                isStarred = isStarred,
                isPinned = isPinned,
                isDeletedForEveryone = isDeletedForEveryone,
                deletedFor = deletedForList,
                reactions = reactions,
                replyToId = replyToId,
                replyToSender = replyToSender,
                replyToContent = replyToContent
            )
        } catch (e: Exception) {
            Log.e("MikayalaRepository", "Error parsing message json: ${e.message}")
            return null
        }
    }

    // --- Copie locale des médias envoyés : aperçu immédiat + renvoi automatique après un échec ---
    private fun saveOutgoingCopy(messageId: String, bytes: ByteArray, ext: String): String? = try {
        val dir = File(context.filesDir, "outgoing_media").apply { mkdirs() }
        val f = File(dir, "$messageId.$ext")
        f.writeBytes(bytes)
        f.absolutePath
    } catch (e: Exception) {
        Log.w("MikayalaRepository", "Copie locale impossible pour $messageId: ${e.message}")
        null
    }

    private fun deleteOutgoingCopy(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val f = File(path)
            if (f.parentFile?.name == "outgoing_media") f.delete()
        } catch (_: Exception) {}
    }

    private fun beginOutgoing(msg: MessageEntity) {
        outgoingInFlight[msg.id] = System.currentTimeMillis()
        _messages.update { cur -> if (cur.any { it.id == msg.id }) cur else cur + msg }
    }

    private fun endOutgoing(id: String) { outgoingInFlight.remove(id) }

    /** Un envoi média long (vidéo) reste protégé 5 minutes, ensuite la synchronisation peut reprendre la main. */
    private fun isOutgoingInFlight(id: String): Boolean {
        val started = outgoingInFlight[id] ?: return false
        if (System.currentTimeMillis() - started > 5 * 60_000L) { outgoingInFlight.remove(id); return false }
        return true
    }

    // --- Message Actions (Real Couple Checked & Supabase Synced) ---
    fun sendMessage(
        content: String,
        type: String = "text",
        mediaUrl: String? = null,
        duration: Int = 0,
        isViewOnce: Boolean = false,
        replyToId: String? = null,
        replyToSender: String? = null,
        replyToContent: String? = null
    ) {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) {
            Log.w("MikayalaRepository", "[MIKAYALA_IDENTITY] Cannot send message: unverified identity or couple not paired. myUserId=$myUserId partnerId=$partnerId")
            return
        }

        val coupleId = couple.id
        val messageUuid = UUID.randomUUID().toString()
        val hasNetwork = isNetworkAvailable()
        val hasP2P = isP2PConnected()

        // Status is 'pending' ONLY when device has NO internet AND NO P2P connection
        val initialStatus = if (!hasNetwork && !hasP2P) "pending" else "sent"

        val pendingMsg = MessageEntity(
            id = messageUuid,
            coupleId = coupleId,
            senderId = myUserId,
            receiverId = partnerId,
            content = content,
            type = type,
            mediaUrl = mediaUrl,
            duration = duration,
            createdAt = System.currentTimeMillis(),
            status = initialStatus,
            isViewOnce = isViewOnce,
            replyToId = replyToId,
            replyToSender = replyToSender,
            replyToContent = replyToContent
        )
        beginOutgoing(pendingMsg)
        saveLocalMessagesCache()
        Log.d("MikayalaRepository", "[MIKAYALA_MESSAGE] Message added locally: id=$messageUuid status=$initialStatus hasNetwork=$hasNetwork hasP2P=$hasP2P")

        // If connected via P2P Direct, send over P2P socket
        if (hasP2P && type != "call_event") {
            com.example.mikayala.util.P2PSocketManager.sendMessageWithId(context, messageUuid, content)
            // Sans Internet : à publier sur Supabase dès le retour du réseau
            if (!hasNetwork) markP2PUnsynced(messageUuid)
        }

        // Hors ligne : pas d'envoi en cours, la synchronisation le renverra dès le retour d'Internet
        if (!hasNetwork) endOutgoing(messageUuid)

        // If connected to internet, post to active backend
        if (hasNetwork) {
            repositoryScope.launch {
                if (isFirebaseMode()) {
                    val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    val res = firebaseRepository.sendMessage(
                        messageId = messageUuid,
                        coupleId = coupleId,
                        memberUids = memberUids,
                        receiverId = partnerId,
                        content = content,
                        type = type,
                        mediaUrl = mediaUrl,
                        duration = duration,
                        isViewOnce = isViewOnce,
                        replyToId = replyToId,
                        replyToSender = replyToSender,
                        replyToContent = replyToContent
                    )
                    endOutgoing(messageUuid)
                    if (res.isFailure) {
                        _messages.update { cur -> cur.map { if (it.id == messageUuid) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit("Envoi Firebase échoué : ${res.exceptionOrNull()?.message ?: "erreur réseau"}")
                    } else {
                        // Seuls ces types sont acceptés par le serveur de notifications : les autres
                        // (jeux, position, document…) étaient refusés et n'arrivaient jamais.
                        if (type != "call_event") {
                            val pushType = if (type in setOf("audio", "image", "video")) type else "chat_message"
                            notifyPartnerAfterInsert(pushType, pushPreviewFor(type, content), messageUuid)
                        }
                    }
                    return@launch
                }
                val success = try { supabaseService.postMessageEntity(pendingMsg) } finally { endOutgoing(messageUuid) }
                Log.d("MikayalaRepository", "[MIKAYALA_MESSAGE] postMessageEntity result=$success for ID $messageUuid")
                if (success) {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageUuid && (it.status == "pending" || it.status == "failed")) it.copy(status = "sent") else it
                    } }
                    if (type != "call_event") notifyPartnerAfterInsert("chat_message", pushPreviewFor(type, pendingMsg.content), messageUuid)
                } else {
                    // Avant : le message restait affiché « envoyé » (statut initial "sent") alors qu'il
                    // n'était pas sur le serveur, et la synchronisation ne le renvoyait jamais → perdu.
                    Log.e("MikayalaRepository", "[MIKAYALA_MESSAGE] INSERT FAILED for ID $messageUuid -> pending, renvoi automatique")
                    _messages.update { cur -> cur.map {
                        if (it.id == messageUuid && it.status == "sent") it.copy(status = "pending") else it
                    } }
                }
                saveLocalMessagesCache()
            }
        }
    }

    fun sendVoiceNote(filePath: String, durationSeconds: Int) {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) {
            Log.e("MikayalaRepository", "[MIKAYALA_IDENTITY] Cannot send voice note: identity not resolved. myUserId=$myUserId")
            return
        }
        val coupleId = couple.id

        Log.d("MikayalaRepository", "[MIKAYALA_AUDIO] RECORDING FINISHED path=$filePath duration=$durationSeconds myUserId=$myUserId")

        repositoryScope.launch {
            var dedicatedFile: File? = null
            try {
                val file = File(filePath)
                if (!file.exists() || file.length() == 0L) {
                    Log.e("MikayalaRepository", "[MIKAYALA_AUDIO] Voice note file missing or empty: $filePath")
                    return@launch
                }

                // 1. Sauvegarde une copie locale sécurisée dans le stockage dédié Mikayala
                dedicatedFile = com.example.mikayala.util.MikayalaMediaStorage.saveVoiceNoteToDedicatedFolder(context, file)
                val playableLocalPath = dedicatedFile?.absolutePath ?: file.absolutePath

                val fileSize = file.length()
                val bytes = file.readBytes()
                val messageId = UUID.randomUUID().toString()
                val storagePath = "$coupleId/audio/$messageId.m4a"
                val hasNetwork = isNetworkAvailable()

                // Statut initial honnête : TOUJOURS "pending" tant que la confirmation serveur ou P2P n'est pas acquise
                val pendingMsg = MessageEntity(
                    id = messageId,
                    coupleId = coupleId,
                    senderId = myUserId,
                    receiverId = partnerId,
                    content = "Message vocal 🎙️",
                    type = "audio",
                    mediaUrl = playableLocalPath,
                    storagePath = storagePath,
                    duration = durationSeconds.coerceAtLeast(1),
                    createdAt = System.currentTimeMillis(),
                    status = "pending"
                )
                beginOutgoing(pendingMsg)
                if (!isFirebaseMode()) saveLocalMessagesCache()

                if (isFirebaseMode()) {
                    val uploadRes = uploadFirebaseOrSupabaseMedia(coupleId, storagePath, bytes, "audio/mp4")
                    val (storedPath, downloadUrl) = uploadRes.getOrNull() ?: run {
                        endOutgoing(messageId)
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Envoi vocal échoué.")
                        return@launch
                    }
                    mediaUrlCache[storedPath] = downloadUrl
                    val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    val insertRes = firebaseRepository.sendMessage(
                        messageId = messageId,
                        coupleId = coupleId,
                        memberUids = memberUids,
                        receiverId = partnerId,
                        content = pendingMsg.content,
                        type = "audio",
                        mediaUrl = downloadUrl,
                        storagePath = storedPath,
                        duration = pendingMsg.duration
                    )
                    endOutgoing(messageId)
                    if (insertRes.isSuccess) {
                        _messages.update { cur -> cur.map {
                            if (it.id == messageId) it.copy(status = "sent", mediaUrl = downloadUrl, storagePath = storedPath) else it
                        } }
                        notifyPartnerAfterInsert("audio", "🎤 Note vocale reçue", messageId)
                    } else {
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit("Envoi vocal Firestore échoué : ${insertRes.exceptionOrNull()?.message ?: "erreur"}")
                    }
                    return@launch
                }

                // 3. Envoi via Supabase si réseau disponible
                if (hasNetwork) {
                    Log.d("MikayalaRepository", "[MIKAYALA_AUDIO] UPLOAD START storagePath=$storagePath size=$fileSize bytes")
                    val uploadedPath = supabaseService.uploadMessageMedia(coupleId, storagePath, bytes, "audio/mp4")
                    val uploadSuccess = uploadedPath != null
                    Log.d("MikayalaRepository", "[MIKAYALA_AUDIO] UPLOAD RESULT=$uploadSuccess storagePath=$storagePath")

                    if (uploadSuccess) {
                        val signedUrl = supabaseService.getSignedMessageMediaUrl(storagePath)
                        if (signedUrl != null) {
                            mediaUrlCache[storagePath] = signedUrl
                        }
                        val finalMediaUrl = signedUrl ?: playableLocalPath
                        val msgToPost = pendingMsg.copy(
                            status = "sent",
                            mediaUrl = finalMediaUrl,
                            storagePath = storagePath
                        )

                        val insertSuccess = supabaseService.postMessageEntity(msgToPost, storagePath = storagePath)
                        if (insertSuccess) {
                            _messages.update { cur -> cur.map {
                                if (it.id == messageId) it.copy(status = "sent", mediaUrl = finalMediaUrl, storagePath = storagePath) else it
                            } }
                            Log.d("MikayalaRepository", "[MIKAYALA_AUDIO] Voice note $messageId successfully sent and confirmed!")
                            notifyPartnerAfterInsert("audio", "🎤 Note vocale reçue", messageId)
                        } else {
                            Log.w("MikayalaRepository", "[MIKAYALA_AUDIO] Message insert pending for $messageId - will retry on reconnect")
                        }
                    } else {
                        Log.w("MikayalaRepository", "[MIKAYALA_AUDIO] Media upload failed for $messageId - status remains pending")
                    }
                    saveLocalMessagesCache()
                }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "[MIKAYALA_AUDIO] Exception in sendVoiceNote: ${e.message}", e)
            } finally {
                // Nettoyage sécurisé : ne supprimer que le fichier cache temporaire initial, jamais la copie dédiée locale
                try {
                    val temp = File(filePath)
                    if (temp.exists() &&
                        temp.absolutePath != dedicatedFile?.absolutePath &&
                        (temp.parentFile?.absolutePath == context.cacheDir.absolutePath ||
                         temp.name.startsWith("voice_note_") || temp.name.startsWith("vocal_"))
                    ) {
                        temp.delete()
                    }
                } catch (ignored: Exception) {}
            }
        }
    }

    fun sendEditedImageMedia(webpBytes: ByteArray, caption: String = "", isViewOnce: Boolean = false) {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) return
        val coupleId = couple.id

        Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] Sending edited WebP photo: ${webpBytes.size} bytes, caption='$caption', viewOnce=$isViewOnce")

        repositoryScope.launch {
            try {
                val messageId = UUID.randomUUID().toString()
                val storagePath = "$coupleId/photos/$messageId.webp"

                val contentText = when {
                    caption.isNotBlank() -> caption
                    isViewOnce -> "Photo éphémère 📸"
                    else -> "Photo partagée 🖼️"
                }

                val localCopy = saveOutgoingCopy(messageId, webpBytes, "webp")
                val pendingMsg = MessageEntity(
                    id = messageId,
                    coupleId = coupleId,
                    senderId = myUserId,
                    receiverId = partnerId,
                    content = contentText,
                    type = "image",
                    mediaUrl = localCopy,
                    storagePath = storagePath,
                    isViewOnce = isViewOnce,
                    createdAt = System.currentTimeMillis(),
                    status = "pending"
                )
                beginOutgoing(pendingMsg)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=image storagePath=$storagePath UPLOAD START")

                if (isFirebaseMode()) {
                    val uploadRes = uploadFirebaseOrSupabaseMedia(coupleId, storagePath, webpBytes, "image/webp")
                    val (storedPath, downloadUrl) = uploadRes.getOrNull() ?: run {
                        endOutgoing(messageId)
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Envoi photo échoué.")
                        return@launch
                    }
                    mediaUrlCache[storedPath] = downloadUrl
                    val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    val insertRes = firebaseRepository.sendMessage(
                        messageId = messageId,
                        coupleId = coupleId,
                        memberUids = memberUids,
                        receiverId = partnerId,
                        content = contentText,
                        type = "image",
                        mediaUrl = downloadUrl,
                        storagePath = storedPath,
                        isViewOnce = isViewOnce
                    )
                    endOutgoing(messageId)
                    if (insertRes.isSuccess) {
                        _messages.update { cur -> cur.map {
                            if (it.id == messageId) it.copy(status = "sent", mediaUrl = downloadUrl, storagePath = storedPath) else it
                        } }
                        deleteOutgoingCopy(localCopy)
                        notifyPartnerAfterInsert("image", contentText, messageId)
                    } else {
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit("Envoi photo Firestore échoué.")
                    }
                    return@launch
                }

                val uploadedPath = supabaseService.uploadMessageMedia(coupleId, storagePath, webpBytes, "image/webp")
                val uploadSuccess = uploadedPath != null
                if (!uploadSuccess) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=image storagePath=$storagePath uploadResult=false - marking as failed")
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed") else it
                    } }
                    return@launch
                }

                val signedUrl = supabaseService.getSignedMessageMediaUrl(storagePath)
                if (signedUrl != null) {
                    mediaUrlCache[storagePath] = signedUrl
                }
                val updatedPending = pendingMsg.copy(mediaUrl = signedUrl, storagePath = storagePath)

                val insertSuccess = supabaseService.postMessageEntity(updatedPending, storagePath = storagePath)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=image storagePath=$storagePath uploadResult=true signedUrl=${signedUrl != null} insertResult=$insertSuccess")

                if (insertSuccess) {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "sent", mediaUrl = signedUrl ?: localCopy, storagePath = storagePath) else it
                    } }
                    if (signedUrl != null) deleteOutgoingCopy(localCopy)
                    notifyPartnerAfterInsert("image", contentText, messageId)
                } else {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed", mediaUrl = localCopy ?: signedUrl, storagePath = storagePath) else it
                    } }
                }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] Failed to send edited image media: ${e.message}", e)
            }
        }
    }

    fun sendEditedVideoMedia(videoFile: File, caption: String = "") {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) return
        val coupleId = couple.id

        Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] Sending edited video file: ${videoFile.absolutePath}, size=${videoFile.length()} bytes")

        repositoryScope.launch {
            try {
                if (!videoFile.exists() || videoFile.length() <= 0L) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] Video file is empty or does not exist")
                    return@launch
                }

                val bytes = withContext(Dispatchers.IO) {
                    videoFile.readBytes()
                }

                val messageId = UUID.randomUUID().toString()
                val storagePath = "$coupleId/video/$messageId.mp4"
                val contentText = if (caption.isNotBlank()) caption else "Vidéo partagée 🎬"

                val pendingMsg = MessageEntity(
                    id = messageId,
                    coupleId = coupleId,
                    senderId = myUserId,
                    receiverId = partnerId,
                    content = contentText,
                    type = "video",
                    mediaUrl = videoFile.absolutePath,
                    storagePath = storagePath,
                    createdAt = System.currentTimeMillis(),
                    status = "pending"
                )
                beginOutgoing(pendingMsg)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=video storagePath=$storagePath UPLOAD START")

                if (isFirebaseMode()) {
                    val uploadRes = uploadFirebaseOrSupabaseMedia(coupleId, storagePath, bytes, "video/mp4")
                    val (storedPath, downloadUrl) = uploadRes.getOrNull() ?: run {
                        endOutgoing(messageId)
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Envoi vidéo échoué.")
                        return@launch
                    }
                    mediaUrlCache[storedPath] = downloadUrl
                    val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    val insertRes = firebaseRepository.sendMessage(
                        messageId = messageId,
                        coupleId = coupleId,
                        memberUids = memberUids,
                        receiverId = partnerId,
                        content = contentText,
                        type = "video",
                        mediaUrl = downloadUrl,
                        storagePath = storedPath
                    )
                    endOutgoing(messageId)
                    if (insertRes.isSuccess) {
                        _messages.update { cur -> cur.map {
                            if (it.id == messageId) it.copy(status = "sent", mediaUrl = downloadUrl, storagePath = storedPath) else it
                        } }
                        notifyPartnerAfterInsert("video", contentText, messageId)
                        try { videoFile.delete() } catch (_: Exception) {}
                    } else {
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit("Envoi vidéo Firestore échoué.")
                    }
                    return@launch
                }

                val uploadedPath = supabaseService.uploadMessageMedia(coupleId, storagePath, bytes, "video/mp4")
                val uploadSuccess = uploadedPath != null
                if (!uploadSuccess) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=video storagePath=$storagePath uploadResult=false - marking as failed")
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed") else it
                    } }
                    return@launch
                }

                val signedUrl = supabaseService.getSignedMessageMediaUrl(storagePath)
                if (signedUrl != null) {
                    mediaUrlCache[storagePath] = signedUrl
                }
                val updatedPending = pendingMsg.copy(mediaUrl = signedUrl, storagePath = storagePath)

                val insertSuccess = supabaseService.postMessageEntity(updatedPending, storagePath = storagePath)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=video storagePath=$storagePath uploadResult=true signedUrl=${signedUrl != null} insertResult=$insertSuccess")

                if (insertSuccess) {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "sent", mediaUrl = signedUrl ?: videoFile.absolutePath, storagePath = storagePath) else it
                    } }
                    notifyPartnerAfterInsert("video", contentText, messageId)
                    if (signedUrl != null) try { videoFile.delete() } catch (_: Exception) {}
                } else {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed", mediaUrl = videoFile.absolutePath, storagePath = storagePath) else it
                    } }
                }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] Failed to send edited video media: ${e.message}", e)
            }
        }
    }

    fun sendImageMedia(uri: Uri, isViewOnce: Boolean = false) {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) return
        val coupleId = couple.id

        Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] PICKED uri=$uri, viewOnce=$isViewOnce")

        repositoryScope.launch {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                val originalBitmap = android.graphics.BitmapFactory.decodeStream(inputStream)
                inputStream?.close()

                if (originalBitmap == null) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] Failed to decode image from uri: $uri")
                    return@launch
                }

                val stream = ByteArrayOutputStream()
                val compressFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val (toSend, quality) = preparePhotoForUpload(originalBitmap)
                toSend.compress(compressFormat, quality, stream)
                val bytes = stream.toByteArray()
                if (toSend !== originalBitmap) toSend.recycle()
                originalBitmap.recycle()

                if (bytes.isEmpty()) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] WebP compression produced 0 bytes")
                    return@launch
                }

                val messageId = UUID.randomUUID().toString()
                val storagePath = "$coupleId/photos/$messageId.webp"

                val contentText = if (isViewOnce) "Photo éphémère 📸" else "Photo partagée 🖼️"
                val localCopy = saveOutgoingCopy(messageId, bytes, "webp")
                val pendingMsg = MessageEntity(
                    id = messageId,
                    coupleId = coupleId,
                    senderId = myUserId,
                    receiverId = partnerId,
                    content = contentText,
                    type = "image",
                    mediaUrl = localCopy,
                    storagePath = storagePath,
                    isViewOnce = isViewOnce,
                    createdAt = System.currentTimeMillis(),
                    status = "pending"
                )
                beginOutgoing(pendingMsg)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=image storagePath=$storagePath UPLOAD START")

                if (isFirebaseMode()) {
                    val uploadRes = uploadFirebaseOrSupabaseMedia(coupleId, storagePath, bytes, "image/webp")
                    val (storedPath, downloadUrl) = uploadRes.getOrNull() ?: run {
                        endOutgoing(messageId)
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Envoi photo échoué.")
                        return@launch
                    }
                    mediaUrlCache[storedPath] = downloadUrl
                    val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    val insertRes = firebaseRepository.sendMessage(
                        messageId = messageId,
                        coupleId = coupleId,
                        memberUids = memberUids,
                        receiverId = partnerId,
                        content = contentText,
                        type = "image",
                        mediaUrl = downloadUrl,
                        storagePath = storedPath,
                        isViewOnce = isViewOnce
                    )
                    endOutgoing(messageId)
                    if (insertRes.isSuccess) {
                        _messages.update { cur -> cur.map {
                            if (it.id == messageId) it.copy(status = "sent", mediaUrl = downloadUrl, storagePath = storedPath) else it
                        } }
                        deleteOutgoingCopy(localCopy)
                        notifyPartnerAfterInsert("image", contentText, messageId)
                    } else {
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit("Envoi photo Firestore échoué.")
                    }
                    return@launch
                }

                val uploadedPath = supabaseService.uploadMessageMedia(coupleId, storagePath, bytes, "image/webp")
                val uploadSuccess = uploadedPath != null
                if (!uploadSuccess) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=image storagePath=$storagePath uploadResult=false - marking as failed")
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed") else it
                    } }
                    return@launch
                }

                val signedUrl = supabaseService.getSignedMessageMediaUrl(storagePath)
                if (signedUrl != null) {
                    mediaUrlCache[storagePath] = signedUrl
                }
                val updatedPending = pendingMsg.copy(mediaUrl = signedUrl, storagePath = storagePath)

                val insertSuccess = supabaseService.postMessageEntity(updatedPending, storagePath = storagePath)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=image storagePath=$storagePath uploadResult=true signedUrl=${signedUrl != null} insertResult=$insertSuccess")

                if (insertSuccess) {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "sent", mediaUrl = signedUrl ?: localCopy, storagePath = storagePath) else it
                    } }
                    if (signedUrl != null) deleteOutgoingCopy(localCopy)
                    notifyPartnerAfterInsert("image", contentText, messageId)
                } else {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed", mediaUrl = localCopy ?: signedUrl, storagePath = storagePath) else it
                    } }
                }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] Failed to send image media: ${e.message}", e)
            }
        }
    }

    fun sendCameraPhoto(bitmap: Bitmap, isViewOnce: Boolean = false) {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) return
        val coupleId = couple.id

        Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] CAMERA CAPTURED bitmap ${bitmap.width}x${bitmap.height}")

        repositoryScope.launch {
            try {
                val stream = ByteArrayOutputStream()
                val compressFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                val (toSend, quality) = preparePhotoForUpload(bitmap)
                toSend.compress(compressFormat, quality, stream)
                val bytes = stream.toByteArray()
                if (toSend !== bitmap) toSend.recycle()

                val messageId = UUID.randomUUID().toString()
                val storagePath = "$coupleId/photos/$messageId.webp"

                val contentText = if (isViewOnce) "Photo instantanée éphémère 📸" else "Photo instantanée 📸"
                val localCopy = saveOutgoingCopy(messageId, bytes, "webp")
                val pendingMsg = MessageEntity(
                    id = messageId,
                    coupleId = coupleId,
                    senderId = myUserId,
                    receiverId = partnerId,
                    content = contentText,
                    type = "image",
                    mediaUrl = localCopy,
                    storagePath = storagePath,
                    isViewOnce = isViewOnce,
                    createdAt = System.currentTimeMillis(),
                    status = "pending"
                )
                beginOutgoing(pendingMsg)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=camera_photo storagePath=$storagePath UPLOAD START")

                if (isFirebaseMode()) {
                    val uploadRes = uploadFirebaseOrSupabaseMedia(coupleId, storagePath, bytes, "image/webp")
                    val (storedPath, downloadUrl) = uploadRes.getOrNull() ?: run {
                        endOutgoing(messageId)
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Envoi photo échoué.")
                        return@launch
                    }
                    mediaUrlCache[storedPath] = downloadUrl
                    val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    val insertRes = firebaseRepository.sendMessage(
                        messageId = messageId,
                        coupleId = coupleId,
                        memberUids = memberUids,
                        receiverId = partnerId,
                        content = contentText,
                        type = "image",
                        mediaUrl = downloadUrl,
                        storagePath = storedPath,
                        isViewOnce = isViewOnce
                    )
                    endOutgoing(messageId)
                    if (insertRes.isSuccess) {
                        _messages.update { cur -> cur.map {
                            if (it.id == messageId) it.copy(status = "sent", mediaUrl = downloadUrl, storagePath = storedPath) else it
                        } }
                        deleteOutgoingCopy(localCopy)
                        notifyPartnerAfterInsert("image", contentText, messageId)
                    } else {
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit("Envoi photo Firestore échoué.")
                    }
                    return@launch
                }

                val uploadedPath = supabaseService.uploadMessageMedia(coupleId, storagePath, bytes, "image/webp")
                val uploadSuccess = uploadedPath != null
                if (!uploadSuccess) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=camera_photo storagePath=$storagePath uploadResult=false - marking as failed")
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed") else it
                    } }
                    return@launch
                }

                val signedUrl = supabaseService.getSignedMessageMediaUrl(storagePath)
                if (signedUrl != null) {
                    mediaUrlCache[storagePath] = signedUrl
                }
                val updatedPending = pendingMsg.copy(mediaUrl = signedUrl, storagePath = storagePath)

                val insertSuccess = supabaseService.postMessageEntity(updatedPending, storagePath = storagePath)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=camera_photo storagePath=$storagePath uploadResult=true signedUrl=${signedUrl != null} insertResult=$insertSuccess")

                if (insertSuccess) {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "sent", mediaUrl = signedUrl ?: localCopy, storagePath = storagePath) else it
                    } }
                    if (signedUrl != null) deleteOutgoingCopy(localCopy)
                    notifyPartnerAfterInsert("image", contentText, messageId)
                } else {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed", mediaUrl = localCopy ?: signedUrl, storagePath = storagePath) else it
                    } }
                }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] Failed to send camera photo: ${e.message}", e)
            }
        }
    }

    fun sendVideoMedia(uri: Uri) {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) return
        val coupleId = couple.id

        Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] PICKED uri=$uri")

        repositoryScope.launch {
            try {
                val mimeType = context.contentResolver.getType(uri) ?: "video/mp4"
                if (mimeType.contains("mkv") || mimeType.contains("3gp")) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] Unsupported format: $mimeType. Only MP4 is accepted.")
                    return@launch
                }

                val inputStream = context.contentResolver.openInputStream(uri)
                val bytes = inputStream?.readBytes()
                inputStream?.close()

                if (bytes == null || bytes.isEmpty()) return@launch

                val messageId = UUID.randomUUID().toString()
                val storagePath = "$coupleId/video/$messageId.mp4"

                val localCopy = saveOutgoingCopy(messageId, bytes, "mp4")
                val pendingMsg = MessageEntity(
                    id = messageId,
                    coupleId = coupleId,
                    senderId = myUserId,
                    receiverId = partnerId,
                    content = "Vidéo partagée 🎬",
                    type = "video",
                    mediaUrl = localCopy,
                    storagePath = storagePath,
                    createdAt = System.currentTimeMillis(),
                    status = "pending"
                )
                beginOutgoing(pendingMsg)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=video storagePath=$storagePath UPLOAD START")

                if (isFirebaseMode()) {
                    val uploadRes = uploadFirebaseOrSupabaseMedia(coupleId, storagePath, bytes, "video/mp4")
                    val (storedPath, downloadUrl) = uploadRes.getOrNull() ?: run {
                        endOutgoing(messageId)
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Envoi vidéo échoué.")
                        return@launch
                    }
                    mediaUrlCache[storedPath] = downloadUrl
                    val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    val insertRes = firebaseRepository.sendMessage(
                        messageId = messageId,
                        coupleId = coupleId,
                        memberUids = memberUids,
                        receiverId = partnerId,
                        content = pendingMsg.content,
                        type = "video",
                        mediaUrl = downloadUrl,
                        storagePath = storedPath
                    )
                    endOutgoing(messageId)
                    if (insertRes.isSuccess) {
                        _messages.update { cur -> cur.map {
                            if (it.id == messageId) it.copy(status = "sent", mediaUrl = downloadUrl, storagePath = storedPath) else it
                        } }
                        deleteOutgoingCopy(localCopy)
                        notifyPartnerAfterInsert("video", pendingMsg.content, messageId)
                    } else {
                        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(status = "failed") else it } }
                        _actionErrors.tryEmit("Envoi vidéo Firestore échoué.")
                    }
                    return@launch
                }

                val uploadedPath = supabaseService.uploadMessageMedia(coupleId, storagePath, bytes, "video/mp4")
                val uploadSuccess = uploadedPath != null
                if (!uploadSuccess) {
                    Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=video storagePath=$storagePath uploadResult=false - marking as failed")
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed") else it
                    } }
                    return@launch
                }

                val signedUrl = supabaseService.getSignedMessageMediaUrl(storagePath)
                if (signedUrl != null) {
                    mediaUrlCache[storagePath] = signedUrl
                }
                val updatedPending = pendingMsg.copy(mediaUrl = signedUrl, storagePath = storagePath)

                val insertSuccess = supabaseService.postMessageEntity(updatedPending, storagePath = storagePath)
                Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] messageId=$messageId type=video storagePath=$storagePath uploadResult=true signedUrl=${signedUrl != null} insertResult=$insertSuccess")

                if (insertSuccess) {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "sent", mediaUrl = signedUrl ?: localCopy, storagePath = storagePath) else it
                    } }
                    if (signedUrl != null) deleteOutgoingCopy(localCopy)
                    notifyPartnerAfterInsert("video", pendingMsg.content, messageId)
                } else {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(status = "failed", mediaUrl = localCopy ?: signedUrl, storagePath = storagePath) else it
                    } }
                }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "[MIKAYALA_MEDIA] Failed to send video media: ${e.message}", e)
            }
        }
    }

    fun sendDocumentMedia(uri: Uri, fileName: String) {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) return
        repositoryScope.launch {
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                val bytes = inputStream?.readBytes()
                inputStream?.close()
                if (bytes != null) {
                    if (isFirebaseMode()) {
                        val messageId = UUID.randomUUID().toString()
                        val cleanName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80).ifBlank { "document" }
                        val storagePath = "${couple.id}/documents/${messageId}_$cleanName"
                        val mime = try { context.contentResolver.getType(uri) } catch (_: Exception) { null } ?: "application/octet-stream"
                        val uploadRes = uploadFirebaseOrSupabaseMedia(couple.id, storagePath, bytes, mime)
                        val (storedPath, downloadUrl) = uploadRes.getOrNull() ?: run {
                            _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Envoi document échoué.")
                            return@launch
                        }
                        mediaUrlCache[storedPath] = downloadUrl
                        val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                        val insertRes = firebaseRepository.sendMessage(
                            messageId = messageId,
                            coupleId = couple.id,
                            memberUids = memberUids,
                            receiverId = partnerId,
                            content = fileName,
                            type = "document",
                            mediaUrl = downloadUrl,
                            storagePath = storedPath
                        )
                        if (insertRes.isSuccess) {
                            notifyPartnerAfterInsert("chat_message", "📄 $fileName", messageId)
                        } else {
                            _actionErrors.tryEmit("Envoi document Firestore échoué.")
                        }
                        return@launch
                    }
                    // 1) Bucket privé messages-media + URL signée (comme photos, vocaux et vidéos)
                    if (sendDocumentViaSignedStorage(uri, fileName, bytes)) return@launch
                    // 2) Repli transitoire : ancien envoi chat_media (URL publique) tant que
                    //    messages-media n'accepte pas les documents
                    val safeName = "doc_${UUID.randomUUID().toString().take(8)}_$fileName"
                    val uploadedUrl = supabaseService.uploadChatMedia(couple.id, safeName, bytes, "application/octet-stream")
                    sendMessage(
                        content = fileName,
                        type = "document",
                        mediaUrl = uploadedUrl ?: uri.toString()
                    )
                }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "Failed to send document: ${e.message}")
                if (isFirebaseMode()) {
                    _actionErrors.tryEmit("Impossible d'envoyer le document.")
                } else {
                    sendMessage(
                        content = fileName,
                        type = "document",
                        mediaUrl = uri.toString()
                    )
                }
            }
        }
    }

    /** Envoi d'un document via messages-media (privé, URL signée). Retourne false pour déclencher le repli. */
    private suspend fun sendDocumentViaSignedStorage(uri: Uri, fileName: String, bytes: ByteArray): Boolean {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (couple.id.isBlank() || myUserId.isBlank() || partnerId.isBlank()) return false
        val messageId = UUID.randomUUID().toString()
        val cleanName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80).ifBlank { "document" }
        val storagePath = "${couple.id}/documents/${messageId}_$cleanName"
        val mime = try { context.contentResolver.getType(uri) } catch (_: Exception) { null } ?: "application/octet-stream"

        val uploaded = supabaseService.uploadMessageMedia(couple.id, storagePath, bytes, mime) ?: return false
        Log.d("MikayalaRepository", "[MIKAYALA_MEDIA] document envoyé dans messages-media ($uploaded)")
        val signedUrl = supabaseService.getSignedMessageMediaUrl(storagePath)
        if (signedUrl != null) mediaUrlCache[storagePath] = signedUrl

        val msg = MessageEntity(
            id = messageId,
            coupleId = couple.id,
            senderId = myUserId,
            receiverId = partnerId,
            content = fileName,
            type = "document",
            mediaUrl = signedUrl,
            storagePath = storagePath,
            createdAt = System.currentTimeMillis(),
            status = "pending"
        )
        _messages.update { cur -> cur + msg }
        val inserted = supabaseService.postMessageEntity(msg, storagePath = storagePath)
        _messages.update { cur -> cur.map {
            if (it.id == messageId) it.copy(status = if (inserted) "sent" else "failed") else it
        } }
        if (inserted) notifyPartnerAfterInsert("chat_message", "📄 $fileName", messageId)
        return true
    }

    /**
     * Envoie un fichier audio choisi sur le téléphone (avant : « Chanson de notre première danse »,
     * un faux audio de 42 s sans aucun son). Réutilise le circuit des vocaux (copie locale, envoi, renvoi).
     */
    fun sendAudioFile(uri: Uri, onResult: (Boolean) -> Unit = {}) {
        repositoryScope.launch {
            try {
                val tmp = File(context.cacheDir, "vocal_import_${System.currentTimeMillis()}.m4a")
                context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                if (!tmp.exists() || tmp.length() == 0L) { withContext(Dispatchers.Main) { onResult(false) }; return@launch }
                val durationSec = try {
                    val r = android.media.MediaMetadataRetriever()
                    r.setDataSource(tmp.absolutePath)
                    val ms = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    r.release()
                    (ms / 1000L).toInt()
                } catch (_: Exception) { 0 }
                sendVoiceNote(tmp.absolutePath, durationSec.coerceAtLeast(1))
                withContext(Dispatchers.Main) { onResult(true) }
            } catch (e: Exception) {
                Log.e("MikayalaRepository", "sendAudioFile: ${e.message}")
                withContext(Dispatchers.Main) { onResult(false) }
            }
        }
    }

    fun sendLocationMessage(latitude: Double, longitude: Double, address: String = "Ma position actuelle") {
        sendMessage(
            content = address,
            type = "location",
            mediaUrl = "$latitude,$longitude"
        )
    }

    /**
     * Réaction : seule MA clé est modifiée, à partir de l'état ACTUEL du serveur.
     * Avant, l'application renvoyait tout l'objet « reactions » de sa copie locale : une réaction que
     * le partenaire venait d'ajouter était effacée. En cas d'échec, l'affichage est rétabli.
     */
    fun toggleReaction(messageId: String, emoji: String) {
        val myUserId = getCurrentUserId().ifEmpty { "me" }
        val before = _messages.value.firstOrNull { it.id == messageId }?.reactions ?: return
        fun toggled(reactions: String): String {
            val json = try { if (reactions.isNotBlank() && reactions != "{}") JSONObject(reactions) else JSONObject() } catch (_: Exception) { JSONObject() }
            if (json.optString(myUserId) == emoji || json.optString("me") == emoji) {
                json.remove(myUserId); json.remove("me")
            } else {
                json.remove("me"); json.put(myUserId, emoji)
            }
            return json.toString()
        }
        val optimistic = toggled(before)
        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(reactions = optimistic) else it } }
        saveLocalMessagesCache()
        repositoryScope.launch {
            if (isFirebaseMode()) {
                val coupleId = _coupleSpace.value.id
                if (coupleId.isBlank()) return@launch
                val res = firebaseRepository.updateMessageFields(coupleId, messageId, mapOf("reactions" to optimistic))
                if (res.isFailure) {
                    _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(reactions = before) else it } }
                    _actionErrors.tryEmit("Réaction non enregistrée : vérifiez la connexion")
                }
                return@launch
            }
            val serverCurrent = supabaseService.fetchMessageReactions(messageId)
            val finalJson = if (serverCurrent != null) toggled(serverCurrent) else optimistic
            val ok = supabaseService.updateMessageFields(
                messageId,
                JSONObject().apply { put("reactions", try { JSONObject(finalJson) } catch (_: Exception) { JSONObject() }) }
            )
            if (ok) {
                _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(reactions = finalJson) else it } }
            } else {
                _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(reactions = before) else it } }
                _actionErrors.tryEmit("Réaction non enregistrée : vérifiez la connexion")
            }
            saveLocalMessagesCache()
        }
    }

    /**
     * Favori PERSONNEL (comme WhatsApp) : enregistré sur ce téléphone seulement.
     */
    fun toggleStarred(messageId: String) {
        val nowStarred = synchronized(starredIds) {
            if (!starredIds.add(messageId)) { starredIds.remove(messageId); false } else true
        }
        prefs.edit().putStringSet("starred_message_ids", HashSet(starredIds)).apply()
        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(isStarred = nowStarred) else it } }
        saveLocalMessagesCache()
    }

    /** Épinglage : partagé avec le partenaire ; rétabli si le serveur refuse. */
    fun togglePinned(messageId: String) {
        val current = _messages.value.firstOrNull { it.id == messageId } ?: return
        val newPinned = !current.isPinned
        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(isPinned = newPinned) else it } }
        saveLocalMessagesCache()
        repositoryScope.launch {
            val ok = if (isFirebaseMode()) {
                val coupleId = _coupleSpace.value.id
                if (coupleId.isNotBlank()) {
                    firebaseRepository.updateMessageFields(coupleId, messageId, mapOf("isPinned" to newPinned)).isSuccess
                } else false
            } else {
                supabaseService.updateMessageFields(messageId, JSONObject().apply { put("is_pinned", newPinned) })
            }
            if (!ok) {
                _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(isPinned = current.isPinned) else it } }
                saveLocalMessagesCache()
                _actionErrors.tryEmit("Épinglage non enregistré : vérifiez la connexion")
            }
        }
    }

    suspend fun playGameMove(messageId: String, newState: String, gameTitle: String): Boolean {
        val before = _messages.value.firstOrNull { it.id == messageId } ?: return false
        _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(mediaUrl = newState) else it } }
        val couple = _coupleSpace.value
        val (_, partnerId) = resolveCoupleMembers()
        if (isFirebaseMode()) {
            val coupleId = couple.id
            val ok = if (coupleId.isNotBlank()) {
                firebaseRepository.updateMessageFields(coupleId, messageId, mapOf("mediaUrl" to newState)).isSuccess
            } else false
            if (!ok) {
                _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(mediaUrl = before.mediaUrl) else it } }
                return false
            }
            if (coupleId.isNotBlank() && partnerId.isNotBlank()) {
                val members = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                repositoryScope.launch {
                    firebaseService.sendFcmPush(
                        coupleId = coupleId,
                        memberUids = members,
                        recipientId = partnerId,
                        type = "game_turn",
                        title = "Mikayla",
                        body = "À toi de jouer",
                        extraData = mapOf(
                            "partnerName" to _userSettings.value.displayName.ifBlank { "Mon Amour" },
                            "gameTitle" to gameTitle,
                            "messageId" to "$messageId:$newState"
                        ),
                        hidePreview = false
                    )
                }
            }
            return true
        }
        val ok = supabaseService.updateMessageFields(messageId, JSONObject().apply { put("media_url", newState) })
        if (!ok) {
            _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(mediaUrl = before.mediaUrl) else it } }
            return false
        }
        saveLocalMessagesCache()
        if (couple.id.isNotBlank() && partnerId.isNotBlank()) {
            supabaseService.sendFcmPush(
                coupleId = couple.id,
                recipientId = partnerId,
                type = "game_turn",
                title = "Mikayla",
                body = "À toi de jouer",
                extraData = mapOf("partnerName" to _userSettings.value.displayName.ifBlank { "Mon Amour" }, "gameTitle" to gameTitle, "messageId" to "$messageId:$newState"),
                hidePreview = false
            )
        }
        return true
    }

    fun editMessage(messageId: String, newContent: String) {
        val before = _messages.value.firstOrNull { it.id == messageId } ?: return
        val now = System.currentTimeMillis()
        _messages.update { cur -> cur.map {
            if (it.id == messageId) it.copy(content = newContent, editedAt = now) else it
        } }
        saveLocalMessagesCache()
        repositoryScope.launch {
            val ok = if (isFirebaseMode()) {
                val coupleId = _coupleSpace.value.id
                if (coupleId.isNotBlank()) {
                    firebaseRepository.updateMessageFields(
                        coupleId,
                        messageId,
                        mapOf("content" to newContent, "editedAtMs" to now)
                    ).isSuccess
                } else false
            } else {
                val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
                f.timeZone = java.util.TimeZone.getTimeZone("UTC")
                supabaseService.updateMessageFields(
                    messageId,
                    JSONObject().apply {
                        // Texte modifié chiffré comme à l'envoi (bout en bout)
                        val stored = if (before.type == "text") com.example.mikayala.util.E2ECrypto.encrypt(newContent) ?: newContent else newContent
                        put("content", stored)
                        put("edited_at", f.format(java.util.Date(now)))
                    },
                    optionalColumns = setOf("edited_at")
                )
            }
            if (!ok) {
                _messages.update { cur -> cur.map { if (it.id == messageId) it.copy(content = before.content, editedAt = before.editedAt) else it } }
                saveLocalMessagesCache()
                _actionErrors.tryEmit("Modification non enregistrée : vérifiez la connexion")
            }
        }
    }

    fun deleteMessage(messageId: String, forEveryone: Boolean) {
        val myUserId = getCurrentUserId()
        if (forEveryone) {
            val before = _messages.value.firstOrNull { it.id == messageId } ?: return
            _messages.update { cur -> cur.map {
                if (it.id == messageId) it.copy(isDeletedForEveryone = true, content = "Ce message a été supprimé") else it
            } }
            saveLocalMessagesCache()
            repositoryScope.launch {
                val ok = if (isFirebaseMode()) {
                    val coupleId = _coupleSpace.value.id
                    if (coupleId.isNotBlank()) {
                        firebaseRepository.updateMessageFields(
                            coupleId,
                            messageId,
                            mapOf("isDeletedForEveryone" to true, "content" to "Ce message a été supprimé")
                        ).isSuccess
                    } else false
                } else {
                    supabaseService.deleteMessageForEveryone(messageId)
                }
                if (!ok) {
                    _messages.update { cur -> cur.map {
                        if (it.id == messageId) it.copy(isDeletedForEveryone = before.isDeletedForEveryone, content = before.content) else it
                    } }
                    saveLocalMessagesCache()
                    _actionErrors.tryEmit("Suppression pour les deux impossible : vérifiez la connexion")
                }
            }
        } else {
            synchronized(hiddenIds) { hiddenIds.add(messageId) }
            prefs.edit().putStringSet("hidden_message_ids", HashSet(hiddenIds)).apply()
            _messages.update { cur -> cur.map {
                if (it.id == messageId) it.copy(deletedFor = (it.deletedFor + myUserId).distinct()) else it
            } }
            saveLocalMessagesCache()
        }
    }

    fun markViewOnceAsViewed(messageId: String) {
        _messages.update { cur -> cur.map {
            if (it.id == messageId) it.copy(isViewed = true) else it
        } }
        repositoryScope.launch {
            if (isFirebaseMode()) {
                val coupleId = _coupleSpace.value.id
                if (coupleId.isNotBlank()) {
                    firebaseRepository.updateMessageFields(coupleId, messageId, mapOf("isViewed" to true))
                }
            } else {
                supabaseService.updateMessageFields(
                    messageId,
                    JSONObject().apply { put("is_viewed", true) }
                )
            }
        }
    }

    fun clearAllMessages() {
        _messages.value = emptyList()
    }

    /** Enregistre un message du chat dans le coffre. true seulement après confirmation du serveur. */
    suspend fun saveMessageToVault(message: MessageEntity): Boolean {
        // Conserve le média (photo, vidéo, vocal) : référence au fichier privé, re-signée à l'affichage
        val type = when (message.type) {
            "audio" -> "audio"
            "image" -> "photo"
            "video" -> "video"
            else -> "note"
        }
        val mediaRef = message.storagePath?.takeIf { it.isNotBlank() }?.let { "msgmedia:$it" }
            ?: message.mediaUrl?.takeIf { it.startsWith("http") }.orEmpty()
        val title = when (type) {
            "audio" -> "Message vocal"
            "photo" -> "Photo du chat"
            "video" -> "Vidéo du chat"
            else -> "Message du chat"
        }
        return addVaultItem(title, type, "sauvegardes", message.content, mediaRef = mediaRef)
    }

    /** URL affichable d'un média du coffre (les références « msgmedia: » ou « supa-msgmedia: » sont des fichiers privés signés). */
    suspend fun resolveVaultMediaUrl(ref: String): String? {
        if (ref.isBlank()) return null
        if (ref.startsWith("supa-msgmedia:")) {
            val path = ref.removePrefix("supa-msgmedia:")
            mediaUrlCache[path]?.takeIf { com.example.mikayala.util.SignedUrls.isUsable(it) }?.let { return it }
            val url = if (isFirebaseMode()) {
                supabaseService.getSignedUrlViaSupabaseHybrid(
                    firebaseIdToken = firebaseService.getCurrentIdToken(),
                    bucket = "messages-media",
                    storagePath = path,
                    coupleId = _coupleSpace.value.id
                )
            } else {
                supabaseService.getSignedMessageMediaUrl(path)
            }
            return url?.also { mediaUrlCache[path] = it }
        }
        if (!ref.startsWith("msgmedia:")) return ref
        val path = ref.removePrefix("msgmedia:")
        if (isFirebaseMode()) {
            mediaUrlCache[path]?.let { return it }
            return resolveFirebaseOrSupabaseMediaUrl(_coupleSpace.value.id, path)?.also { mediaUrlCache[path] = it }
        }
        mediaUrlCache[path]?.takeIf { com.example.mikayala.util.SignedUrls.isUsable(it) }?.let { return it }
        return supabaseService.getSignedMessageMediaUrl(path)?.also { mediaUrlCache[path] = it }
    }

    /** Ajoute une photo au coffre : envoi dans le stockage privé du couple, puis création de l'élément. */
    suspend fun addVaultPhoto(uri: Uri, title: String, caption: String, category: String): Boolean {
        val couple = _coupleSpace.value
        if (!couple.isPaired || couple.id.isBlank()) return false
        return try {
            val original = context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) } ?: return false
            val (bmp, quality) = preparePhotoForUpload(original)
            val out = ByteArrayOutputStream()
            @Suppress("DEPRECATION")
            bmp.compress(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, quality, out)
            if (bmp !== original) bmp.recycle()
            original.recycle()
            val path = "${couple.id}/vault/${UUID.randomUUID()}.webp"
            val bytes = out.toByteArray()
            if (isFirebaseMode()) {
                val uploadRes = uploadFirebaseOrSupabaseMedia(couple.id, path, bytes, "image/webp")
                val (storedPath, url) = uploadRes.getOrNull() ?: run {
                    _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Upload coffre échoué.")
                    return false
                }
                mediaUrlCache[storedPath] = url
                val mediaRef = if (storedPath.startsWith("supa:")) {
                    "supa-msgmedia:${storedPath.removePrefix("supa:")}"
                } else {
                    "msgmedia:$storedPath"
                }
                val ok = addVaultItem(title.ifBlank { "Photo" }, "photo", category, caption, mediaRef = mediaRef)
                if (!ok) deleteFirebaseOrSupabaseMedia(couple.id, storedPath)
                return ok
            }
            supabaseService.uploadMessageMedia(couple.id, path, bytes, "image/webp") ?: return false
            val ok = addVaultItem(title.ifBlank { "Photo" }, "photo", category, caption, mediaRef = "msgmedia:$path")
            // Élément refusé : ne pas laisser un fichier orphelin dans le stockage
            if (!ok) supabaseService.deleteMessageMedia(path)
            ok
        } catch (e: Exception) {
            Log.e("MikayalaRepository", "addVaultPhoto: ${e.message}")
            false
        }
    }

    // --- Shared Vault Actions ---
    suspend fun addVaultItem(title: String, type: String, category: String, caption: String, isViewOnce: Boolean = false, mediaRef: String = ""): Boolean {
        val couple = _coupleSpace.value
        val myUserId = getCurrentUserId()
        val coupleId = couple.id
        if (!couple.isPaired || coupleId.isEmpty() || myUserId.isEmpty()) return false

        val id = UUID.randomUUID().toString()
        val ok = if (isFirebaseMode()) {
            val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
            firebaseRepository.addVaultItem(
                itemId = id,
                coupleId = coupleId,
                memberUids = memberUids,
                addedByName = _userSettings.value.displayName.ifBlank { "Moi" },
                title = title,
                type = type,
                category = category,
                caption = caption,
                mediaUrl = mediaRef
            ).isSuccess
        } else {
            supabaseService.insertVaultItem(
                id = id,
                coupleId = coupleId,
                senderId = myUserId,
                title = title,
                type = type,
                category = category,
                caption = caption,
                mediaUrl = mediaRef
            )
        }
        if (!ok) return false
        val newItem = VaultItemEntity(
            id = id,
            coupleId = coupleId,
            title = title,
            type = type,
            category = category,
            caption = caption,
            isViewOnce = isViewOnce,
            mediaUrl = mediaRef,
            addedBy = myUserId,
            dateAdded = System.currentTimeMillis()
        )
        _vaultItems.update { cur -> listOf(newItem) + cur.filterNot { it.id == id } }
        if (!isFirebaseMode()) saveLocalVaultCache()
        return true
    }

    /** Supprime un élément du coffre ; il ne disparaît que si le serveur confirme. */
    suspend fun deleteVaultItem(id: String): Boolean {
        val couple = _coupleSpace.value
        val item = _vaultItems.value.firstOrNull { it.id == id }
        val ok = if (isFirebaseMode()) {
            if (couple.id.isBlank()) false else firebaseRepository.deleteVaultItem(couple.id, id).isSuccess
        } else {
            supabaseService.deleteVaultItem(id)
        }
        if (!ok) return false
        _vaultItems.update { cur -> cur.filterNot { it.id == id } }
        val rawRef = item?.mediaUrl.orEmpty()
        val path = when {
            rawRef.startsWith("supa-msgmedia:") -> "supa:" + rawRef.removePrefix("supa-msgmedia:")
            rawRef.startsWith("msgmedia:") -> rawRef.removePrefix("msgmedia:")
            else -> null
        }
        if (isFirebaseMode()) {
            if (path != null && path.contains("/vault/")) deleteFirebaseOrSupabaseMedia(couple.id, path)
        } else {
            saveLocalVaultCache()
            if (path != null && path.contains("/vault/")) supabaseService.deleteMessageMedia(path.removePrefix("supa:"))
        }
        return true
    }

    /** Recharge le coffre depuis le serveur (ouverture de l'écran du coffre). */
    suspend fun refreshVault(): Boolean {
        val couple = _coupleSpace.value
        if (!couple.isPaired || couple.id.isBlank()) return false
        if (isFirebaseMode()) {
            startFirebaseListeners(couple.id)
            return true
        }
        lastVaultSyncAt = System.currentTimeMillis()
        return syncVaultFromSupabase(couple.id, couple.pairingCode)
    }

    // Copie locale du coffre (affichage hors ligne) — stockage privé de l'application
    private fun saveLocalVaultCache() {
        try {
            val arr = JSONArray()
            for (v in _vaultItems.value) {
                arr.put(JSONObject().apply {
                    put("id", v.id); put("couple_id", v.coupleId); put("title", v.title); put("type", v.type)
                    put("category", v.category); put("caption", v.caption); put("media_url", v.mediaUrl)
                    put("added_by", v.addedBy); put("date_added", v.dateAdded)
                })
            }
            prefs.edit().putString("cached_vault_items", arr.toString()).apply()
        } catch (e: Exception) {
            Log.w("MikayalaRepository", "saveLocalVaultCache: ${e.message}")
        }
    }

    private fun loadLocalVaultCache() {
        try {
            val arr = JSONArray(prefs.getString("cached_vault_items", null) ?: return)
            _vaultItems.value = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                VaultItemEntity(
                    id = o.optString("id"), coupleId = o.optString("couple_id"), title = o.optString("title"),
                    type = o.optString("type", "note"), category = o.optString("category", "intime"),
                    caption = o.optString("caption"), mediaUrl = o.optString("media_url"),
                    addedBy = o.optString("added_by"), dateAdded = o.optLong("date_added", System.currentTimeMillis())
                )
            }
        } catch (e: Exception) {
            Log.w("MikayalaRepository", "loadLocalVaultCache: ${e.message}")
        }
    }

    // --- Calls Actions ---
    // Historique d'appels : enregistré sur le téléphone (avant : uniquement en mémoire, effacé à la
    // fermeture) et, en mode Firebase, reconstruit depuis call_signals (visible sur les deux téléphones).

    fun addCallLog(
        isVideo: Boolean,
        durationSeconds: Int,
        isIncoming: Boolean = false,
        isMissed: Boolean = false,
        status: String = "",
        id: String = ""
    ) {
        val partnerName = _userSettings.value.partnerNickname.ifBlank {
            _coupleSpace.value.partner2Name.ifBlank { "Partenaire" }
        }
        val newCall = CallLogEntity(
            id = id.ifBlank { "call_" + UUID.randomUUID().toString().take(8) },
            partnerName = partnerName,
            isVideo = isVideo,
            isIncoming = isIncoming,
            isMissed = isMissed,
            durationSeconds = durationSeconds,
            timestamp = System.currentTimeMillis(),
            status = status
        )
        mergeCallLogs(listOf(newCall))
    }

    /** Fusionne par identifiant (la version la plus récente gagne), trie et enregistre. */
    private fun mergeCallLogs(incoming: List<CallLogEntity>) {
        if (incoming.isEmpty()) return
        _callLogs.update { cur ->
            val byId = LinkedHashMap<String, CallLogEntity>()
            for (c in cur) byId[c.id] = c
            for (c in incoming) {
                val old = byId[c.id]
                byId[c.id] = if (old == null) c else c.copy(timestamp = minOf(old.timestamp, c.timestamp))
            }
            byId.values.sortedByDescending { it.timestamp }.take(MAX_CALL_LOGS)
        }
        saveLocalCallLogs()
    }

    private fun saveLocalCallLogs() {
        try {
            val arr = JSONArray()
            for (c in _callLogs.value) {
                arr.put(JSONObject().apply {
                    put("id", c.id)
                    put("partnerName", c.partnerName)
                    put("isVideo", c.isVideo)
                    put("isIncoming", c.isIncoming)
                    put("isMissed", c.isMissed)
                    put("durationSeconds", c.durationSeconds)
                    put("timestamp", c.timestamp)
                    put("status", c.status)
                })
            }
            prefs.edit().putString(KEY_CALL_LOGS, arr.toString()).apply()
        } catch (e: Exception) {
            Log.w("MikayalaRepository", "saveLocalCallLogs: ${e.message}")
        }
    }

    private fun loadLocalCallLogs() {
        try {
            val raw = prefs.getString(KEY_CALL_LOGS, null) ?: return
            val arr = JSONArray(raw)
            val list = ArrayList<CallLogEntity>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    CallLogEntity(
                        id = o.optString("id"),
                        partnerName = o.optString("partnerName", "Partenaire"),
                        isVideo = o.optBoolean("isVideo"),
                        isIncoming = o.optBoolean("isIncoming"),
                        isMissed = o.optBoolean("isMissed"),
                        durationSeconds = o.optInt("durationSeconds"),
                        timestamp = o.optLong("timestamp", System.currentTimeMillis()),
                        status = o.optString("status", "")
                    )
                )
            }
            _callLogs.value = list.filter { it.id.isNotBlank() }.sortedByDescending { it.timestamp }
        } catch (e: Exception) {
            Log.w("MikayalaRepository", "loadLocalCallLogs: ${e.message}")
        }
    }

    fun clearCallLogs() {
        _callLogs.value = emptyList()
        prefs.edit().remove(KEY_CALL_LOGS).apply()
    }

    /** Traite la liste des signaux d'appel Firestore (historique, appel entrant, appel manqué). */
    private fun handleFirebaseCallSignals(signals: List<com.example.mikayala.data.firebase.FirebaseCallSignal>, uid: String) {
        val now = System.currentTimeMillis()
        val partnerLabel = _userSettings.value.partnerNickname.ifBlank { "Partenaire" }
        fun tsOf(s: com.example.mikayala.data.firebase.FirebaseCallSignal) = s.createdAt?.toDate()?.time ?: now

        // 1. Historique partagé
        mergeCallLogs(signals.map { s ->
            val ts = tsOf(s)
            val incoming = s.callerUid != uid
            val staleRinging = s.status == "ringing" && now - ts > CALL_RING_TIMEOUT_MS
            CallLogEntity(
                id = s.id,
                partnerName = partnerLabel,
                isVideo = s.isVideo,
                isIncoming = incoming,
                isMissed = incoming && (s.status == "cancelled" || staleRinging),
                durationSeconds = s.durationSeconds.toInt(),
                timestamp = ts,
                status = if (staleRinging) "no_answer" else s.status
            )
        })

        // 2. Statut de l'appel en cours (réponse du partenaire)
        val currentId = lastOutgoingCallId.ifBlank { currentIncomingCallId }
        if (currentId.isNotBlank()) {
            signals.firstOrNull { it.id == currentId }?.let { _currentCallStatus.value = it.status }
        }

        // 3. Appel entrant : uniquement s'il sonne VRAIMENT (un vieux signal "ringing" resté
        //    bloqué après un arrêt brutal de l'appelant ne doit plus faire sonner à chaque ouverture)
        val incoming = signals
            .filter { it.status == "ringing" && it.callerUid != uid && now - tsOf(it) < CALL_RING_TIMEOUT_MS }
            .maxByOrNull { tsOf(it) }
        if (incoming != null && incoming.id != currentIncomingCallId) {
            activeFirebaseIncomingCall = Pair(true, incoming.isVideo)
            if (incoming.id != lastIncomingFirebaseSignalId) {
                lastIncomingFirebaseSignalId = incoming.id
                com.example.mikayala.util.NotificationHelper.showIncomingCallNotification(
                    context,
                    incoming.callerName.ifBlank { partnerLabel },
                    incoming.isVideo,
                    incoming.id
                )
            }
        } else if (activeFirebaseIncomingCall != null) {
            activeFirebaseIncomingCall = null
            com.example.mikayala.util.NotificationHelper.dismissIncomingCallNotification(context)
        }

        // 4. Appel manqué : notification (une seule fois par appel, même si le push est aussi arrivé)
        for (s in signals) {
            if (s.callerUid == uid || s.id == currentIncomingCallId) continue
            val ts = tsOf(s)
            val missed = s.status == "cancelled" || (s.status == "ringing" && now - ts > CALL_RING_TIMEOUT_MS)
            if (missed && now - ts < MISSED_CALL_NOTIFY_WINDOW_MS &&
                com.example.mikayala.util.MissedCallTracker.markNotified(context, s.id)
            ) {
                com.example.mikayala.util.NotificationHelper.showMissedCallNotification(
                    context, s.callerName.ifBlank { partnerLabel }, s.isVideo, s.id
                )
            }
        }
    }

    /** Le partenaire appelle et on décroche : l'appelant voit « connecté ». */
    suspend fun acceptIncomingCall(explicitCallId: String = "") {
        val couple = _coupleSpace.value
        val target = explicitCallId.ifBlank { lastIncomingFirebaseSignalId }
        activeFirebaseIncomingCall = null
        com.example.mikayala.util.NotificationHelper.dismissIncomingCallNotification(context)
        if (target.isBlank()) return
        currentIncomingCallId = target
        _currentCallStatus.value = "accepted"
        com.example.mikayala.util.MissedCallTracker.markNotified(context, target)
        if (isFirebaseMode()) {
            if (couple.id.isNotBlank()) firebaseRepository.updateCallSignalStatus(couple.id, target, "accepted", 0)
        } else {
            supabaseService.updateCallStatus(target, "accepted")
        }
    }

    /** Fin d'un appel reçu (décroché) : statut "ended" + durée, enregistré dans l'historique. */
    suspend fun endIncomingCall(durationSeconds: Int, isVideo: Boolean) {
        val target = currentIncomingCallId
        currentIncomingCallId = ""
        _currentCallStatus.value = ""
        addCallLog(isVideo, durationSeconds, isIncoming = true, status = "ended", id = target)
        if (target.isBlank()) return
        val couple = _coupleSpace.value
        if (isFirebaseMode()) {
            if (couple.id.isNotBlank()) firebaseRepository.updateCallSignalStatus(couple.id, target, "ended", durationSeconds)
        } else {
            supabaseService.updateCallStatus(target, "ended")
        }
    }

    /**
     * Historique d'un appel REÇU, d'après la fin affichée par l'écran d'appel :
     * declined (j'ai refusé), missed (pas décroché), ended / failed / autre (décroché).
     */
    fun logIncomingCall(callId: String, isVideo: Boolean, durationSeconds: Int, outcome: String) {
        // Décroché ou refusé ici : pas de notification « appel manqué » ensuite pour cet appel
        if (callId.isNotBlank() && outcome != "missed") com.example.mikayala.util.MissedCallTracker.markNotified(context, callId)
        when (outcome) {
            "declined" -> addCallLog(isVideo, 0, isIncoming = true, status = "declined", id = callId)
            "missed" -> addCallLog(isVideo, 0, isIncoming = true, isMissed = true, status = "missed", id = callId)
            else -> addCallLog(isVideo, durationSeconds, isIncoming = true, status = "ended", id = callId)
        }
    }

    /**
     * Bulle « appel » dans la conversation (comme WhatsApp). Écrite par l'APPELANT uniquement, pour
     * éviter les doublons. Format : call|missed|declined|ended + |video ou voice + |durée.
     */
    private fun postCallEventMessage(kind: String, isVideo: Boolean, durationSeconds: Int) {
        sendMessage(
            content = "call|$kind|${if (isVideo) "video" else "voice"}|$durationSeconds",
            type = "call_event"
        )
    }

    // --- Pairing Actions ---
    fun updatePairing(code: String) {
        _coupleSpace.value = _coupleSpace.value.copy(pairingCode = code)
    }

    // --- Settings & Customization Actions ---
    fun updateConnectionMode(mode: com.example.mikayala.data.model.ConnectionMode) {
        prefs.edit().putString("connection_mode", mode.name).apply()
        _userSettings.value = _userSettings.value.copy(connectionMode = mode)
    }

    fun setPairingSetupCompleted(completed: Boolean) {
        prefs.edit().putBoolean("pairing_setup_completed", completed).apply()
        _userSettings.value = _userSettings.value.copy(hasCompletedPairingSetup = completed)
    }

    fun updatePinCode(newPin: String) {
        prefs.edit().apply {
            putString("pin_code", newPin)
            putBoolean("has_local_password", newPin.isNotEmpty())
            putBoolean("pairing_setup_completed", true)
            apply()
        }
        _userSettings.value = _userSettings.value.copy(
            pinCode = newPin,
            hasLocalPassword = newPin.isNotEmpty(),
            hasCompletedPairingSetup = true
        )
    }

    fun updateDecoyPin(newFakePin: String) {
        prefs.edit().putString("fake_pin_code", newFakePin).apply()
        _userSettings.value = _userSettings.value.copy(fakePinCode = newFakePin)
    }

    fun updateLockTimeout(seconds: Int) {
        _userSettings.value = _userSettings.value.copy(lockTimeoutSeconds = seconds)
    }

    fun updateProfile(name: String, status: String, avatarUrl: String = "", moodEmoji: String = "🥰") {
        _userSettings.value = _userSettings.value.copy(
            displayName = name,
            customStatus = status,
            avatarUrl = avatarUrl,
            moodEmoji = moodEmoji
        )
        _coupleSpace.value = _coupleSpace.value.copy(
            partner1Name = name,
            partner1Status = status,
            partner1Avatar = avatarUrl
        )

        val userId = getCurrentUserId()
        if (userId.isNotEmpty()) {
            repositoryScope.launch {
                if (isFirebaseMode()) {
                    firebaseRepository.upsertMyProfile(name, status, avatarUrl, moodEmoji)
                    val couple = _coupleSpace.value
                    if (couple.id.isNotBlank()) {
                        val isP1 = userId == couple.partner1Id
                        val fields = if (isP1) {
                            mapOf("partner1Name" to name, "partner1Bio" to status, "partner1Mood" to moodEmoji)
                        } else {
                            mapOf("partner2Name" to name, "partner2Bio" to status, "partner2Mood" to moodEmoji)
                        }
                        firebaseRepository.updateCoupleProfileAndMeta(couple.id, fields)
                    }
                    return@launch
                }
                // Nom et statut uniquement : la photo est gérée à part (uploadProfileAvatar)
                if (!supabaseService.updateProfileText(userId, name, status)) {
                    _actionErrors.tryEmit("Profil non enregistré : vérifiez la connexion et réessayez.")
                }
                syncProfiles()
            }
        }
    }

    fun updatePartnerProfile(nickname: String, status: String, avatarUrl: String = "") {
        _userSettings.value = _userSettings.value.copy(
            partnerNickname = nickname,
            partnerStatus = status,
            partnerAvatarUrl = avatarUrl
        )
        _coupleSpace.value = _coupleSpace.value.copy(
            partner2Name = nickname,
            partner2Status = status,
            partner2Avatar = avatarUrl
        )
        prefs.edit().putString("partner_name", nickname).putString("partner_custom_nickname", nickname).apply()
        if (isFirebaseMode()) {
            // Le surnom du partenaire reste LOCAL (comme un nom de contact) : avant, il écrasait le
            // pseudo que le partenaire avait choisi pour lui-même sur le serveur.
            val couple = _coupleSpace.value
            val myUserId = getCurrentUserId()
            val partnerUid = if (myUserId == couple.partner1Id) couple.partner2Id else couple.partner1Id
            if (partnerUid.isNotBlank()) {
                prefs.edit().apply {
                    if (nickname.isBlank()) remove("partner_custom_nickname_$partnerUid")
                    else putString("partner_custom_nickname_$partnerUid", nickname.trim())
                    apply()
                }
            }
            return
        }

        val myUserId = getCurrentUserId()
        val pairingCode = _coupleSpace.value.pairingCode
        if (myUserId.isNotEmpty() && pairingCode.isNotEmpty()) {
            repositoryScope.launch {
                val spaceJson = supabaseService.getCoupleSpace(pairingCode)
                if (spaceJson != null) {
                    val p1Id = spaceJson.optString("user1_id", "")
                    val p2Id = spaceJson.optString("user2_id", "")
                    val partnerUserId = if (myUserId == p1Id) p2Id else p1Id
                    val coupleId = spaceJson.optString("id", "")

                    if (partnerUserId.isNotEmpty()) {
                        prefs.edit().putString("partner_custom_nickname_$partnerUserId", nickname).apply()
                    }

                    if (partnerUserId.isNotEmpty() && coupleId.isNotEmpty()) {
                        try {
                            supabaseService.upsertPartnerNickname(coupleId, myUserId, partnerUserId, nickname)
                        } catch (e: Exception) {
                            Log.w("MikayalaRepository", "upsertPartnerNickname background sync skipped: ${e.message}")
                        }
                        syncProfiles()
                    }
                }
            }
        }
    }

    fun updateWallpaper(theme: String, customUri: String = "") {
        _userSettings.value = _userSettings.value.copy(
            chatTheme = theme,
            customWallpaperUri = customUri
        )
    }

    fun updateWallpaperControls(opacity: Float, blur: Float) {
        _userSettings.value = _userSettings.value.copy(
            wallpaperOpacity = opacity,
            wallpaperBlur = blur
        )
    }

    fun updateAppIcon(iconPreset: String, customUri: String = "") {
        _userSettings.value = _userSettings.value.copy(
            customAppIcon = iconPreset,
            customAppIconUri = customUri
        )
    }

    fun updateFontFamily(fontFamily: String) {
        _userSettings.value = _userSettings.value.copy(fontFamilyPreference = fontFamily)
    }

    fun updateFontSize(scale: String) {
        _userSettings.value = _userSettings.value.copy(fontSizeScale = scale)
    }

    fun updateBubbleStyle(style: String) {
        _userSettings.value = _userSettings.value.copy(bubbleStyle = style)
    }

    fun updateDarkMode(enabled: Boolean) {
        prefs.edit().putBoolean("is_dark_mode", enabled).apply()
        _userSettings.value = _userSettings.value.copy(isDarkMode = enabled)
    }

    /**
     * Jeux et listes de l'espace Couple (bons d'amour, liste de rêves, quiz, Tu préfères, Action ou vérité) :
     * ils n'existent pas côté Supabase. Ils sont désormais enregistrés SUR L'APPAREIL (ils survivaient
     * auparavant seulement tant que l'application restait ouverte). Ils ne sont pas encore partagés
     * avec le partenaire : cela demande des tables Supabase dédiées (décision à prendre).
     */

    private inline fun <reified T> restoreList(key: String, flow: MutableStateFlow<List<T>>) {
        val raw = prefs.getString(key, null) ?: return
        try { flow.value = localGamesJson.decodeFromString(kotlinx.serialization.serializer<List<T>>(), raw) } catch (e: Exception) {
            Log.w("MikayalaRepo", "Lecture impossible de $key : ${e.message}")
        }
    }

    private inline fun <reified T> persistList(key: String, flow: MutableStateFlow<List<T>>) {
        val ser = kotlinx.serialization.serializer<List<T>>()
        repositoryScope.launch {
            flow.collect { list: List<T> ->
                try {
                    val jsonStr = localGamesJson.encodeToString(ser, list)
                    prefs.edit().putString(key, jsonStr).apply()
                } catch (e: Throwable) {
                    Log.w("MikayalaRepo", "Écriture impossible de $key : ${e.message}")
                }
            }
        }
    }

    private inline fun <reified T> restoreValue(key: String, flow: MutableStateFlow<T>) {
        val raw = prefs.getString(key, null) ?: return
        try { flow.value = localGamesJson.decodeFromString(kotlinx.serialization.serializer<T>(), raw) } catch (e: Exception) {
            Log.w("MikayalaRepo", "Lecture impossible de $key : ${e.message}")
        }
    }

    private inline fun <reified T> persistValue(key: String, flow: MutableStateFlow<T>) {
        val ser = kotlinx.serialization.serializer<T>()
        repositoryScope.launch {
            flow.collect { v: T ->
                try {
                    val jsonStr = localGamesJson.encodeToString(ser, v)
                    prefs.edit().putString(key, jsonStr).apply()
                } catch (e: Throwable) {
                    Log.w("MikayalaRepo", "Écriture impossible de $key : ${e.message}")
                }
            }
        }
    }

    /**
     * Rappels locaux (calendrier et cycle) : programmés à l'enregistrement et reprogrammés
     * au démarrage du téléphone (BootReceiver). Avant, aucune alarme n'était jamais programmée.
     */
    fun rescheduleAllReminders() {
        _events.value.forEach { scheduleEventReminder(it) }
        scheduleCycleReminder()
    }

    private fun scheduleEventReminder(e: com.example.mikayala.data.model.CoupleEventEntity) {
        // Événement sans heure (minuit) : rappel le jour même à 9 h
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = e.date }
        if (cal.get(java.util.Calendar.HOUR_OF_DAY) == 0 && cal.get(java.util.Calendar.MINUTE) == 0) {
            cal.set(java.util.Calendar.HOUR_OF_DAY, 9)
        }
        com.example.mikayala.util.CycleAndCalendarScheduler.scheduleCalendarEventReminder(
            context = context,
            eventId = e.id,
            eventTitle = e.title,
            eventTimeMillis = cal.timeInMillis,
            eventDateFormatted = java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.FRANCE).format(java.util.Date(e.date))
        )
    }

    private fun scheduleCycleReminder() {
        val c = _cycleInfo.value
        if (!c.isConfigured || c.cycleLengthDays <= 0) return
        val day = 86_400_000L
        var next = c.lastPeriodStartDate
        val now = System.currentTimeMillis()
        while (next - 2 * day <= now) next += c.cycleLengthDays * day
        com.example.mikayala.util.CycleAndCalendarScheduler.scheduleCycleTwoDaysBefore(context, next)
    }

    private fun restoreAndPersistLocalGames() {
        // Calendrier et cycle : enregistrés sur l'appareil (perdus à chaque fermeture auparavant)
        restoreList("local_events", _events); persistList("local_events", _events)
        restoreValue("local_cycle_info", _cycleInfo); persistValue("local_cycle_info", _cycleInfo)
        restoreList("local_game_coupons", _coupons); persistList("local_game_coupons", _coupons)
        restoreList("local_game_bucket", _bucketList); persistList("local_game_bucket", _bucketList)
        restoreList("local_game_quiz", _quizItems); persistList("local_game_quiz", _quizItems)
        restoreList("local_game_dilemmas", _dilemmas); persistList("local_game_dilemmas", _dilemmas)
        restoreList("local_game_truth_dare", _truthOrDare); persistList("local_game_truth_dare", _truthOrDare)
        restoreList("local_game_milestones", _milestones); persistList("local_game_milestones", _milestones)
        restoreList("local_game_capsules", _loveCapsules); persistList("local_game_capsules", _loveCapsules)
    }

    /**
     * « Pense à moi » : envoie une vraie notification au partenaire (type love_bomb, géré par
     * push_requests / send-fcm et MyFirebaseMessagingService). Retourne false si échec.
     */
    suspend fun sendLovePulse(): Boolean {
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || partnerId.isBlank() || myUserId == partnerId) return false
        val myName = _userSettings.value.displayName.ifBlank { "Mon Amour" }
        if (isFirebaseMode()) {
            val members = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
            return dispatchFirebaseModePush(
                coupleId = couple.id,
                memberUids = members,
                recipientId = partnerId,
                type = "love_bomb",
                title = "Mikayla",
                body = "$myName pense à vous 💓",
                extraData = mapOf("partnerName" to myName, "kissCount" to "1"),
                hidePreview = false
            )
        }
        return supabaseService.sendFcmPush(
            coupleId = couple.id,
            recipientId = partnerId,
            type = "love_bomb",
            title = "Mikayla",
            body = "$myName pense à vous 💓",
            extraData = mapOf("partnerName" to myName, "kissCount" to "1"),
            hidePreview = false
        )
    }

    /**
     * « Petit mot » : notification envoyée au partenaire (« J'ai besoin d'un câlin », « Je viens te voir »…)
     * sans message dans la discussion. Gardé aussi dans l'historique de ce téléphone.
     */
    suspend fun sendPartnerNote(text: String): Boolean {
        val note = text.trim().take(180)
        if (note.isEmpty()) return false
        val couple = _coupleSpace.value
        val (myUserId, partnerId) = resolveCoupleMembers()
        if (!couple.isPaired || couple.id.isBlank() || partnerId.isBlank() || myUserId == partnerId) return false
        val myName = _userSettings.value.displayName.ifBlank { "Mon Amour" }
        val ok = supabaseService.sendFcmPush(
            coupleId = couple.id,
            recipientId = partnerId,
            type = "love_bomb",
            title = myName,
            body = note,
            extraData = mapOf("partnerName" to myName, "noteText" to note, "kissCount" to "1"),
            hidePreview = false
        )
        if (ok) com.example.mikayala.util.PartnerNotesStore.addSent(context, note)
        return ok
    }

    /** Mise à jour directe d'une préférence (pages Paramètres) : enregistrée automatiquement. */
    fun updateUiSettings(transform: (UserSettingsEntity) -> UserSettingsEntity) {
        _userSettings.value = transform(_userSettings.value)
    }

    fun updatePrivacySettings(
        biometricEnabled: Boolean,
        antiScreenshotEnabled: Boolean,
        screenBlurOnSwitch: Boolean,
        lastSeenPrivacy: String,
        readReceiptsEnabled: Boolean,
        disappearingDays: Int
    ) {
        _userSettings.value = _userSettings.value.copy(
            biometricEnabled = biometricEnabled,
            antiScreenshotEnabled = antiScreenshotEnabled,
            screenBlurOnSwitch = screenBlurOnSwitch,
            lastSeenPrivacy = lastSeenPrivacy,
            readReceiptsEnabled = readReceiptsEnabled,
            disappearingMessagesDays = disappearingDays
        )
    }

    fun updateChatPreferences(
        enterIsSend: Boolean,
        mediaVisibilityInGallery: Boolean,
        autoDownloadMedia: String,
        photoUploadQuality: String
    ) {
        _userSettings.value = _userSettings.value.copy(
            enterIsSend = enterIsSend,
            mediaVisibilityInGallery = mediaVisibilityInGallery,
            autoDownloadMedia = autoDownloadMedia,
            photoUploadQuality = photoUploadQuality
        )
    }

    fun updateNotificationSettings(
        notificationPrivacyMode: String,
        notificationSound: String,
        heartHapticEnabled: Boolean,
        cyclePartnerAlertsEnabled: Boolean,
        loveWidgetEnabled: Boolean
    ) {
        // Persistance via NotificationPrefs (lu par le service FCM même application fermée)
        val np = com.example.mikayala.util.NotificationPrefs
        val normalizedSound = np.normalizeSound(notificationSound)
        np.setPrivacyMode(context, notificationPrivacyMode)
        np.setSound(context, normalizedSound)
        np.setVibration(context, heartHapticEnabled)
        np.setEnabled(context, com.example.mikayala.util.NotificationPrefs.Category.CYCLE, cyclePartnerAlertsEnabled)
        prefs.edit().putBoolean("love_widget_enabled", loveWidgetEnabled).apply()
        _userSettings.value = _userSettings.value.copy(
            notificationPrivacyMode = notificationPrivacyMode,
            notificationSound = normalizedSound,
            heartHapticEnabled = heartHapticEnabled,
            cyclePartnerAlertsEnabled = cyclePartnerAlertsEnabled,
            loveWidgetEnabled = loveWidgetEnabled
        )
    }

    fun clearChatHistory() {
        _messages.value = emptyList()
    }

    // --- Love Time & Customization Actions ---
    fun updateLoveTimeSettings(anniversaryDate: Long, partner1Name: String, partner2Name: String, loveQuote: String) {
        val safeAnniversary = if (anniversaryDate > 0L) anniversaryDate else _coupleSpace.value.anniversaryDate
        cacheLoveTime(safeAnniversary, loveQuote)
        _coupleSpace.value = _coupleSpace.value.copy(
            anniversaryDate = safeAnniversary,
            partner1Name = partner1Name,
            partner2Name = partner2Name,
            loveQuote = loveQuote
        )
        pushCoupleItem(
            "love_time", "love_time",
            org.json.JSONObject().put("anniversaryDate", anniversaryDate).put("loveQuote", loveQuote).toString()
        )
        if (isFirebaseMode() && _coupleSpace.value.id.isNotBlank()) {
            val cid = _coupleSpace.value.id
            repositoryScope.launch {
                firebaseRepository.updateCoupleProfileAndMeta(
                    cid,
                    if (safeAnniversary > 0L) mapOf("anniversaryDate" to safeAnniversary, "loveQuote" to loveQuote)
                    else mapOf("loveQuote" to loveQuote)
                )
            }
        }
    }

    private fun cacheLoveTime(anniversaryDate: Long, loveQuote: String) {
        val changed = anniversaryDate > 0L && prefs.getLong(KEY_LOVE_ANNIVERSARY, 0L) != anniversaryDate
        if (!changed && (loveQuote.isBlank() || prefs.getString(KEY_LOVE_QUOTE, "") == loveQuote)) return
        prefs.edit().apply {
            if (anniversaryDate > 0L) putLong(KEY_LOVE_ANNIVERSARY, anniversaryDate)
            if (loveQuote.isNotBlank()) putString(KEY_LOVE_QUOTE, loveQuote)
            apply()
        }
        // Le compteur épinglé dans la barre de notification suit la date
        if (changed) com.example.mikayala.util.LoveTimeNotifier.refresh(context)
    }

    fun addMilestone(title: String, daysTarget: Long, icon: String = "🏆") {
        val newMilestone = LoveMilestoneEntity(
            id = "m_" + UUID.randomUUID().toString().take(8),
            title = title,
            daysTarget = daysTarget,
            icon = icon,
            isUnlocked = false
        )
        _milestones.value = _milestones.value + newMilestone
        syncGameToFirebase(newMilestone.id, "milestone", localGamesJson.encodeToString(LoveMilestoneEntity.serializer(), newMilestone), isUpdate = false)
    }

    fun deleteMilestone(id: String) {
        _milestones.value = _milestones.value.filterNot { it.id == id }
        deleteGameFromFirebase(id, "milestone")
    }

    private fun syncGameToFirebase(gameId: String, kind: String, payloadJson: String, isUpdate: Boolean) {
        pushCoupleItem(kind, gameId, payloadJson)
        if (!isFirebaseMode()) return
        val couple = _coupleSpace.value
        if (!couple.isPaired || couple.id.isBlank()) return
        val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
        repositoryScope.launch {
            firebaseRepository.upsertGameItem(gameId, couple.id, memberUids, kind, payloadJson, isUpdate)
        }
    }

    private fun deleteGameFromFirebase(gameId: String, kind: String) {
        pushCoupleItem(kind, gameId, "{}", deleted = true)
        if (!isFirebaseMode()) return
        val coupleId = _coupleSpace.value.id
        if (coupleId.isBlank()) return
        repositoryScope.launch { firebaseRepository.deleteGameItem(coupleId, gameId) }
    }

    // ------------------------------------------------------------ espace couple partagé (Supabase)
    // Agenda, cycle, temps ensemble et jeux : chaque modification est envoyée à la table
    // couple_items, et les modifications du partenaire sont récupérées toutes les quelques secondes.
    // Les envois échoués (hors ligne) sont gardés et renvoyés à la prochaine synchronisation.

    @Volatile private var lastCoupleItemsSyncAt = 0L
    private val COUPLE_ITEMS_SYNC_EVERY_MS = 8_000L
    private val coupleItemsMutex = kotlinx.coroutines.sync.Mutex()

    @kotlinx.serialization.Serializable
    private data class PendingCoupleItem(val kind: String, val id: String, val payload: String, val deleted: Boolean)

    private fun pendingCoupleItems(): MutableMap<String, PendingCoupleItem> = try {
        val raw = prefs.getString("couple_items_pending", null)
        if (raw.isNullOrBlank()) mutableMapOf()
        else localGamesJson.decodeFromString(
            kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), PendingCoupleItem.serializer()), raw
        ).toMutableMap()
    } catch (_: Exception) { mutableMapOf() }

    private fun savePendingCoupleItems(map: Map<String, PendingCoupleItem>) {
        prefs.edit().putString(
            "couple_items_pending",
            localGamesJson.encodeToString(
                kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), PendingCoupleItem.serializer()), map
            )
        ).apply()
    }

    /** Envoie une modification de l'espace couple au partenaire (en attente si hors ligne). */
    private fun pushCoupleItem(kind: String, id: String, payloadJson: String, deleted: Boolean = false) {
        if (isFirebaseMode()) return
        val couple = _coupleSpace.value
        if (!couple.isPaired || couple.id.isBlank()) return
        val item = PendingCoupleItem(kind, id, payloadJson, deleted)
        repositoryScope.launch {
            coupleItemsMutex.withLock {
                val pending = pendingCoupleItems()
                pending[id] = item
                savePendingCoupleItems(pending)
            }
            flushPendingCoupleItems(couple.id)
        }
    }

    private fun pushCycle() {
        pushCoupleItem("cycle", "cycle", localGamesJson.encodeToString(MenstrualCycleInfo.serializer(), _cycleInfo.value))
    }

    private suspend fun flushPendingCoupleItems(coupleId: String) {
        coupleItemsMutex.withLock {
            val pending = pendingCoupleItems()
            if (pending.isEmpty()) return
            val done = mutableListOf<String>()
            for ((id, it) in pending) {
                if (supabaseService.upsertCoupleItem(coupleId, id, it.kind, it.payload, it.deleted)) done.add(id)
                else break // hors ligne : on réessaiera plus tard, dans le même ordre
            }
            if (done.isNotEmpty()) {
                val fresh = pendingCoupleItems()
                done.forEach { id -> if (fresh[id] == pending[id]) fresh.remove(id) }
                savePendingCoupleItems(fresh)
            }
        }
    }

    /** Première synchronisation d'un couple : envoie ce qui existe déjà sur ce téléphone. */
    private suspend fun seedLocalCoupleItems(coupleId: String) {
        val all = mutableListOf<PendingCoupleItem>()
        _events.value.forEach { all.add(PendingCoupleItem("event", it.id, localGamesJson.encodeToString(CoupleEventEntity.serializer(), it), false)) }
        _coupons.value.forEach { all.add(PendingCoupleItem("coupon", it.id, localGamesJson.encodeToString(LoveCouponEntity.serializer(), it), false)) }
        _bucketList.value.forEach { all.add(PendingCoupleItem("bucket", it.id, localGamesJson.encodeToString(CoupleBucketItemEntity.serializer(), it), false)) }
        _quizItems.value.forEach { all.add(PendingCoupleItem("quiz", it.id, localGamesJson.encodeToString(QuizItemEntity.serializer(), it), false)) }
        _dilemmas.value.forEach { all.add(PendingCoupleItem("dilemma", it.id, localGamesJson.encodeToString(CoupleDilemmaEntity.serializer(), it), false)) }
        _truthOrDare.value.forEach { all.add(PendingCoupleItem("truth_dare", it.id, localGamesJson.encodeToString(TruthOrDareEntity.serializer(), it), false)) }
        _milestones.value.forEach { all.add(PendingCoupleItem("milestone", it.id, localGamesJson.encodeToString(LoveMilestoneEntity.serializer(), it), false)) }
        _loveCapsules.value.forEach { all.add(PendingCoupleItem("capsule", it.id, localGamesJson.encodeToString(LoveCapsuleEntity.serializer(), it), false)) }
        coupleItemsMutex.withLock {
            val pending = pendingCoupleItems()
            all.forEach { if (!pending.containsKey(it.id)) pending[it.id] = it }
            savePendingCoupleItems(pending)
        }
        flushPendingCoupleItems(coupleId)
    }

    private suspend fun syncCoupleItems(coupleId: String) {
        val cursorKey = "couple_items_cursor_$coupleId"
        var cursor = prefs.getString(cursorKey, null)
        if (cursor == null) {
            // Première fois : on récupère d'abord ce que le partenaire a déjà partagé,
            // puis on envoie nos éléments locaux qu'il n'a pas encore.
            val existing = supabaseService.fetchCoupleItems(coupleId, null) ?: return
            val remoteIds = HashSet<String>()
            for (i in 0 until existing.length()) remoteIds.add(existing.optJSONObject(i)?.optString("item_id").orEmpty())
            applyCoupleItems(existing)
            // Le cycle et le temps ensemble locaux ne sont envoyés que si le partenaire n'en a pas
            if (_cycleInfo.value.isConfigured && "cycle" !in remoteIds) pushCycle()
            if (_coupleSpace.value.anniversaryDate > 0L && "love_time" !in remoteIds) {
                pushCoupleItem(
                    "love_time", "love_time",
                    org.json.JSONObject().put("anniversaryDate", _coupleSpace.value.anniversaryDate).put("loveQuote", _coupleSpace.value.loveQuote).toString()
                )
            }
            seedLocalCoupleItems(coupleId)
            cursor = lastUpdatedAt(existing) ?: "1970-01-01T00:00:00Z"
            prefs.edit().putString(cursorKey, cursor).apply()
            return
        }
        flushPendingCoupleItems(coupleId)
        val rows = supabaseService.fetchCoupleItems(coupleId, cursor) ?: return
        if (rows.length() == 0) return
        applyCoupleItems(rows)
        lastUpdatedAt(rows)?.let { prefs.edit().putString(cursorKey, it).apply() }
    }

    private fun lastUpdatedAt(rows: org.json.JSONArray): String? {
        var last: String? = null
        for (i in 0 until rows.length()) rows.optJSONObject(i)?.optString("updated_at")?.takeIf { it.isNotBlank() }?.let { last = it }
        return last
    }

    private inline fun <T> MutableStateFlow<List<T>>.upsertOrRemove(id: String, deleted: Boolean, idOf: (T) -> String, decode: () -> T) {
        val current = value
        value = if (deleted) current.filterNot { idOf(it) == id }
        else {
            val item = decode()
            if (current.any { idOf(it) == id }) current.map { if (idOf(it) == id) item else it } else current + item
        }
    }

    private fun applyCoupleItems(rows: org.json.JSONArray) {
        val pendingIds = pendingCoupleItems().keys
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val id = row.optString("item_id")
            if (id.isBlank() || id in pendingIds) continue // notre modification locale non envoyée prime
            val kind = row.optString("kind")
            val deleted = row.optBoolean("deleted", false)
            val payload = row.opt("payload")?.toString() ?: "{}"
            try {
                when (kind) {
                    "event" -> {
                        _events.upsertOrRemove(id, deleted, { it.id }) { localGamesJson.decodeFromString(CoupleEventEntity.serializer(), payload) }
                        _events.value = _events.value.sortedBy { it.date }
                        if (!deleted) _events.value.firstOrNull { it.id == id }?.let { scheduleEventReminder(it) }
                    }
                    "coupon" -> _coupons.upsertOrRemove(id, deleted, { it.id }) { localGamesJson.decodeFromString(LoveCouponEntity.serializer(), payload) }
                    "bucket" -> _bucketList.upsertOrRemove(id, deleted, { it.id }) { localGamesJson.decodeFromString(CoupleBucketItemEntity.serializer(), payload) }
                    "quiz" -> _quizItems.upsertOrRemove(id, deleted, { it.id }) { localGamesJson.decodeFromString(QuizItemEntity.serializer(), payload) }
                    "dilemma" -> _dilemmas.upsertOrRemove(id, deleted, { it.id }) { localGamesJson.decodeFromString(CoupleDilemmaEntity.serializer(), payload) }
                    "truth_dare" -> _truthOrDare.upsertOrRemove(id, deleted, { it.id }) { localGamesJson.decodeFromString(TruthOrDareEntity.serializer(), payload) }
                    "milestone" -> _milestones.upsertOrRemove(id, deleted, { it.id }) { localGamesJson.decodeFromString(LoveMilestoneEntity.serializer(), payload) }
                    "capsule" -> _loveCapsules.upsertOrRemove(id, deleted, { it.id }) { localGamesJson.decodeFromString(LoveCapsuleEntity.serializer(), payload) }
                    "cycle" -> if (!deleted) {
                        val remote = localGamesJson.decodeFromString(MenstrualCycleInfo.serializer(), payload)
                        _cycleInfo.value = remote
                        // Phase recalculée pour aujourd'hui (le partenaire l'a enregistrée un autre jour)
                        if (remote.isConfigured && remote.cycleLengthDays > 0) {
                            val days = ((System.currentTimeMillis() - remote.lastPeriodStartDate) / 86400000L).toInt().coerceAtLeast(0)
                            val cycleDay = (days % remote.cycleLengthDays) + 1
                            val (phase, advice) = calculateCyclePhaseAndAdvice(cycleDay, remote.periodDurationDays, remote.cycleLengthDays)
                            _cycleInfo.value = remote.copy(
                                currentPhase = phase,
                                partnerCareAdvice = advice,
                                daysUntilNextPeriod = (remote.cycleLengthDays - cycleDay).coerceAtLeast(0)
                            )
                            scheduleCycleReminder()
                        }
                    }
                    "love_time" -> if (!deleted) {
                        val o = org.json.JSONObject(payload)
                        _coupleSpace.value = _coupleSpace.value.copy(
                            anniversaryDate = o.optLong("anniversaryDate", _coupleSpace.value.anniversaryDate),
                            loveQuote = o.optString("loveQuote", _coupleSpace.value.loveQuote)
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w("CoupleSync", "Élément illisible ($kind/$id): ${e.message}")
            }
        }
    }

    // --- Events & Calendar Actions ---
    fun addEvent(title: String, date: Long, category: String, note: String = "") {
        val newEvent = CoupleEventEntity(
            id = "ev_" + UUID.randomUUID().toString().take(8),
            title = title,
            date = date,
            category = category,
            note = note
        )
        _events.value = _events.value + newEvent
        scheduleEventReminder(newEvent)
        pushCoupleItem("event", newEvent.id, localGamesJson.encodeToString(CoupleEventEntity.serializer(), newEvent))
        if (isFirebaseMode() && _coupleSpace.value.id.isNotBlank()) {
            val couple = _coupleSpace.value
            val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
            repositoryScope.launch {
                firebaseRepository.upsertEvent(newEvent.id, couple.id, memberUids, title, date, category, note, isCreate = true)
            }
        }
    }

    fun updateEvent(id: String, title: String, date: Long, category: String, note: String = "") {
        _events.value = _events.value.map {
            if (it.id == id) it.copy(title = title, date = date, category = category, note = note) else it
        }
        _events.value.firstOrNull { it.id == id }?.let {
            scheduleEventReminder(it)
            pushCoupleItem("event", it.id, localGamesJson.encodeToString(CoupleEventEntity.serializer(), it))
        }
        if (isFirebaseMode() && _coupleSpace.value.id.isNotBlank()) {
            val couple = _coupleSpace.value
            val memberUids = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
            repositoryScope.launch {
                firebaseRepository.upsertEvent(id, couple.id, memberUids, title, date, category, note, isCreate = false)
            }
        }
    }

    fun deleteEvent(id: String) {
        _events.value = _events.value.filterNot { it.id == id }
        pushCoupleItem("event", id, "{}", deleted = true)
        if (isFirebaseMode() && _coupleSpace.value.id.isNotBlank()) {
            val cid = _coupleSpace.value.id
            repositoryScope.launch { firebaseRepository.deleteEvent(cid, id) }
        }
    }

    // --- Quiz & Games Actions ---
    fun answerQuiz(id: String, answer: String) {
        _quizItems.value = _quizItems.value.map {
            if (it.id == id) it.copy(answerMe = answer, isLocked = false) else it
        }
        _quizItems.value.firstOrNull { it.id == id }?.let { item ->
            syncGameToFirebase(id, "quiz", localGamesJson.encodeToString(QuizItemEntity.serializer(), item), isUpdate = true)
        }
    }

    fun addQuizItem(question: String, answerMe: String, category: String = "Complicité") {
        val newQuiz = QuizItemEntity(
            id = "q_" + UUID.randomUUID().toString().take(8),
            question = question,
            answerMe = answerMe,
            category = category
        )
        _quizItems.value = _quizItems.value + newQuiz
        syncGameToFirebase(newQuiz.id, "quiz", localGamesJson.encodeToString(QuizItemEntity.serializer(), newQuiz), isUpdate = false)
    }

    fun deleteQuizItem(id: String) {
        _quizItems.value = _quizItems.value.filterNot { it.id == id }
        deleteGameFromFirebase(id, "quiz")
    }

    // --- Coupons Actions ---
    fun redeemCoupon(id: String) {
        _coupons.value = _coupons.value.map {
            if (it.id == id) it.copy(isRedeemed = true) else it
        }
        _coupons.value.firstOrNull { it.id == id }?.let { item ->
            syncGameToFirebase(id, "coupon", localGamesJson.encodeToString(LoveCouponEntity.serializer(), item), isUpdate = true)
        }
    }

    fun addCoupon(title: String, description: String, icon: String = "🎟️", category: String = "Romance") {
        val newCoupon = LoveCouponEntity(
            id = "cp_" + UUID.randomUUID().toString().take(8),
            title = title,
            description = description,
            icon = icon,
            isRedeemed = false,
            category = category
        )
        _coupons.value = listOf(newCoupon) + _coupons.value
        syncGameToFirebase(newCoupon.id, "coupon", localGamesJson.encodeToString(LoveCouponEntity.serializer(), newCoupon), isUpdate = false)
    }

    fun deleteCoupon(id: String) {
        _coupons.value = _coupons.value.filterNot { it.id == id }
        deleteGameFromFirebase(id, "coupon")
    }

    // --- Bucket List Actions ---
    fun toggleBucketItem(id: String) {
        _bucketList.value = _bucketList.value.map {
            if (it.id == id) it.copy(isCompleted = !it.isCompleted) else it
        }
        _bucketList.value.firstOrNull { it.id == id }?.let { item ->
            syncGameToFirebase(id, "bucket", localGamesJson.encodeToString(CoupleBucketItemEntity.serializer(), item), isUpdate = true)
        }
    }

    fun addBucketItem(title: String, category: String = "Romantique") {
        val newItem = CoupleBucketItemEntity(
            id = "bk_" + UUID.randomUUID().toString().take(8),
            title = title,
            isCompleted = false,
            category = category
        )
        _bucketList.value = _bucketList.value + newItem
        syncGameToFirebase(newItem.id, "bucket", localGamesJson.encodeToString(CoupleBucketItemEntity.serializer(), newItem), isUpdate = false)
    }

    fun deleteBucketItem(id: String) {
        _bucketList.value = _bucketList.value.filterNot { it.id == id }
        deleteGameFromFirebase(id, "bucket")
    }

    // --- Truth or Dare Actions ---
    fun addTruthOrDare(type: String, prompt: String, intensity: String = "Romantique") {
        val newCard = TruthOrDareEntity(
            id = "td_" + UUID.randomUUID().toString().take(8),
            type = type,
            prompt = prompt,
            intensity = intensity
        )
        _truthOrDare.value = listOf(newCard) + _truthOrDare.value
        syncGameToFirebase(newCard.id, "truth_dare", localGamesJson.encodeToString(TruthOrDareEntity.serializer(), newCard), isUpdate = false)
    }

    fun deleteTruthOrDare(id: String) {
        _truthOrDare.value = _truthOrDare.value.filterNot { it.id == id }
        deleteGameFromFirebase(id, "truth_dare")
    }

    // --- Dilemmas Actions ---
    fun voteDilemma(id: String, choice: String) {
        _dilemmas.value = _dilemmas.value.map {
            if (it.id == id) it.copy(myChoice = choice) else it
        }
        _dilemmas.value.firstOrNull { it.id == id }?.let { item ->
            syncGameToFirebase(id, "dilemma", localGamesJson.encodeToString(CoupleDilemmaEntity.serializer(), item), isUpdate = true)
        }
    }

    fun addDilemma(optionA: String, optionB: String) {
        val newDilemma = CoupleDilemmaEntity(
            id = "dl_" + UUID.randomUUID().toString().take(8),
            optionA = optionA,
            optionB = optionB
        )
        _dilemmas.value = listOf(newDilemma) + _dilemmas.value
        syncGameToFirebase(newDilemma.id, "dilemma", localGamesJson.encodeToString(CoupleDilemmaEntity.serializer(), newDilemma), isUpdate = false)
    }

    // --- Flo-style Cycle & Care Actions ---
    fun updateFloCycleSettings(startDate: Long, cycleLength: Int, periodDuration: Int) {
        val now = System.currentTimeMillis()
        val daysSinceStart = ((now - startDate) / 86400000L).toInt().coerceAtLeast(0)
        val cycleDay = (daysSinceStart % cycleLength) + 1
        val daysUntilNext = (cycleLength - cycleDay).coerceAtLeast(0)

        val (phase, advice) = calculateCyclePhaseAndAdvice(cycleDay, periodDuration, cycleLength)

        _cycleInfo.value = _cycleInfo.value.copy(
            lastPeriodStartDate = startDate,
            cycleLengthDays = cycleLength,
            periodDurationDays = periodDuration,
            currentPhase = phase,
            daysUntilNextPeriod = daysUntilNext,
            partnerCareAdvice = advice,
            isConfigured = true
        )
        scheduleCycleReminder()
        pushCycle()
    }

    fun saveCycleDailyLog(log: CycleDailyLogEntity) {
        val currentLogs = _cycleInfo.value.dailyLogs.toMutableMap()
        currentLogs[log.dateKey] = log
        _cycleInfo.value = _cycleInfo.value.copy(dailyLogs = currentLogs)
        pushCycle()
    }

    fun updateCycleInfo(phase: String, advice: String) {
        _cycleInfo.value = _cycleInfo.value.copy(
            currentPhase = phase,
            partnerCareAdvice = advice
        )
        pushCycle()
    }

    private fun calculateCyclePhaseAndAdvice(cycleDay: Int, periodDuration: Int, cycleLength: Int): Pair<String, String> {
        val ovulationDay = cycleLength - 14
        val fertileStart = ovulationDay - 5
        val fertileEnd = ovulationDay + 1

        return when {
            cycleDay in 1..periodDuration -> {
                Pair(
                    "Règles (Jour $cycleDay/$periodDuration) 🩸",
                    "Besoins : douceur, bouillotte chaude, tisane réconfortante et câlins tendres sans pression. Évite le stress !"
                )
            }
            cycleDay in (periodDuration + 1) until fertileStart -> {
                Pair(
                    "Phase Folliculaire (Jour $cycleDay) 🌱",
                    "Regain d'énergie et de positivité ! Idéal pour organiser des sorties, de nouvelles activités ou des projets à deux."
                )
            }
            cycleDay in fertileStart..fertileEnd -> {
                if (cycleDay == ovulationDay) {
                    Pair(
                        "Pic d'Ovulation (Jour $cycleDay) ✨",
                        "Fertilité maximale ! Libido et rayonnement au sommet. Moment de grande séduction et d'intimité intense."
                    )
                } else {
                    Pair(
                        "Fenêtre Fertile (Jour $cycleDay) 🌸",
                        "Sensibilité et énergie romantiques accrues. Sorties aux chandelles et mots doux particulièrement appréciés !"
                    )
                }
            }
            cycleDay in (fertileEnd + 1)..(cycleLength - 4) -> {
                Pair(
                    "Phase Lutéale (Jour $cycleDay) 🌿",
                    "Énergie stable qui commence à ralentir. Favorisez des soirées cocooning à la maison, bon film et bons petits plats."
                )
            }
            else -> {
                Pair(
                    "Phase SPM / Pré-menstruelle (Jour $cycleDay) 🌙",
                    "Possible irritabilité ou fatigue. Écoute active, petits chocolats, massages des pieds et patience bienveillante recommandés."
                )
            }
        }
    }

    // --- Love Capsules Actions ---
    fun addLoveCapsule(
        title: String,
        message: String,
        unlockDate: Long,
        sealTheme: String = "Cœur d'Or 💛",
        audioNote: String? = null,
        photoHint: String? = null
    ) {
        val myUserId = getCurrentUserId()
        val newCapsule = LoveCapsuleEntity(
            id = "cap_" + UUID.randomUUID().toString().take(8),
            title = title,
            message = message,
            senderId = myUserId,
            senderName = _userSettings.value.displayName,
            unlockDate = unlockDate,
            isUnlocked = System.currentTimeMillis() >= unlockDate,
            isOpened = false,
            sealTheme = sealTheme,
            audioNote = audioNote,
            photoHint = photoHint
        )
        _loveCapsules.value = listOf(newCapsule) + _loveCapsules.value
        syncGameToFirebase(newCapsule.id, "capsule", localGamesJson.encodeToString(LoveCapsuleEntity.serializer(), newCapsule), isUpdate = false)
    }

    fun unlockLoveCapsule(id: String) {
        _loveCapsules.value = _loveCapsules.value.map {
            if (it.id == id) it.copy(isUnlocked = true, isOpened = true) else it
        }
        _loveCapsules.value.firstOrNull { it.id == id }?.let { cap ->
            syncGameToFirebase(id, "capsule", localGamesJson.encodeToString(LoveCapsuleEntity.serializer(), cap), isUpdate = true)
        }
    }

    fun deleteLoveCapsule(id: String) {
        _loveCapsules.value = _loveCapsules.value.filterNot { it.id == id }
        deleteGameFromFirebase(id, "capsule")
    }

    // --- Supabase Realtime & API Integrations ---
    fun updateSupabaseCredentials(url: String, key: String) {
        supabaseService.setCredentials(url, key)
        prefs.edit()
            .putString("supabase_url", supabaseService.supabaseUrl)
            .putString("supabase_key", key.trim())
            .apply()
    }

    suspend fun testSupabaseConnection(): Pair<Boolean, String> {
        return supabaseService.testConnection()
    }

    suspend fun createCoupleSpaceInSupabase(pairingCode: String, partnerName: String): Boolean {
        if (isFirebaseMode()) {
            val res = firebaseRepository.createCoupleSpace(
                pairingCode = pairingCode,
                partnerName = partnerName,
                moodEmoji = _userSettings.value.moodEmoji,
                bio = _userSettings.value.customStatus.ifBlank { "En ligne" },
                avatarUrl = _userSettings.value.avatarUrl
            )
            val space = res.getOrNull() ?: return false
            applyFirebaseCoupleSpace(space)
            return true
        }
        Log.d("RepoDiag", "createCoupleSpaceInSupabase: code=$pairingCode")
        
        // On s'assure d'avoir un UID Supabase avant d'appeler le RPC
        if (!ensureAnonymousSession(partnerName)) {
            Log.e("RepoDiag", "createCoupleSpaceInSupabase FAILED: No anonymous session")
            return false
        }

        val result = supabaseService.createCoupleSpace(pairingCode)
        return if (result != null) {
            Log.d("RepoDiag", "createCoupleSpaceInSupabase SUCCESS: $result")
            val coupleId = result.optString("id", "")
            
            // On sauvegarde l'UID réel retourné par Supabase si possible
            val session = supabaseService.supabase.auth.currentSessionOrNull()
            val actualUid = session?.user?.id ?: ""
            if (actualUid.isNotEmpty()) {
                prefs.edit().putString("user_id", actualUid).apply()
            }

            savePairingCode(
                code = pairingCode,
                partnerName = "En attente...",
                coupleId = coupleId,
                status = "waiting",
                u1Id = actualUid,
                u2Id = ""
            )
            true
        } else {
            Log.e("RepoDiag", "createCoupleSpaceInSupabase FAILED (result is null)")
            false
        }
    }

    suspend fun joinCoupleSpaceInSupabase(pairingCode: String, partnerName: String): Boolean {
        if (isFirebaseMode()) {
            val res = firebaseRepository.joinCoupleSpace(
                pairingCode = pairingCode,
                partnerName = partnerName,
                moodEmoji = _userSettings.value.moodEmoji,
                bio = _userSettings.value.customStatus.ifBlank { "En ligne" },
                avatarUrl = _userSettings.value.avatarUrl
            )
            val space = res.getOrNull() ?: return false
            applyFirebaseCoupleSpace(space)
            startFirebaseListeners(space.id)
            return true
        }
        Log.d("RepoDiag", "joinCoupleSpaceInSupabase: code=$pairingCode")
        
        if (!ensureAnonymousSession(partnerName)) {
            Log.e("RepoDiag", "joinCoupleSpaceInSupabase FAILED: No anonymous session")
            return false
        }

        val result = supabaseService.joinCoupleSpace(pairingCode)
        return if (result != null) {
            Log.d("RepoDiag", "joinCoupleSpaceInSupabase SUCCESS: $result")
            val p1 = result.optString("partner1_name", result.optString("partner_1_name", "Partenaire"))
            val coupleId = result.optString("id", "")
            
            val session = supabaseService.supabase.auth.currentSessionOrNull()
            val actualUid = session?.user?.id ?: ""
            if (actualUid.isNotEmpty()) {
                prefs.edit().putString("user_id", actualUid).apply()
            }

            // Retrieve updated couple row to get accurate user1_id and user2_id
            val coupleRow = supabaseService.getCoupleSpace(pairingCode)
            val u1Id = coupleRow?.optString("user1_id", "") ?: ""
            val u2Id = coupleRow?.optString("user2_id", actualUid) ?: actualUid

            savePairingCode(
                code = pairingCode,
                partnerName = p1,
                coupleId = coupleId,
                status = "paired",
                u1Id = u1Id,
                u2Id = u2Id
            )
            updatePartnerProfile(p1, "En ligne ❤️", "💖")
            syncProfiles()
            true
        } else {
            Log.e("RepoDiag", "joinCoupleSpaceInSupabase FAILED (result is null)")
            false
        }
    }

    suspend fun checkPartnerConnectedInSupabase(pairingCode: String): String? {
        if (isFirebaseMode()) {
            val space = firebaseRepository.getCoupleSpaceByCode(pairingCode).getOrNull() ?: return null
            if (space.status == "paired" && space.partner1Id.isNotBlank() && space.partner2Id.isNotBlank()) {
                applyFirebaseCoupleSpace(space)
                startFirebaseListeners(space.id)
                val myUid = FirebaseAuthManager.currentUid()
                return if (myUid == space.partner1Id) space.partner2Name.ifBlank { "Partenaire" } else space.partner1Name.ifBlank { "Partenaire" }
            }
            return null
        }
        val result = supabaseService.getCoupleSpace(pairingCode)
        if (result != null) {
            val status = result.optString("status", "")
            val u1Id = result.optString("user1_id", getCurrentUserId())
            val u2Id = result.optString("user2_id", "")
            val p2Name = result.optString("partner_2_name", result.optString("partner2_name", ""))
            val coupleId = result.optString("id", "")

            val hasU1 = u1Id.isNotBlank() && u1Id != "null"
            val hasU2 = u2Id.isNotBlank() && u2Id != "null"
            val hasValidId = coupleId.isNotBlank()
            val isPaired = (status == "paired") && hasU1 && hasU2 && hasValidId
            if (isPaired) {
                var finalP2Name = p2Name.ifEmpty { "Partenaire" }
                if (finalP2Name == "Partenaire" && hasU2) {
                    val p2Profile = supabaseService.getProfile(u2Id)
                    if (p2Profile != null) {
                        finalP2Name = p2Profile.optString("display_name", finalP2Name)
                    }
                }
                savePairingCode(
                    code = pairingCode,
                    partnerName = finalP2Name,
                    coupleId = coupleId,
                    status = "paired",
                    u1Id = u1Id,
                    u2Id = u2Id
                )
                updatePartnerProfile(finalP2Name, "En ligne ❤️", "💖")
                syncProfiles()
                return finalP2Name
            }
        }
        return null
    }

    private var myProfileVersion = 0

    private var partnerProfileVersion = 0

    private fun formatLastSeen(isoStr: String): String {
        return try {
            val ts = parseTimestamp(isoStr)
            if (ts != null) {
                val now = System.currentTimeMillis()
                val diffMs = now - ts
                val diffMins = diffMs / 60000

                val nowCal = java.util.Calendar.getInstance()
                val seenCal = java.util.Calendar.getInstance().apply { timeInMillis = ts }
                val isToday = nowCal.get(java.util.Calendar.ERA) == seenCal.get(java.util.Calendar.ERA) &&
                              nowCal.get(java.util.Calendar.YEAR) == seenCal.get(java.util.Calendar.YEAR) &&
                              nowCal.get(java.util.Calendar.DAY_OF_YEAR) == seenCal.get(java.util.Calendar.DAY_OF_YEAR)

                val yesterdayCal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
                val isYesterday = yesterdayCal.get(java.util.Calendar.ERA) == seenCal.get(java.util.Calendar.ERA) &&
                                  yesterdayCal.get(java.util.Calendar.YEAR) == seenCal.get(java.util.Calendar.YEAR) &&
                                  yesterdayCal.get(java.util.Calendar.DAY_OF_YEAR) == seenCal.get(java.util.Calendar.DAY_OF_YEAR)

                val timeSdf = java.text.SimpleDateFormat("HH'h'mm", java.util.Locale.FRANCE)
                val timeFormatted = timeSdf.format(java.util.Date(ts))

                // « En ligne » n'est JAMAIS déduit d'un horodatage : seule la présence temps réel le dit
                // (isPartnerOnline). Un horodatage récent signifie seulement « vu récemment ».
                when {
                    // Heure précise comme WhatsApp (avant : « à l'instant » / « il y a X min » imprécis)
                    diffMins < 1 -> "Vu à l'instant"
                    isToday -> "Vu aujourd'hui à $timeFormatted"
                    isYesterday -> "Vu hier à $timeFormatted"
                    else -> {
                        val outSdf = java.text.SimpleDateFormat("dd/MM à HH'h'mm", java.util.Locale.FRANCE)
                        "Vu le ${outSdf.format(java.util.Date(ts))}"
                    }
                }
            } else "Hors ligne"
        } catch (e: Exception) {
            "Hors ligne"
        }
    }

    suspend fun syncProfiles() {
        if (isFirebaseMode()) {
            val uid = FirebaseAuthManager.currentUid()
            if (uid.isBlank()) return
            val couple = _coupleSpace.value
            if (couple.isPaired && couple.id.isNotBlank() && _userSettings.value.lastSeenPrivacy != "nobody") {
                firebaseService.touchPresence(couple.id, isPartner1 = uid == couple.partner1Id)
            }
            val profile = firebaseRepository.fetchMyProfile().getOrNull()
            if (profile != null) {
                val dispName = profile.displayName.takeIf { it.isNotBlank() } ?: _userSettings.value.displayName
                val bio = profile.bio.ifBlank { _userSettings.value.bio }
                val avatarUrl = profile.avatarUrl.ifBlank { _userSettings.value.avatarUrl }
                _userSettings.update {
                    it.copy(
                        userId = uid,
                        displayName = dispName,
                        bio = bio,
                        avatarUrl = avatarUrl,
                        moodEmoji = profile.moodEmoji.ifBlank { it.moodEmoji }
                    )
                }
                if (dispName.isNotBlank()) prefs.edit().putString("display_name", dispName).apply()
            }
            return
        }
        val myUserId = getCurrentUserId()
        if (myUserId.isEmpty()) return

        // Ne JAMAIS créer de session ici. Avant, si la session enregistrée n'était pas encore rechargée
        // (démarrage) ou momentanément absente, un nouveau compte anonyme était créé en silence :
        // le téléphone changeait d'identité et perdait définitivement son couple et ses messages.
        if (!supabaseService.hasActiveSession()) return
        // Dernière connexion (Paramètres > Confidentialité) : « nobody » = on ne publie pas notre activité
        // Seulement quand l'appli est vraiment ouverte à l'écran : avant, la synchronisation en
        // arrière-plan publiait l'activité en continu, d'où « Vu à l'instant » permanent.
        if (supabaseService.hasActiveSession() && _userSettings.value.lastSeenPrivacy != "nobody" &&
            com.example.mikayala.util.AppForeground.isResumed) {
            supabaseService.touchUserActivity()
        }

        // 1. Sync current user's profile
        val myProfileJson = supabaseService.getProfile(myUserId)
        if (myProfileJson != null) {
            val dispName = myProfileJson.optString("display_name", "")
            val bio = myProfileJson.optString("bio", "")
            val avatarPath = myProfileJson.optString("avatar_path", "").takeIf { it != "null" }.orEmpty()
            myProfileVersion = myProfileJson.optInt("avatar_version", 0)
            // Ma clé publique de chiffrement : publiée une fois (ou si elle a changé)
            val myE2eKey = com.example.mikayala.util.E2ECrypto.myPublicKey()
            val publishedKey = myProfileJson.optString("e2e_public_key", "").takeIf { it != "null" }.orEmpty()
            if (!myE2eKey.isNullOrBlank() && publishedKey != myE2eKey && myProfileJson.has("e2e_public_key")) {
                supabaseService.publishE2eKey(myUserId, myE2eKey)
            }

            var finalAvatarUrl = ""
            if (avatarPath.isNotEmpty()) {
                val signedUrl = supabaseService.getSignedAvatarUrl(avatarPath)
                // Échec ponctuel (réseau) : garder la photo déjà affichée plutôt que l'effacer
                finalAvatarUrl = signedUrl ?: _userSettings.value.avatarUrl
            }

            _userSettings.value = _userSettings.value.copy(
                userId = myUserId,
                displayName = dispName.ifEmpty { "Moi" },
                bio = bio,
                avatarUrl = finalAvatarUrl
            )
            prefs.edit().putString("display_name", dispName).apply()
        }

        // 2. Sync partner's profile
        val pairingCode = _coupleSpace.value.pairingCode
        if (pairingCode.isNotEmpty()) {
            val spaceJson = supabaseService.getCoupleSpace(pairingCode)
            if (spaceJson != null) {
                val status = spaceJson.optString("status", "")
                val p1Id = spaceJson.optString("user1_id", "")
                val p2Id = spaceJson.optString("user2_id", "")
                val coupleId = spaceJson.optString("id", "")

                // Find partner user ID
                val partnerUserId = if (myUserId == p1Id) p2Id else p1Id

                if (partnerUserId.isNotEmpty() && (status == "connected" || status == "paired")) {
                    val partnerProfileJson = supabaseService.getProfile(partnerUserId)
                    if (partnerProfileJson != null) {
                        val partnerDispName = partnerProfileJson.optString("display_name", "")
                        val partnerBioText = partnerProfileJson.optString("bio", "")
                        val partnerAvatarPath = partnerProfileJson.optString("avatar_path", "").takeIf { it != "null" }.orEmpty()
                        // Clé publique du partenaire : active le chiffrement de bout en bout
                        com.example.mikayala.util.E2ECrypto.setPartnerKey(
                            partnerProfileJson.optString("e2e_public_key", "").takeIf { it != "null" }
                        )

                        var partnerFinalAvatarUrl = ""
                        if (partnerAvatarPath.isNotEmpty()) {
                            val signedUrl = supabaseService.getSignedAvatarUrl(partnerAvatarPath)
                            partnerFinalAvatarUrl = signedUrl ?: _userSettings.value.partnerAvatarUrl
                        }

                        // Load private nickname if any
                        val localNickname = prefs.getString("partner_custom_nickname_$partnerUserId", "")?.ifEmpty {
                            prefs.getString("partner_custom_nickname", "")
                        } ?: ""
                        val remoteNickname = try { supabaseService.getPartnerNickname(myUserId, partnerUserId) ?: "" } catch (e: Exception) { "" }
                        val customNickname = localNickname.ifEmpty { remoteNickname }
                        val finalDisplayName = customNickname.ifEmpty { partnerDispName }.ifEmpty { "Mon Partenaire" }

                        val partnerLastSeen = supabaseService.getPartnerLastSeen(partnerUserId)
                        // Aucune activité connue (ou masquée par le partenaire) : « Hors ligne », jamais « En ligne »
                        val presenceStatus = if (!partnerLastSeen.isNullOrBlank()) {
                            formatLastSeen(partnerLastSeen)
                        } else {
                            "Hors ligne"
                        }
                        Log.d("MikayalaRepository", "[MIKAYALA_PRESENCE] Partner presence status: $presenceStatus")

                        _userSettings.value = _userSettings.value.copy(
                            partnerNickname = finalDisplayName,
                            partnerBio = partnerBioText,
                            partnerAvatarUrl = partnerFinalAvatarUrl,
                            partnerStatus = presenceStatus
                        )

                        _coupleSpace.value = _coupleSpace.value.copy(
                            id = coupleId,
                            partner2Name = finalDisplayName,
                            partner2Avatar = partnerFinalAvatarUrl,
                            partner2Status = presenceStatus
                        )
                        prefs.edit().putString("partner_name", finalDisplayName).apply()
                        if (coupleId.isNotEmpty()) {
                            prefs.edit().putString("couple_id", coupleId).apply()
                        }
                    }
                } else {
                    _userSettings.value = _userSettings.value.copy(
                        partnerNickname = "En attente du partenaire",
                        partnerBio = "",
                        partnerAvatarUrl = "",
                        partnerStatus = "Hors ligne"
                    )
                    _coupleSpace.value = _coupleSpace.value.copy(
                        partner2Name = "En attente du partenaire",
                        partner2Avatar = "",
                        partner2Status = "Hors ligne"
                    )
                }
            }
        }
    }

    suspend fun uploadProfileAvatar(uri: android.net.Uri): Boolean {
        val myUserId = getCurrentUserId()
        if (myUserId.isEmpty()) return false
        try {
            val bytes = compressToWebP(context, uri) ?: return false
            val avatarUuid = UUID.randomUUID().toString()
            if (isFirebaseMode()) {
                val oldAvatarUrl = _userSettings.value.avatarUrl
                var downloadUrl: String? = null
                if (!firebaseService.storageUnavailable) {
                    val uploadRes = firebaseService.uploadAvatar(myUserId, avatarUuid, bytes)
                    downloadUrl = uploadRes.getOrNull()?.second
                    if (downloadUrl == null && !firebaseService.storageUnavailable && !supabaseService.isConfigured()) {
                        _actionErrors.tryEmit(uploadRes.exceptionOrNull()?.message ?: "Erreur Firebase Storage pour l'avatar.")
                        return false
                    }
                }
                if (downloadUrl == null) {
                    if (!supabaseService.isConfigured()) {
                        _actionErrors.tryEmit("Stockage non disponible : configurez Supabase (gratuit) dans Paramètres > Serveur Supabase.")
                        return false
                    }
                    downloadUrl = supabaseService.uploadMediaViaSupabaseHybrid(
                        firebaseIdToken = firebaseService.getCurrentIdToken(),
                        bucket = "avatars",
                        storagePath = "$myUserId/$avatarUuid.webp",
                        coupleId = _coupleSpace.value.id,
                        bytes = bytes,
                        mimeType = "image/webp"
                    )
                    if (downloadUrl.isNullOrBlank()) {
                        _actionErrors.tryEmit("Échec de l'upload de l'avatar sur Supabase Storage.")
                        return false
                    }
                }
                val profileRes = firebaseRepository.upsertMyProfile(
                    displayName = _userSettings.value.displayName.ifBlank { "Moi" },
                    bio = _userSettings.value.customStatus,
                    avatarUrl = downloadUrl,
                    moodEmoji = _userSettings.value.moodEmoji
                )
                if (profileRes.isFailure) return false
                val couple = _coupleSpace.value
                if (couple.id.isNotBlank()) {
                    val avatarField = if (myUserId == couple.partner1Id) "partner1Avatar" else "partner2Avatar"
                    firebaseRepository.updateCoupleProfileAndMeta(couple.id, mapOf(avatarField to downloadUrl))
                }
                _userSettings.update { it.copy(avatarUrl = downloadUrl) }
                _coupleSpace.update { it.copy(partner1Avatar = downloadUrl) }
                if (oldAvatarUrl.isNotBlank() && oldAvatarUrl != downloadUrl) {
                    firebaseService.deleteAvatarByUrl(oldAvatarUrl)
                }
                return true
            }
            val newPath = supabaseService.uploadAvatar(myUserId, avatarUuid, bytes)
            if (newPath != null) {
                val curProfile = supabaseService.getProfile(myUserId)
                val oldPath = curProfile?.optString("avatar_path", "").takeIf { it != "null" }.orEmpty() ?: ""
                val currentVer = curProfile?.optInt("avatar_version", 0) ?: 0

                val success = supabaseService.updateAvatarPath(myUserId, newPath, currentVer + 1)
                if (success) {
                    // Affichage immédiat sur ce téléphone (copie locale), puis lien serveur à la synchro
                    try {
                        val local = java.io.File(context.filesDir, "my_avatar.webp")
                        local.writeBytes(bytes)
                        val localUri = android.net.Uri.fromFile(local).toString() + "?v=" + System.currentTimeMillis()
                        _userSettings.update { it.copy(avatarUrl = localUri) }
                        _coupleSpace.update { it.copy(partner1Avatar = localUri) }
                    } catch (_: Exception) {}
                    if (oldPath.isNotEmpty() && oldPath != newPath) {
                        supabaseService.deleteAvatarFile(oldPath)
                    }
                    syncProfiles()
                    return true
                } else {
                    // Le profil n'a pas pris la photo : on retire le fichier envoyé pour rien
                    supabaseService.deleteAvatarFile(newPath)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("MikayalaRepository", "uploadProfileAvatar error: ${e.message}")
        }
        return false
    }

    private fun compressToWebP(context: Context, uri: android.net.Uri): ByteArray? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri)
            val originalBitmap = android.graphics.BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (originalBitmap == null) return null

            val maxDim = 500
            val width = originalBitmap.width
            val height = originalBitmap.height
            val resizedBitmap = if (width > maxDim || height > maxDim) {
                val ratio = width.toFloat() / height.toFloat()
                val newWidth = if (ratio > 1) maxDim else (maxDim * ratio).toInt()
                val newHeight = if (ratio > 1) (maxDim / ratio).toInt() else maxDim
                android.graphics.Bitmap.createScaledBitmap(originalBitmap, newWidth, newHeight, true)
            } else {
                originalBitmap
            }

            val outputStream = java.io.ByteArrayOutputStream()
            val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                android.graphics.Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                android.graphics.Bitmap.CompressFormat.WEBP
            }
            resizedBitmap.compress(format, 80, outputStream)
            val bytes = outputStream.toByteArray()
            outputStream.close()
            bytes
        } catch (e: Exception) {
            android.util.Log.e("AvatarHelper", "compressToWebP failed: ${e.message}")
            null
        }
    }

    private fun parseTimestamp(ts: String?): Long? {
        if (ts == null || ts == "null" || ts.isEmpty()) return null
        return try {
            ts.toLongOrNull() ?: run {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    try {
                        java.time.OffsetDateTime.parse(ts).toInstant().toEpochMilli()
                    } catch (e: Exception) {
                        try {
                            java.time.Instant.parse(ts).toEpochMilli()
                        } catch (e2: Exception) {
                            null
                        }
                    }
                } else null
            } ?: run {
                val clean = ts.replace("Z", "+0000").split(".")[0]
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
                sdf.parse(clean)?.time
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Messages du PARTENAIRE, dans le couple actif, présents sur ce téléphone, au statut donné. */
    private fun partnerMessageIds(coupleId: String, statuses: Set<String>): List<String> {
        val me = getCurrentUserId()
        return _messages.value.filter {
            (it.coupleId == coupleId || it.coupleId.isEmpty()) &&
                it.senderId != me && it.senderId != "me" && it.status in statuses && !isMessageFromMe(it)
        }.map { it.id }
    }

    /**
     * Accusé « reçu » : uniquement les messages du partenaire réellement présents sur ce téléphone.
     * Rien n'est envoyé s'il n'y a rien à marquer (avant : un appel serveur à chaque passage).
     */
    suspend fun markMessagesDelivered(coupleId: String) {
        if (coupleId.isBlank()) return
        val ids = partnerMessageIds(coupleId, setOf("sent"))
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        if (isFirebaseMode()) {
            for (id in ids) {
                firebaseRepository.updateMessageFields(coupleId, id, mapOf("status" to "delivered", "deliveredAtMs" to now))
            }
            return
        }
        if (supabaseService.markMessagesDeliveredIds(coupleId, ids)) {
            val set = ids.toSet()
            _messages.update { cur -> cur.map {
                if (it.id in set && it.status == "sent") it.copy(status = "delivered", deliveredAt = it.deliveredAt ?: now) else it
            } }
        }
    }

    suspend fun markMessagesRead(coupleId: String) {
        if (coupleId.isBlank()) return
        if (!com.example.mikayala.util.AppForeground.isResumed) return
        if (!_userSettings.value.readReceiptsEnabled) {
            markMessagesDelivered(coupleId)
            return
        }
        val ids = partnerMessageIds(coupleId, setOf("sent", "delivered"))
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        if (isFirebaseMode()) {
            for (id in ids) {
                firebaseRepository.updateMessageFields(
                    coupleId,
                    id,
                    mapOf("status" to "read", "readAtMs" to now, "deliveredAtMs" to now)
                )
            }
            return
        }
        if (supabaseService.markMessagesReadIds(coupleId, ids)) {
            val set = ids.toSet()
            _messages.update { cur -> cur.map {
                if (it.id in set && it.status != "read") it.copy(status = "read", readAt = it.readAt ?: now, deliveredAt = it.deliveredAt ?: now) else it
            } }
        }
    }

    /**
     * Qualité d'envoi des photos (Paramètres > Discussions) : « hd » ou « standard ».
     * Redimensionne aussi les très grandes photos : envoi plus rapide, moins de mémoire sur les petits téléphones.
     */
    private fun preparePhotoForUpload(src: Bitmap): Pair<Bitmap, Int> {
        val hd = _userSettings.value.photoUploadQuality != "standard"
        val maxSide = if (hd) 2560 else 1600
        val quality = if (hd) 85 else 72
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide) return src to quality
        val ratio = maxSide.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(src, (src.width * ratio).toInt().coerceAtLeast(1), (src.height * ratio).toInt().coerceAtLeast(1), true)
        return scaled to quality
    }

    // --- Synchronisation avec Supabase ---
    // Une seule synchronisation à la fois (avant : 3 boucles concurrentes — dépôt 4 s, accueil 3 s,
    // conversation 2,5 s — téléchargeaient chacune TOUT l'historique et se marchaient dessus).
    companion object {
        @Volatile private var shared: MikayalaRepository? = null

        /**
         * Instance unique par processus. Chaque instance lance sa propre boucle de synchronisation et
         * son écouteur réseau : en créer plusieurs (écran principal + récepteurs) multipliait les
         * synchronisations concurrentes sur les mêmes messages.
         */
        fun getInstance(context: Context): MikayalaRepository =
            shared ?: synchronized(this) {
                shared ?: MikayalaRepository(context.applicationContext).also { shared = it }
            }

        const val FULL_WINDOW = 500
        private const val KEY_CALL_LOGS = "call_logs_cache_v1"
        private const val KEY_LOVE_ANNIVERSARY = "love_anniversary_ms"
        private const val KEY_LOVE_QUOTE = "love_quote"
        private const val MAX_CALL_LOGS = 150
        /** Au-delà, un appel qui « sonne » encore est considéré comme sans réponse. */
        const val CALL_RING_TIMEOUT_MS = 50_000L
        private const val MISSED_CALL_NOTIFY_WINDOW_MS = 30 * 60_000L
        const val OLDER_PAGE = 100
        private const val FULL_SYNC_EVERY_MS = 60_000L
        private const val PROFILES_SYNC_EVERY_MS = 60_000L
        private const val VAULT_SYNC_EVERY_MS = 30_000L

        private val STATUS_RANK = mapOf("failed" to 0, "pending" to 1, "sent" to 2, "delivered" to 3, "read" to 4)

        /**
         * Fusion d'un message local avec sa version serveur, sans perte :
         * - l'état d'un accusé ne recule jamais (lu > reçu > envoyé) ;
         * - on garde l'URL média locale tant que le serveur n'en donne pas ;
         * - on garde l'aperçu de la réponse (colonnes absentes du serveur).
         */
        fun mergeRemoteMessage(local: MessageEntity, remote: MessageEntity): MessageEntity {
            val lr = STATUS_RANK[local.status] ?: 2
            val rr = STATUS_RANK[remote.status] ?: 2
            val status = if (lr >= 2 && lr > rr) local.status else remote.status
            return remote.copy(
                status = status,
                deliveredAt = remote.deliveredAt ?: local.deliveredAt,
                readAt = remote.readAt ?: local.readAt,
                mediaUrl = remote.mediaUrl ?: local.mediaUrl,
                replyToSender = remote.replyToSender ?: local.replyToSender,
                replyToContent = remote.replyToContent ?: local.replyToContent
            )
        }

        /** Fusionne une liste serveur dans la liste locale : aucun message local n'est perdu, aucun doublon. */
        fun mergeMessageLists(local: List<MessageEntity>, fetched: List<MessageEntity>): List<MessageEntity> {
            if (fetched.isEmpty()) return local
            val remoteMap = fetched.associateBy { it.id }
            val localIds = HashSet<String>(local.size)
            val merged = ArrayList<MessageEntity>(local.size + fetched.size)
            for (m in local) {
                if (!localIds.add(m.id)) continue // doublon local éventuel
                val r = remoteMap[m.id]
                merged.add(if (r != null) mergeRemoteMessage(m, r) else m)
            }
            for (r in fetched) if (r.id !in localIds) { merged.add(r); localIds.add(r.id) }
            merged.sortBy { it.createdAt }
            return merged
        }
    }

    /** Demande une synchronisation complète (réouverture de l'app, retour réseau, ré-abonnement temps réel). */
    fun requestFullSync() {
        fullSyncRequested = true
        repositoryScope.launch {
            try { syncWithSupabase() } catch (e: Exception) { Log.w("MikayalaRepository", "requestFullSync: ${e.message}") }
        }
    }

    suspend fun syncWithSupabase() {
        // Une synchronisation est déjà en cours : inutile d'en lancer une seconde en parallèle.
        if (!syncMutex.tryLock()) return
        try {
            syncWithSupabaseLocked()
        } finally {
            syncMutex.unlock()
        }
    }

    private suspend fun syncWithSupabaseLocked() {
        val couple = _coupleSpace.value
        if (!couple.isPaired || couple.id.isBlank()) return
        if (isFirebaseMode()) {
            startFirebaseListeners(couple.id)
            return
        }
        // Session pas encore rechargée : ne jamais interroger Supabase sans identité (résultats vides trompeurs).
        if (!supabaseService.hasActiveSession()) return
        val coupleId = couple.id
        val pairingCode = couple.pairingCode
        if (syncedCoupleId != coupleId) {
            // Changement de couple : repartir d'une synchronisation complète
            syncedCoupleId = coupleId
            lastRemoteCreatedAtIso = null
            lastRemoteCreatedAtMs = 0L
            fullSyncRequested = true
            _hasOlderMessages.value = true
        }
        val now = System.currentTimeMillis()

        // 0. Profils et activité : pas besoin toutes les 4 secondes
        if (now - lastProfilesSyncAt > PROFILES_SYNC_EVERY_MS) {
            lastProfilesSyncAt = now
            try { syncProfiles() } catch (e: Exception) { Log.w("MikayalaRepository", "syncProfiles: ${e.message}") }
        }

        // 0 bis. Espace couple partagé (agenda, cycle, temps ensemble, jeux)
        if (now - lastCoupleItemsSyncAt > COUPLE_ITEMS_SYNC_EVERY_MS) {
            lastCoupleItemsSyncAt = now
            try { syncCoupleItems(coupleId) } catch (e: Exception) { Log.w("CoupleSync", "syncCoupleItems: ${e.message}") }
        }

        // 1. Renvoi des messages en attente (hors ligne, P2P, échec d'envoi)
        uploadPendingMessages()

        // 1 bis. Messages éphémères arrivés à expiration : retirés de l'écran et du cache
        purgeExpiredMessages()

        // 2. Messages du serveur : léger (nouveaux seulement) ou complet (fenêtre récente)
        val needFull = fullSyncRequested || lastRemoteCreatedAtIso == null || now - lastFullSyncAt > FULL_SYNC_EVERY_MS
        val remoteMsgs = if (needFull) {
            supabaseService.fetchMessages(coupleId, pairingCode, limit = FULL_WINDOW)
        } else {
            supabaseService.fetchMessages(coupleId, pairingCode, createdAfterIso = lastRemoteCreatedAtIso, limit = 200)
        }
        if (remoteMsgs != null) {
            if (needFull) {
                fullSyncRequested = false
                lastFullSyncAt = now
                if (remoteMsgs.length() < FULL_WINDOW) _hasOlderMessages.value = false
            }
            applyRemoteMessages(remoteMsgs)
        }

        // 3. Temps réel : (ré)abonnement seulement s'il n'est ni actif ni en cours
        connectRealtime()

        // 4. Coffre partagé (+ réglage « messages éphémères » du couple)
        if (now - lastVaultSyncAt > VAULT_SYNC_EVERY_MS) {
            supabaseService.fetchDisappearingSeconds(coupleId)?.let { _disappearingSeconds.value = it }
            lastVaultSyncAt = now
            syncVaultFromSupabase(coupleId, pairingCode)
        }
    }

    /** Applique une réponse serveur (liste chronologique) à la liste locale. Retourne le nombre de messages lus. */
    private fun applyRemoteMessages(remoteMsgs: JSONArray): Int {
        val fetched = ArrayList<MessageEntity>(remoteMsgs.length())
        for (i in 0 until remoteMsgs.length()) {
            val obj = remoteMsgs.optJSONObject(i) ?: continue
            val msg = parseMessageJson(obj) ?: continue
            fetched.add(msg)
            val raw = obj.optString("created_at", "")
            val ms = parseTimestamp(raw)
            if (raw.isNotEmpty() && ms != null && ms >= lastRemoteCreatedAtMs) {
                lastRemoteCreatedAtMs = ms
                lastRemoteCreatedAtIso = raw
            }
        }
        if (fetched.isEmpty()) return 0
        _messages.update { cur -> mergeMessageLists(cur, fetched) }
        saveLocalMessagesCache()

        // Messages du partenaire arrivés pendant que l'app était fermée : accusé « reçu »
        val myUserId = getCurrentUserId()
        if (fetched.any { it.senderId != myUserId && it.senderId != "me" && it.status == "sent" }) {
            repositoryScope.launch { markMessagesDelivered(_coupleSpace.value.id) }
        }
        // URL signées des médias pas encore résolues
        for (msg in fetched) {
            if (!msg.storagePath.isNullOrEmpty() && msg.mediaUrl.isNullOrEmpty()) {
                fetchAndApplySignedUrl(msg.id, msg.storagePath)
            }
        }
        return fetched.size
    }

    /**
     * Charge une page de messages plus anciens que le plus ancien message affiché (pagination).
     * Retourne le nombre de messages ajoutés, ou -1 en cas d'erreur réseau.
     */
    suspend fun loadOlderMessages(): Int {
        val couple = _coupleSpace.value
        if (!couple.isPaired || couple.id.isBlank()) return 0
        val oldest = _messages.value.filter { it.coupleId == couple.id || it.coupleId.isEmpty() }
            .minByOrNull { it.createdAt } ?: return 0
        if (isFirebaseMode()) {
            val uid = FirebaseAuthManager.currentUid()
            if (uid.isBlank()) return -1
            val page = firebaseService.loadOlderMessages(couple.id, uid, oldest.createdAt, OLDER_PAGE)
                .getOrElse { return -1 }
            if (page.size < OLDER_PAGE) _hasOlderMessages.value = false
            val fetched = page.map { mapFirebaseMessage(it, uid) }
            if (fetched.isNotEmpty()) {
                _messages.update { cur -> mergeMessageLists(cur, fetched) }
                for (m in fetched) {
                    if (!m.storagePath.isNullOrBlank() && m.mediaUrl.isNullOrBlank()) {
                        fetchAndApplySignedUrl(m.id, m.storagePath)
                    }
                }
            }
            return fetched.size
        }
        val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
        f.timeZone = java.util.TimeZone.getTimeZone("UTC")
        val beforeIso = f.format(java.util.Date(oldest.createdAt))
        val page = supabaseService.fetchMessages(couple.id, couple.pairingCode, createdBeforeIso = beforeIso, limit = OLDER_PAGE)
            ?: return -1
        if (page.length() < OLDER_PAGE) _hasOlderMessages.value = false
        val fetched = (0 until page.length()).mapNotNull { page.optJSONObject(it)?.let { o -> parseMessageJson(o) } }
        if (fetched.isNotEmpty()) _messages.update { cur -> mergeMessageLists(cur, fetched) }
        return fetched.size
    }

    /** Renvoie les messages restés en attente ou en échec. Jamais un média dont le fichier n'est pas envoyé. */
    // --- Messages éphémères (réglage partagé, stocké dans couples.disappearing_seconds) ---

    /** 0 = désactivé, 86400 = 24 h, 604800 = 7 jours, 7776000 = 90 jours. */
    suspend fun setDisappearingSeconds(seconds: Int): Boolean {
        val coupleId = _coupleSpace.value.id
        if (coupleId.isBlank()) return false
        val ok = supabaseService.setDisappearingSeconds(coupleId, seconds)
        if (ok) {
            _disappearingSeconds.value = seconds
            prefs.edit().putInt("disappearing_seconds", seconds).apply()
        } else {
            _actionErrors.tryEmit("Réglage non enregistré (vérifiez la connexion).")
        }
        return ok
    }

    private fun purgeExpiredMessages() {
        val now = System.currentTimeMillis()
        if (_messages.value.none { (it.expiresAt ?: Long.MAX_VALUE) < now }) return
        _messages.update { cur -> cur.filter { (it.expiresAt ?: Long.MAX_VALUE) >= now } }
        saveLocalMessagesCache()
    }

    private suspend fun uploadPendingMessages() {
        val (myUserId, _) = resolveCoupleMembers()
        val pendingMsgs = _messages.value.filter {
            (it.status == "pending" || it.status == "failed" || p2pUnsyncedIds.contains(it.id)) &&
                (it.senderId == myUserId || it.senderId == "me") &&
                !it.isDeletedForEveryone && !isOutgoingInFlight(it.id) &&
                System.currentTimeMillis() >= (retryNotBefore[it.id] ?: 0L)
        }
        if (pendingMsgs.isEmpty()) return
        Log.d("MikayalaRepository", "Renvoi de ${pendingMsgs.size} message(s) en attente...")
        var changed = false
        for (pending in pendingMsgs) {
            outgoingInFlight[pending.id] = System.currentTimeMillis()
            try {
                var toPost = if (pending.senderId == "me" && myUserId.isNotEmpty()) pending.copy(senderId = myUserId) else pending
                val storagePath = toPost.storagePath
                if (!storagePath.isNullOrEmpty()) {
                    // Média : renvoyer d'abord le fichier depuis la copie locale, sinon ne rien publier
                    val localFile = toPost.mediaUrl
                        ?.takeIf { !it.startsWith("http") && !it.startsWith("content:") }
                        ?.let { File(it.removePrefix("file://")) }
                        ?.takeIf { it.exists() && it.length() > 0 }
                    if (localFile == null) {
                        Log.w("MikayalaRepository", "Média ${pending.id} sans copie locale : non republié (à renvoyer manuellement)")
                        if (pending.status != "failed") {
                            _messages.update { cur -> cur.map { if (it.id == pending.id) it.copy(status = "failed") else it } }
                            changed = true
                        }
                        continue
                    }
                    val mime = when (toPost.type) {
                        "audio" -> "audio/mp4"
                        "video" -> "video/mp4"
                        "image" -> if (storagePath.endsWith(".webp")) "image/webp" else "image/jpeg"
                        else -> "application/octet-stream"
                    }
                    val uploaded = supabaseService.uploadMessageMedia(toPost.coupleId, storagePath, localFile.readBytes(), mime)
                    if (uploaded == null) continue
                    val signed = supabaseService.getSignedMessageMediaUrl(storagePath)
                    if (signed != null) mediaUrlCache[storagePath] = signed
                    toPost = toPost.copy(mediaUrl = signed)
                }
                val success = supabaseService.postMessageEntity(toPost, storagePath = toPost.storagePath)
                if (success) {
                    retryNotBefore.remove(pending.id); retryAttempts.remove(pending.id)
                    val wasP2P = clearP2PUnsynced(pending.id)
                    _messages.update { cur -> cur.map {
                        if (it.id == pending.id && (it.status == "pending" || it.status == "failed"))
                            it.copy(status = "sent", senderId = toPost.senderId, mediaUrl = toPost.mediaUrl ?: it.mediaUrl) else it
                    } }
                    if (!toPost.storagePath.isNullOrEmpty() && toPost.mediaUrl?.startsWith("http") == true) {
                        deleteOutgoingCopy(pending.mediaUrl)
                    }
                    changed = true
                    // Déjà reçu en P2P par le partenaire : pas de notification en double
                    if (!wasP2P) notifyPartnerAfterInsert(
                        if (toPost.type == "text") "chat_message" else toPost.type,
                        toPost.content, toPost.id
                    )
                    Log.d("MikayalaRepository", "Message en attente ${pending.id} envoyé.")
                }
            } catch (e: Exception) {
                Log.w("MikayalaRepository", "Échec du renvoi ${pending.id}: ${e.message}")
            } finally {
                endOutgoing(pending.id)
                // Toujours en attente : prochain essai espacé (15 s, 30 s, 1 min… jusqu'à 10 min)
                val still = _messages.value.firstOrNull { it.id == pending.id }
                if (still != null && (still.status == "pending" || still.status == "failed" || p2pUnsyncedIds.contains(still.id))) {
                    val n = (retryAttempts[pending.id] ?: 0) + 1
                    retryAttempts[pending.id] = n
                    retryNotBefore[pending.id] = System.currentTimeMillis() + minOf(15_000L shl minOf(n - 1, 6), 600_000L)
                }
            }
        }
        if (changed) saveLocalMessagesCache()
    }

    /**
     * Le serveur fait foi pour le coffre : ajouts, suppressions faites sur l'autre téléphone et
     * modifications sont toutes appliquées (avant : seuls les nouveaux éléments étaient ajoutés, et une
     * date ISO était lue comme « maintenant »). Retourne false si le serveur n'a pas répondu.
     */
    private suspend fun syncVaultFromSupabase(coupleId: String, pairingCode: String): Boolean {
        val remoteVault = supabaseService.fetchVaultItems(coupleId, pairingCode) ?: return false
        val fetched = ArrayList<VaultItemEntity>(remoteVault.length())
        for (i in 0 until remoteVault.length()) {
            val obj = remoteVault.optJSONObject(i) ?: continue
            val id = obj.optString("id", "")
            if (id.isEmpty()) continue
            val created = obj.opt("created_at")
            val dateAdded = when {
                created is Number -> created.toLong()
                created is String -> parseTimestamp(created)
                else -> null
            } ?: (obj.opt("date_added") as? Number)?.toLong() ?: 0L
            fetched.add(
                VaultItemEntity(
                    id = id,
                    coupleId = coupleId,
                    title = obj.optString("title", "Souvenir"),
                    type = obj.optString("type", obj.optString("media_type", "note")),
                    category = obj.optString("category", "intime"),
                    caption = obj.optString("caption", "").takeIf { it != "null" } ?: "",
                    mediaUrl = obj.optString("media_url", "").takeIf { it != "null" } ?: "",
                    addedBy = obj.optString("added_by", ""),
                    dateAdded = dateAdded
                )
            )
        }
        fetched.sortByDescending { it.dateAdded }
        _vaultItems.value = fetched
        saveLocalVaultCache()
        return true
    }

    @Volatile private var lastOutgoingCallId: String = ""
    @Volatile private var lastOutgoingIsVideo: Boolean = false

    /**
     * Termine l'appel sortant : "cancelled" (+ push d'annulation, que le partenaire affiche comme
     * appel manqué) si personne n'a décroché, sinon "ended". Ajoute aussi la bulle d'appel dans le chat.
     */
    suspend fun endOutgoingCall(durationSeconds: Int, outcome: String = "") {
        val callId = lastOutgoingCallId
        if (callId.isBlank()) return
        lastOutgoingCallId = ""
        val partnerStatus = _currentCallStatus.value
        _currentCallStatus.value = ""
        // outcome vient de l'écran d'appel (moteur WebRTC) : declined, no_answer, ended, cancelled, failed.
        // Avant, en mode Supabase, un appel REFUSÉ était pris pour « sans réponse » : le statut serveur
        // était écrasé et celui qui avait refusé recevait en plus une notification d'appel manqué.
        val declined = outcome == "declined" || partnerStatus == "declined"
        val failed = outcome == "failed"
        val answered = !declined && (outcome == "ended" || durationSeconds > 0 ||
            partnerStatus == "accepted" || partnerStatus == "ended")
        val status = when {
            declined -> "declined"
            answered || failed -> "ended"
            outcome == "no_answer" -> "missed"
            else -> "cancelled"
        }
        addCallLog(
            lastOutgoingIsVideo, durationSeconds, isIncoming = false,
            status = when {
                failed && !answered -> "failed"
                status == "cancelled" || status == "missed" -> "no_answer"
                else -> status
            },
            id = callId
        )
        if (!failed || answered) {
            postCallEventMessage(
                kind = when (status) { "declined" -> "declined"; "ended" -> "ended"; else -> "missed" },
                isVideo = lastOutgoingIsVideo,
                durationSeconds = durationSeconds
            )
        }
        if (declined) return
        if (failed && !answered) {
            if (!isFirebaseMode()) supabaseService.updateCallStatus(callId, "ended")
            return
        }
        val couple = _coupleSpace.value
        val (_, partnerId) = resolveCoupleMembers()
        if (isFirebaseMode()) {
            val cid = couple.id
            if (cid.isNotBlank()) {
                firebaseRepository.updateCallSignalStatus(cid, callId, status, durationSeconds)
                if (!answered && partnerId.isNotBlank()) {
                    val members = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    dispatchFirebaseModePush(
                        coupleId = cid,
                        memberUids = members,
                        recipientId = partnerId,
                        type = "call_cancelled",
                        title = "Mikayla",
                        body = "",
                        extraData = mapOf(
                            "callId" to callId,
                            "coupleId" to cid,
                            "callerName" to _userSettings.value.displayName.ifBlank { "Mon Amour" },
                            "callType" to if (lastOutgoingIsVideo) "video" else "voice"
                        ),
                        hidePreview = false
                    )
                }
            }
            return
        }
        supabaseService.updateCallStatus(callId, status)
        if (!answered && partnerId.isNotBlank() && couple.id.isNotBlank()) {
            supabaseService.sendFcmPush(
                coupleId = couple.id,
                recipientId = partnerId,
                type = "call_cancelled",
                title = "Mikayla",
                body = "",
                extraData = mapOf(
                    "callId" to callId,
                    "coupleId" to couple.id,
                    "callerName" to _userSettings.value.displayName.ifBlank { "Mon Amour" },
                    "callType" to if (lastOutgoingIsVideo) "video" else "voice"
                ),
                hidePreview = false
            )
        }
    }

    suspend fun initiateSupabaseCall(isVideo: Boolean): JSONObject? {
        lastOutgoingCallId = "" // l'écran d'appel attend l'identifiant de CE nouvel appel
        val couple = _coupleSpace.value
        if (!couple.isPaired || couple.id.isBlank()) return null
        val coupleId = couple.id
        val pairingCode = couple.pairingCode
        lastOutgoingIsVideo = isVideo
        _currentCallStatus.value = "ringing"
        val myName = if (couple.partner1Name.isNotEmpty()) couple.partner1Name else "Moi"
        if (isFirebaseMode()) {
            val signalId = "call_${UUID.randomUUID().toString().take(12)}"
            val members = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
            val res = firebaseRepository.createCallSignal(signalId, coupleId, members, myName, isVideo)
            if (res.isSuccess) {
                lastOutgoingCallId = signalId
                addCallLog(isVideo, 0, isIncoming = false, status = "ringing", id = signalId)
                val (_, partnerId) = resolveCoupleMembers()
                if (partnerId.isNotBlank()) {
                    repositoryScope.launch {
                        dispatchFirebaseModePush(
                            coupleId = coupleId,
                            memberUids = members,
                            recipientId = partnerId,
                            type = "call",
                            title = "Mikayla",
                            body = if (isVideo) "📹 Appel Vidéo Entrant" else "📞 Appel Vocal Entrant",
                            extraData = mapOf(
                                "callerName" to myName,
                                "callType" to if (isVideo) "video" else "voice",
                                "callId" to signalId,
                                "coupleId" to coupleId
                            ),
                            hidePreview = false
                        )
                    }
                }
                return JSONObject().put("id", signalId)
            }
            return null
        }
        val res = supabaseService.initiateCall(coupleId, myName, if (isVideo) "video" else "voice", pairingCode)
        if (res != null) {
            val callId = res.optString("id")
            lastOutgoingCallId = callId
            addCallLog(isVideo, 0, isIncoming = false, status = "ringing", id = callId)
            val (_, partnerId) = resolveCoupleMembers()
            if (partnerId.isNotBlank()) {
                repositoryScope.launch {
                    supabaseService.sendFcmPush(
                        coupleId = coupleId,
                        recipientId = partnerId,
                        type = "call",
                        title = "Mikayla",
                        body = if (isVideo) "📹 Appel Vidéo Entrant" else "📞 Appel Vocal Entrant",
                        extraData = mapOf(
                            "callerName" to myName,
                            "callType" to if (isVideo) "video" else "voice",
                            "callId" to callId,
                            "coupleId" to coupleId
                        ),
                        hidePreview = false
                    )
                }
            }
        }
        return res
    }

    /** Identifiant de l'appel entrant détecté (sonnerie en cours). */
    @Volatile var currentIncomingCallId: String = ""

    /**
     * Identifiant de l'appel affiché à l'écran : appel sortant (attend sa création, 10 s max)
     * ou appel entrant (celui qui sonne, sinon recherche sur le serveur).
     */
    suspend fun resolveActiveCallId(incoming: Boolean): String? {
        if (incoming) {
            currentIncomingCallId.takeIf { it.isNotBlank() }?.let { return it }
            val couple = _coupleSpace.value
            val id = supabaseService.fetchActiveCall(couple.id, couple.pairingCode)?.optString("id").orEmpty()
            return id.ifBlank { null }?.also { currentIncomingCallId = it }
        }
        repeat(40) {
            lastOutgoingCallId.takeIf { it.isNotBlank() }?.let { return it }
            kotlinx.coroutines.delay(250)
        }
        return null
    }

    /** Signalisation des appels WebRTC par la table call_signals (Supabase). */
    val callSignaling: com.example.mikayala.call.CallSignaling = object : com.example.mikayala.call.CallSignaling {
        override suspend fun fetch(callId: String): JSONObject? = supabaseService.fetchCall(callId)
        override suspend fun update(callId: String, fields: JSONObject): Boolean = supabaseService.updateCallFields(callId, fields)
        override suspend fun iceServers(): String? = supabaseService.fetchTurnServers()
    }

    /** L'appel affiché est terminé : oublie les identifiants pour ne plus le redétecter. */
    fun clearActiveCallIds() {
        currentIncomingCallId = ""
        try { com.example.mikayala.util.NotificationHelper.dismissIncomingCallNotification(context) } catch (_: Exception) {}
    }

    suspend fun checkForIncomingCall(): Pair<Boolean, Boolean>? {
        if (isFirebaseMode()) return activeFirebaseIncomingCall
        val couple = _coupleSpace.value
        if (!couple.isPaired || couple.id.isBlank()) return null
        val coupleId = couple.id
        val pairingCode = couple.pairingCode
        // Pendant MON appel sortant, rien ne doit sonner chez moi
        if (lastOutgoingCallId.isNotBlank()) return null
        val activeCall = supabaseService.fetchActiveCall(coupleId, pairingCode)
        // Mon propre appel n'est jamais un appel entrant. Avant, si la session ne donnait pas mon
        // identifiant, le filtre serveur sautait et MON téléphone sonnait quand j'appelais.
        val myId = getCurrentUserId().ifBlank { supabaseService.getCurrentSessionUid().orEmpty() }
        val callerId = activeCall?.optString("caller_id").orEmpty().takeIf { it != "null" }.orEmpty()
        if (activeCall != null && (callerId.isNotBlank() && callerId == myId)) return null
        if (activeCall != null && activeCall.optString("id") == lastOutgoingCallId) return null
        if (activeCall != null) {
            val status = activeCall.optString("status")
            val callerName = activeCall.optString("caller_name", if (couple.partner2Name.isNotBlank()) couple.partner2Name else "Partenaire")
            val callType = activeCall.optString("call_type", "voice")
            val isVideo = callType == "video"

            if (status == "ringing") {
                val callId = activeCall.optString("id")
                if (callId != currentIncomingCallId) {
                    com.example.mikayala.util.NotificationHelper.showIncomingCallNotification(context, callerName, isVideo, callId)
                }
                currentIncomingCallId = callId
                return Pair(true, isVideo)
            }
        }
        return null
    }

    suspend fun declineIncomingCall(explicitCallId: String = "") {
        val couple = _coupleSpace.value
        if (isFirebaseMode()) {
            val targetId = explicitCallId.ifBlank { lastIncomingFirebaseSignalId }
            activeFirebaseIncomingCall = null
            if (targetId.isNotBlank()) com.example.mikayala.util.MissedCallTracker.markNotified(context, targetId)
            if (targetId.isNotBlank() && couple.id.isNotBlank()) {
                firebaseRepository.updateCallSignalStatus(couple.id, targetId, "declined", 0)
                val (_, partnerId) = resolveCoupleMembers()
                if (partnerId.isNotBlank()) {
                    val myName = _userSettings.value.displayName.ifBlank { "Mon Amour" }
                    val members = listOf(couple.partner1Id, couple.partner2Id).filter { it.isNotBlank() }.distinct()
                    repositoryScope.launch {
                        dispatchFirebaseModePush(
                            coupleId = couple.id,
                            memberUids = members,
                            recipientId = partnerId,
                            type = "call_declined",
                            title = "Mikayla",
                            body = "Appel refusé par $myName",
                            extraData = mapOf(
                                "callerName" to myName,
                                "callId" to targetId
                            ),
                            hidePreview = false
                        )
                    }
                }
            }
            return
        }
        val targetCallId = if (explicitCallId.isNotBlank()) {
            explicitCallId
        } else {
            if (!couple.isPaired || couple.id.isBlank()) return
            val activeCall = supabaseService.fetchActiveCall(couple.id, couple.pairingCode)
            activeCall?.optString("id") ?: ""
        }

        if (targetCallId.isNotEmpty()) {
            supabaseService.updateCallStatus(targetCallId, "declined")
            val (_, partnerId) = resolveCoupleMembers()
            if (partnerId.isNotBlank() && couple.id.isNotBlank()) {
                val myName = _userSettings.value.displayName.ifBlank { "Mon Amour" }
                repositoryScope.launch {
                    supabaseService.sendFcmPush(
                        coupleId = couple.id,
                        recipientId = partnerId,
                        type = "call_declined",
                        title = "Mikayla",
                        body = "Appel refusé par $myName",
                        extraData = mapOf(
                            "callerName" to myName,
                            "callId" to targetCallId
                        ),
                        hidePreview = false
                    )
                }
            }
        }
    }

    suspend fun signOut(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (isFirebaseMode()) {
            withContext(NonCancellable) {
                try {
                    com.example.mikayala.services.MyFirebaseMessagingService
                        .getSyncEngine(context)
                        .unregisterDeviceTokenOnLogout()
                } catch (e: Exception) {
                    Log.w("MikayalaAuth", "Désinscription token FCM Firebase ignorée: ${e.message}")
                }
                stopFirebaseListeners()
                FirebaseAuthManager.signOut(context)
                // Le compte mémorisé sert de repli aux notifications appli fermée : l'effacer
                prefs.edit().remove("user_id").apply()
                try {
                    (context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).cancelAll()
                } catch (_: Exception) {}
                clearCoupleCache()
                _messages.value = emptyList()
                _vaultItems.value = emptyList()
                _userSettings.value = com.example.mikayala.data.UiPreferencesStore.load(
                    prefs,
                    com.example.mikayala.data.model.UserSettingsEntity()
                )
            }
            return@withContext true
        }
        val unregistered = try {
            com.example.mikayala.services.MyFirebaseMessagingService.getSyncEngine(context).unregisterDeviceTokenOnLogout()
        } catch (e: Exception) {
            Log.w("MikayalaAuth", "Erreur lors de la désinscription du jeton FCM avant déconnexion: ${e.message}")
            false
        }

        if (!unregistered && !force) {
            val pendingInfo = com.example.mikayala.services.MyFirebaseMessagingService.getPendingUnregistrationInfo(context)
            val masked = if (pendingInfo != null) com.example.mikayala.services.MyFirebaseMessagingService.maskToken(pendingInfo.first) else "***"
            Log.w("MikayalaAuth", "signOut suspendu: la désinscription du jeton ($masked) a échoué.")
            return@withContext false
        }

        val success = supabaseService.signOut("")
        if (!success && !force) {
            Log.w("MikayalaAuth", "signOut suspendu: la déconnexion Supabase a échoué.")
            return@withContext false
        }

        // Plus aucune notification résiduelle après déconnexion
        try {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).cancelAll()
        } catch (_: Exception) {}
        clearCoupleCache()
        prefs.edit().apply {
            remove("user_id")
            remove("user_email")
            remove("display_name")
            apply()
        }
        // Déconnexion : le compte est effacé, les préférences de l'appareil sont conservées
        _userSettings.value = com.example.mikayala.data.UiPreferencesStore.load(prefs, com.example.mikayala.data.model.UserSettingsEntity())
        return@withContext success
    }
}
