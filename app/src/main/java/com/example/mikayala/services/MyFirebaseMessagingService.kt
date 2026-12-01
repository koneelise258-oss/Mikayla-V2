package com.example.mikayala.services

import android.content.Context
import android.util.Log
import com.example.mikayala.data.SupabaseService
import com.example.mikayala.data.UiPreferencesStore
import com.example.mikayala.data.firebase.FirebaseService
import com.example.mikayala.data.model.UserSettingsEntity
import com.example.mikayala.util.NotificationHelper
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Service de réception des notifications push Firebase Cloud Messaging (FCM).
 * - Gère dynamiquement Firebase (backend principal) et Supabase (secondaire).
 * - Ne consigne jamais les jetons FCM complets dans les logs (masquage systématique).
 * - Synchronise le jeton FCM sur /users/{uid}.fcmToken (Firebase) ou device_push_tokens (Supabase).
 * - Gère les états d'application : premier plan, arrière-plan et état tué.
 */
class MyFirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        private const val PREFS_NAME = "mikayala_push_prefs"
        private const val KEY_PENDING_TOKEN = "pending_fcm_token"
        private const val KEY_PENDING_UNREG_SET = "pending_unregistrations_set"
        private const val PREFIX_LAST_SYNCED_TOKEN = "last_synced_token_"

        private val MESSAGE_TYPES = setOf("chat_message", "audio", "image", "video")

        /** Compte mémorisé localement par l'application à la connexion ("user_id"), effacé à la déconnexion. */
        fun lastKnownUid(context: Context): String? =
            context.applicationContext.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)
                .getString("user_id", null)?.takeIf { it.isNotBlank() }

        private val processedMessageIds = java.util.concurrent.ConcurrentHashMap<String, Long>()

        @Synchronized
        fun isDuplicateNotification(messageId: String?): Boolean {
            if (messageId.isNullOrBlank()) return false
            val now = System.currentTimeMillis()
            for (entry in processedMessageIds.entries) {
                if (now - entry.value > 60_000) {
                    processedMessageIds.remove(entry.key, entry.value)
                }
            }
            val existingTime = processedMessageIds[messageId]
            if (existingTime != null && now - existingTime < 60_000) {
                return true
            }
            processedMessageIds[messageId] = now
            return false
        }

        fun addProcessedMessageForTesting(messageId: String, timestamp: Long) {
            processedMessageIds[messageId] = timestamp
        }

        fun clearProcessedMessagesForTesting() {
            processedMessageIds.clear()
        }

        fun getProcessedMessagesCountForTesting(): Int {
            return processedMessageIds.size
        }

        fun getPendingToken(context: Context): String? {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_PENDING_TOKEN, null)
        }

        @Synchronized
        fun clearPendingToken(context: Context) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_PENDING_TOKEN)
                .commit()
        }

        @Synchronized
        fun savePendingToken(context: Context, token: String?) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            if (token.isNullOrEmpty()) {
                prefs.remove(KEY_PENDING_TOKEN)
            } else {
                prefs.putString(KEY_PENDING_TOKEN, token)
            }
            prefs.commit()
        }

        @Synchronized
        fun getPendingUnregistrations(context: Context): List<Pair<String, String>> {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val set = prefs.getStringSet(KEY_PENDING_UNREG_SET, emptySet())?.toSet() ?: emptySet()
            return set.mapNotNull { entry ->
                val parts = entry.split("|", limit = 2)
                if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                    Pair(parts[0], parts[1])
                } else null
            }
        }

        @Synchronized
        fun addPendingUnregistration(context: Context, token: String, ownerUid: String) {
            if (token.isBlank() || ownerUid.isBlank()) return
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val currentSet = prefs.getStringSet(KEY_PENDING_UNREG_SET, emptySet())?.toSet()?.toMutableSet() ?: mutableSetOf()
            currentSet.add("$token|$ownerUid")
            prefs.edit().putStringSet(KEY_PENDING_UNREG_SET, currentSet).commit()
        }

        @Synchronized
        fun removePendingUnregistration(context: Context, token: String, ownerUid: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val currentSet = prefs.getStringSet(KEY_PENDING_UNREG_SET, emptySet())?.toSet()?.toMutableSet() ?: mutableSetOf()
            currentSet.remove("$token|$ownerUid")
            prefs.edit().putStringSet(KEY_PENDING_UNREG_SET, currentSet).commit()
        }

        fun getLastSyncedTokenForUser(context: Context, uid: String): String? {
            if (uid.isBlank()) return null
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString("$PREFIX_LAST_SYNCED_TOKEN$uid", null)
        }

        @Synchronized
        fun saveLastSyncedTokenForUser(context: Context, uid: String, token: String?) {
            if (uid.isBlank()) return
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            if (token.isNullOrEmpty()) {
                prefs.remove("$PREFIX_LAST_SYNCED_TOKEN$uid")
            } else {
                prefs.putString("$PREFIX_LAST_SYNCED_TOKEN$uid", token)
            }
            prefs.commit()
        }

        private fun isFirebaseBackend(context: Context): Boolean {
            val prefs = context.applicationContext.getSharedPreferences("mikayala_prefs", Context.MODE_PRIVATE)
            return UiPreferencesStore.load(prefs, UserSettingsEntity()).backendProvider == "firebase"
        }

        fun getPendingUnregistrationInfo(context: Context): Pair<String, String>? {
            val uid = if (isFirebaseBackend(context)) {
                FirebaseService.getInstance(context).getCurrentSessionUid()
            } else {
                SupabaseService.getInstance().getCurrentSessionUid()
            }
            val list = getPendingUnregistrations(context)
            if (!uid.isNullOrBlank()) {
                val match = list.firstOrNull { it.second == uid }
                if (match != null) return match
            }
            return list.lastOrNull()
        }

        fun getSyncEngine(context: Context): FcmTokenSyncEngine {
            val appContext = context.applicationContext
            val storage = object : TokenStorage {
                override fun getPendingToken(): String? = getPendingToken(appContext)
                override fun savePendingToken(token: String?) = savePendingToken(appContext, token)

                override fun getPendingUnregistrations(): List<Pair<String, String>> = getPendingUnregistrations(appContext)
                override fun addPendingUnregistration(token: String, ownerUid: String) = addPendingUnregistration(appContext, token, ownerUid)
                override fun removePendingUnregistration(token: String, ownerUid: String) = removePendingUnregistration(appContext, token, ownerUid)

                override fun getLastSyncedTokenForUser(uid: String): String? = getLastSyncedTokenForUser(appContext, uid)
                override fun saveLastSyncedTokenForUser(uid: String, token: String?) = saveLastSyncedTokenForUser(appContext, uid, token)
            }
            val fetcher = object : FirebaseTokenFetcher {
                override suspend fun fetchToken(): String? = suspendCancellableCoroutine<String?> { cont ->
                    try {
                        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                            .addOnCompleteListener { task ->
                                if (cont.isActive) {
                                    if (task.isSuccessful && !task.result.isNullOrBlank()) {
                                        cont.resumeWith(Result.success(task.result))
                                    } else {
                                        cont.resumeWith(Result.success(null))
                                    }
                                }
                            }
                    } catch (t: Throwable) {
                        if (cont.isActive) cont.resumeWith(Result.success(null))
                    }
                }
            }
            val api = object : SupabasePushApi {
                override fun getCurrentSessionUid(): String? = if (isFirebaseBackend(appContext)) {
                    FirebaseService.getInstance(appContext).getCurrentSessionUid()
                } else {
                    SupabaseService.getInstance().getCurrentSessionUid()
                }

                override suspend fun upsertDevicePushToken(fcmToken: String): Boolean = if (isFirebaseBackend(appContext)) {
                    FirebaseService.getInstance(appContext).upsertDevicePushToken(fcmToken)
                } else {
                    SupabaseService.getInstance().upsertDevicePushToken(
                        fcmToken,
                        installationSecret = DeviceInstallation.secret(appContext)
                    )
                }

                override suspend fun deleteDevicePushToken(fcmToken: String): Boolean = if (isFirebaseBackend(appContext)) {
                    FirebaseService.getInstance(appContext).deleteDevicePushToken(fcmToken)
                } else {
                    SupabaseService.getInstance().deleteDevicePushToken(fcmToken)
                }
            }
            return FcmTokenSyncEngine.getInstance(storage, fetcher, api)
        }

        suspend fun getOrFetchFcmToken(context: Context): String? {
            return getSyncEngine(context).getOrFetchFcmToken()
        }

        suspend fun syncPendingAndCurrentToken(context: Context): Boolean {
            return getSyncEngine(context).syncPendingAndCurrentToken()
        }

        fun fetchAndSyncToken(context: Context, onSynced: ((Boolean) -> Unit)? = null) {
            CoroutineScope(Dispatchers.IO).launch {
                val res = syncPendingAndCurrentToken(context)
                onSynced?.invoke(res)
            }
        }

        suspend fun unregisterDeviceTokenOnLogout(context: Context): Boolean {
            return getSyncEngine(context).unregisterDeviceTokenOnLogout()
        }

        fun maskToken(token: String): String {
            return if (token.length > 10) "${token.take(6)}...${token.takeLast(4)}" else "***"
        }

        /** recipientId absent (ancienne version de send-fcm) : compatibilité, on ne bloque pas. */
        fun isForAnotherAccount(currentUid: String?, recipientId: String?): Boolean {
            if (recipientId.isNullOrBlank() || currentUid.isNullOrBlank()) return false
            return recipientId != currentUid
        }

        fun shouldIgnoreNotification(currentUid: String?, senderId: String?): Boolean {
            if (currentUid.isNullOrEmpty() || senderId.isNullOrEmpty()) return false
            return currentUid == senderId
        }

        fun resolveCallerName(privacyMode: String, rawCaller: String): String {
            return when (privacyMode) {
                "weather_camouflage" -> "Service Météo"
                "system_camouflage" -> "Système"
                "discreet" -> "Mikayla"
                else -> rawCaller.ifBlank { "Mon Amour" }
            }
        }

        fun resolveMessageDisplay(
            type: String,
            privacyMode: String,
            rawSender: String,
            rawText: String,
            isReply: Boolean = false
        ): Pair<String, String> {
            val defaultMsg = when (type) {
                "audio" -> "🎤 Note vocale reçue"
                "image" -> "📷 Photo reçue"
                "video" -> "📹 Vidéo reçue"
                else -> "Nouveau message"
            }
            val text = rawText.ifBlank { defaultMsg }
            val formattedText = if (isReply && !text.startsWith("↳")) "↳ $text" else text

            return when (privacyMode) {
                "weather_camouflage" -> Pair("Météo ☀️", "Ciel dégagé • 21°C")
                "system_camouflage" -> Pair("Système ⚙️", "Mise à jour système prête")
                "discreet" -> Pair("Mikayla 🔒", "Nouveau message")
                else -> Pair(rawSender.ifBlank { "Mon Amour" }, formattedText)
            }
        }
    }

    /**
     * Envoie l'accusé « reçu » en attendant sa fin (Android peut fermer l'application dès que
     * onMessageReceived rend la main). En cas d'échec (session pas encore renouvelée, réseau
     * coupé), l'accusé est confié à WorkManager qui réessaie dès que le réseau revient.
     */
    private fun sendDeliveryAck(coupleId: String, rawMessageId: String?, useFirebase: Boolean, sessionReady: Boolean) {
        val messageId = rawMessageId?.takeIf { it.isNotBlank() }
        val ok = if (!sessionReady) false else try {
            kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                    DeliveryAckWorker.markDelivered(applicationContext, coupleId, messageId, useFirebase)
                } ?: false
            }
        } catch (e: Exception) {
            Log.w("FCM_MSG", "Échec confirmation message délivré: ${e.message}")
            false
        }
        if (!ok) {
            DeliveryAckWorker.enqueue(applicationContext, coupleId, messageId, useFirebase)
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("FCM_TOKEN", "Nouveau jeton Firebase généré : ${maskToken(token)}")

        // Sauvegarder localement pour garantie de synchronisation après authentification
        savePendingToken(applicationContext, token)

        // Tenter d'enregistrer sur Supabase via le service partagé si la session est déjà ouverte
        CoroutineScope(Dispatchers.IO).launch {
            try {
                syncPendingAndCurrentToken(applicationContext)
            } catch (e: Exception) {
                Log.w("FCM_TOKEN", "Erreur lors de la synchronisation du token renouvelé: ${e.message}")
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d("FCM_MSG", "Notification reçue de : ${remoteMessage.from}")

        // 1. Intercepter le dictionnaire de données (Data Payload)
        val data = remoteMessage.data
        if (data.isNotEmpty()) {
            val type = data["type"] ?: "chat_message"
            val coupleId = data["coupleId"] ?: data["couple_id"] ?: ""
            val senderId = data["senderId"] ?: data["sender_id"]

            val useFirebase = isFirebaseBackend(applicationContext)
            // Application fermée : attendre le rechargement de la session avant de lire currentUid
            try {
                kotlinx.coroutines.runBlocking {
                    if (useFirebase) {
                        FirebaseService.getInstance(applicationContext).awaitSessionReady(3_000L)
                    } else {
                        SupabaseService.getInstance().awaitSessionReady(5_000L)
                    }
                }
            } catch (_: Exception) {}

            // Compte de la session rechargée (peut être null si le renouvellement réseau n'a pas
            // abouti à temps, fréquent quand l'application est fermée et le téléphone en veille).
            val sessionUid = try {
                if (useFirebase) FirebaseService.getInstance(applicationContext).getCurrentSessionUid()
                else SupabaseService.getInstance().getCurrentSessionUid()
            } catch (_: Exception) { null }
            // Repli : compte mémorisé sur le téléphone à la connexion (effacé à la déconnexion).
            // Sans ce repli, la notification était jetée silencieusement appli fermée.
            val currentUid = sessionUid?.takeIf { it.isNotBlank() } ?: lastKnownUid(applicationContext)

            // Ne jamais notifier l'utilisateur de ses propres messages
            if (shouldIgnoreNotification(currentUid, senderId)) {
                Log.d("FCM_MSG", "Notification ignorée : l'expéditeur est l'utilisateur courant")
                return
            }

            // Déduplication par ÉVÉNEMENT (type + id) : une annulation n'est jamais un doublon de l'appel
            val eventKey = CallEventGate.eventKey(type, data)
            if (CallEventGate.shared.isDuplicateEvent(eventKey)) {
                Log.d("FCM_MSG", "Notification ignorée : événement déjà traité ($type)")
                return
            }

            // Fin d'appel (annulé / refusé / terminé) : toujours retirer la sonnerie, quelle que soit
            // la session ou la catégorie, et mémoriser l'appel pour ignorer un "call" arrivé en retard.
            val callIdForEvent = data["callId"] ?: data["call_id"] ?: ""
            if (type in CallEventGate.TERMINAL_CALL_TYPES) {
                CallEventGate.shared.markCallTerminated(callIdForEvent)
                NotificationHelper.dismissIncomingCallNotification(applicationContext)
                // L'appelant a raccroché sans qu'on décroche : c'est un APPEL MANQUÉ (avant : la
                // sonnerie disparaissait simplement, sans aucune trace).
                if (type == "call_cancelled" && !currentUid.isNullOrEmpty() &&
                    com.example.mikayala.util.NotificationPrefs.isTypeEnabled(applicationContext, "missed_call") &&
                    com.example.mikayala.util.MissedCallTracker.markNotified(applicationContext, callIdForEvent)
                ) {
                    NotificationHelper.createNotificationChannels(applicationContext)
                    val privacy = com.example.mikayala.util.NotificationPrefs.privacyMode(applicationContext)
                    NotificationHelper.showMissedCallNotification(
                        context = applicationContext,
                        callerName = resolveCallerName(privacy, data["callerName"] ?: "Mon Amour"),
                        isVideo = data["callType"] == "video",
                        callId = callIdForEvent
                    )
                }
                if (type != "call_declined") return
            }
            if (type == "call" && com.example.mikayala.util.MissedCallTracker.wasHandled(applicationContext, callIdForEvent)) {
                Log.d("FCM_MSG", "Appel déjà refusé/décroché ici : sonnerie ignorée")
                return
            }
            if (type == "call" && !CallEventGate.shared.shouldRing(callIdForEvent)) {
                Log.d("FCM_MSG", "Appel déjà terminé : sonnerie ignorée")
                return
            }

            // Aucune notification sans session active (déconnexion / changement de compte)
            if (currentUid.isNullOrEmpty()) {
                Log.d("FCM_MSG", "Notification ignorée : aucune session active")
                return
            }

            // Changement de compte : un token resté associé à l'ancien compte ne doit pas afficher
            // ses notifications sous le nouveau compte (recipientId ajouté par send-fcm).
            if (isForAnotherAccount(currentUid, data["recipientId"])) {
                Log.d("FCM_MSG", "Notification ignorée : destinée à un autre compte")
                return
            }

            // Accusé « reçu » (2e coche) : envoyé AVANT les filtres d'affichage, pour qu'un message
            // reçu soit toujours confirmé, même si sa notification est masquée ou désactivée.
            if (type in MESSAGE_TYPES && coupleId.isNotEmpty()) {
                sendDeliveryAck(coupleId, data["messageId"], useFirebase, sessionReady = !sessionUid.isNullOrBlank())
            }

            // Catégorie désactivée par l'utilisateur dans Paramètres > Notifications
            if (!com.example.mikayala.util.NotificationPrefs.isTypeEnabled(applicationContext, type)) {
                Log.d("FCM_MSG", "Notification ignorée : catégorie désactivée ($type)")
                return
            }

            // S'assurer que les canaux de notification existent
            NotificationHelper.createNotificationChannels(applicationContext)

            // Mode d'affichage choisi par le DESTINATAIRE (le serveur envoie toujours le contenu)
            val privacyMode = com.example.mikayala.util.NotificationPrefs.privacyMode(applicationContext)

            when (type) {
                "call" -> {
                    val rawCaller = data["callerName"] ?: "Mon Amour"
                    val isVideo = data["callType"] == "video"
                    val callId = data["callId"] ?: data["call_id"] ?: ""
                    val callerName = resolveCallerName(privacyMode, rawCaller)
                    NotificationHelper.showIncomingCallNotification(
                        context = applicationContext,
                        callerName = callerName,
                        isVideo = isVideo,
                        callId = callId
                    )
                }
                "call_declined" -> {
                    NotificationHelper.showCallDeclinedNotification(
                        context = applicationContext,
                        partnerName = resolveCallerName(privacyMode, data["callerName"] ?: "Mon Amour")
                    )
                }
                "missed_call" -> {
                    val rawCaller = data["callerName"] ?: "Mon Amour"
                    val isVideo = data["callType"] == "video"
                    val callId = data["callId"] ?: data["call_id"] ?: ""
                    val callerName = resolveCallerName(privacyMode, rawCaller)
                    NotificationHelper.showMissedCallNotification(
                        context = applicationContext,
                        callerName = callerName,
                        isVideo = isVideo,
                        callId = callId
                    )
                }
                "chat_message", "audio", "image", "video" -> {
                    val rawSender = data["senderName"] ?: "Mon Amour"
                    // Aperçu chiffré de bout en bout : déchiffré sur ce téléphone seulement
                    com.example.mikayala.util.E2ECrypto.init(applicationContext)
                    val rawText = (data["messageText"] ?: data["content"] ?: "").let {
                        if (com.example.mikayala.util.E2ECrypto.isEncrypted(it)) com.example.mikayala.util.E2ECrypto.decrypt(it) ?: "Nouveau message 🔒" else it
                    }
                    val isReply = !data["replyToId"].isNullOrEmpty()
                    val messageId = data["messageId"] ?: "msg_${System.currentTimeMillis()}"

                    val (displayedTitle, displayedText) = resolveMessageDisplay(
                        type = type,
                        privacyMode = privacyMode,
                        rawSender = rawSender,
                        rawText = rawText,
                        isReply = isReply
                    )

                    // Conversation ouverte et visible : le message s'affiche déjà, pas de notification en double
                    val chatVisible = com.example.mikayala.util.AppForeground.isResumed &&
                        com.example.mikayala.util.P2PSocketManager.isChatScreenActive
                    if (!chatVisible) {
                        NotificationHelper.showNewMessageNotification(
                            context = applicationContext,
                            senderName = displayedTitle,
                            messageText = displayedText,
                            messageId = messageId,
                            coupleId = coupleId
                        )
                    }

                }
                "vault_add" -> {
                    val partnerName = data["partnerName"] ?: "Mon Amour"
                    val itemTitle = data["itemTitle"] ?: "Souvenir secret"
                    NotificationHelper.showVaultItemAddedNotification(
                        context = applicationContext,
                        partnerName = partnerName,
                        itemTitle = itemTitle
                    )
                }
                "game" -> {
                    val partnerName = data["partnerName"] ?: "Mon Amour"
                    val gameTitle = data["gameTitle"] ?: "Quiz de complicité"
                    NotificationHelper.showGameActivityNotification(
                        context = applicationContext,
                        partnerName = partnerName,
                        gameTitle = gameTitle
                    )
                }
                "game_turn" -> {
                    val partnerName = data["partnerName"] ?: "Mon Amour"
                    val gameTitle = data["gameTitle"] ?: "Jeu de couple"
                    NotificationHelper.showGameTurnNotification(
                        context = applicationContext,
                        partnerName = partnerName,
                        gameTitle = gameTitle
                    )
                }
                "anniversary" -> {
                    val text = data["message"] ?: "C'est notre anniversaire aujourd'hui ! 💕"
                    NotificationHelper.showAnniversaryNotification(
                        context = applicationContext,
                        anniversaryText = text
                    )
                }
                "calendar_event" -> {
                    NotificationHelper.showCalendarEventNotification(
                        context = applicationContext,
                        eventTitle = data["eventTitle"] ?: "Événement du couple",
                        eventDate = data["eventDate"] ?: "",
                        location = data["location"] ?: ""
                    )
                }
                "cycle" -> {
                    // Données de santé : on n'affiche JAMAIS le contenu du payload (phase, dates, surnom...)
                    NotificationHelper.showCycleReminderNotification(applicationContext)
                }
                "mood_update" -> {
                    val partnerName = data["partnerName"] ?: "Mon Amour"
                    val moodEmoji = data["moodEmoji"] ?: "💖"
                    val moodLabel = data["moodLabel"] ?: "Amoureux"
                    NotificationHelper.showMoodUpdateNotification(
                        context = applicationContext,
                        partnerName = partnerName,
                        moodEmoji = moodEmoji,
                        moodLabel = moodLabel
                    )
                }
                "poll_created" -> {
                    val partnerName = data["partnerName"] ?: "Mon Amour"
                    val pollQuestion = data["pollQuestion"] ?: "Sondage de couple"
                    NotificationHelper.showPollCreatedNotification(
                        context = applicationContext,
                        partnerName = partnerName,
                        pollQuestion = pollQuestion
                    )
                }
                "love_bomb" -> {
                    val partnerName = data["partnerName"] ?: "Mon Amour"
                    // « Petit mot » de l'espace couple (même canal que « Pense à moi »)
                    val noteText = data["noteText"].orEmpty().trim()
                    if (noteText.isNotEmpty()) {
                        com.example.mikayala.util.PartnerNotesStore.addReceived(applicationContext, partnerName, noteText)
                        NotificationHelper.showPartnerNoteNotification(applicationContext, partnerName, noteText)
                        return
                    }
                    val kissCount = data["kissCount"]?.toIntOrNull() ?: 100
                    NotificationHelper.showLoveBombNotification(
                        context = applicationContext,
                        partnerName = partnerName,
                        kissCount = kissCount
                    )
                }
            }
        }

        // 2. Traitement d'un éventuel bloc notification simple si présent
        remoteMessage.notification?.let {
            val title = it.title ?: "Mikayla"
            val body = it.body ?: ""
            Log.d("FCM_NOTIFICATION", "Notification simple reçue") // contenu jamais journalisé
        }
    }
}
