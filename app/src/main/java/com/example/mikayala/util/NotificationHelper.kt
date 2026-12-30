package com.example.mikayala.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.example.mikayala.MainActivity
import com.example.mikayala.R
import com.example.mikayala.services.DirectReplyReceiver

object NotificationHelper {

    private const val CHANNEL_CALLS_ID = "mikayala_incoming_calls"
    private const val CHANNEL_LOVE_TIME_ID = "mikayala_love_time_pinned"
    private const val CHANNEL_NOTIFS_ID = "mikayala_general_notifs"
    // Canaux par catégorie (nouveaux IDs : un canal existant ne peut plus être modifié par l'app)
    private const val CHANNEL_MESSAGES_ID = "mikayala_messages_v2"
    private const val CHANNEL_GAMES_ID = "mikayala_games_v2"
    private const val CHANNEL_CALENDAR_ID = "mikayala_calendar_v2"

    private const val NOTIF_ID_CALL = 1001
    private const val CHANNEL_RING_ID = "mikayala_call_ring"
    private const val NOTIF_ID_LOVE_TIME = 1002
    private const val NOTIF_ID_CYCLE = 1003
    private const val NOTIF_ID_ANNIVERSARY = 1004
    private const val NOTIF_ID_GAME = 1005

    private data class ChannelSpec(val name: String, val description: String, val importance: Int, val vibration: LongArray)

    private fun specFor(base: String): ChannelSpec = when (base) {
        CHANNEL_CALLS_ID -> ChannelSpec("Appels entrants", "Appels vocaux et vidéo", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 1000, 500, 1000))
        CHANNEL_MESSAGES_ID -> ChannelSpec("Messages", "Messages, vocaux, photos et vidéos du partenaire", NotificationManager.IMPORTANCE_HIGH, longArrayOf(0, 120, 100, 120))
        CHANNEL_GAMES_ID -> ChannelSpec("Jeux", "Invitations et tours de jeu", NotificationManager.IMPORTANCE_DEFAULT, longArrayOf(0, 200))
        CHANNEL_CALENDAR_ID -> ChannelSpec("Calendrier", "Événements, rappels et anniversaires", NotificationManager.IMPORTANCE_DEFAULT, longArrayOf(0, 200))
        else -> ChannelSpec("Autres activités", "Coffre, humeur, sondages et rappels", NotificationManager.IMPORTANCE_DEFAULT, longArrayOf(0, 200))
    }

    /**
     * Canal à utiliser selon le profil son/vibration choisi dans l'app.
     * Android 8+ fige le son d'un canal à sa création : on utilise donc une variante de canal par
     * profil (suffixes _sv, _s, _v, _q). Si l'utilisateur a personnalisé une variante dans les réglages
     * Android, ce choix système reste prioritaire : l'application ne peut pas l'écraser.
     */
    fun alertChannel(context: Context, base: String): String {
        val profile = NotificationPrefs.alertProfile(context)
        val id = base + profile.channelSuffix
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(id) == null) {
                val spec = specFor(base)
                val channel = NotificationChannel(id, spec.name, spec.importance).apply {
                    description = spec.description
                    if (!profile.sound) setSound(null, null)
                    enableVibration(profile.vibrate)
                    vibrationPattern = if (profile.vibrate) spec.vibration else null
                }
                manager.createNotificationChannel(channel)
                // Une seule variante visible par catégorie dans les réglages Android
                for (other in SUFFIXES) {
                    val otherId = base + other
                    if (otherId != id && manager.getNotificationChannel(otherId) != null) {
                        manager.deleteNotificationChannel(otherId)
                    }
                }
            }
        }
        return id
    }

    /** Android 7 (pas de canaux) : son/vibration réglés sur chaque notification. Ignoré sur Android 8+. */
    fun applyLegacyAlerts(context: Context, builder: NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) return
        val profile = NotificationPrefs.alertProfile(context)
        var defaults = NotificationCompat.DEFAULT_LIGHTS
        if (profile.sound) defaults = defaults or NotificationCompat.DEFAULT_SOUND
        if (profile.vibrate) defaults = defaults or NotificationCompat.DEFAULT_VIBRATE
        builder.setDefaults(defaults)
        if (!profile.sound && !profile.vibrate) builder.setSilent(true)
    }

    private val SUFFIXES = listOf("_sv", "_s", "_v", "_q")

    /**
     * Crée les canaux fixes et migre les anciens canaux.
     * - Love Time (silencieux) et le canal général (canal FCM par défaut déclaré dans le manifeste).
     * - Les canaux par catégorie sont créés à la demande par alertChannel() selon le profil son/vibration.
     * - Les canaux des versions précédentes sans suffixe sont supprimés (remplacés par les variantes).
     */
    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val loveTimeChannel = NotificationChannel(
                CHANNEL_LOVE_TIME_ID,
                "Love Time Épinglé 💖",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Compteur de couple épinglé dans la barre de statut"
            }
            val generalChannel = NotificationChannel(
                CHANNEL_NOTIFS_ID,
                "Notifications générales",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications envoyées sans catégorie précise"
            }
            manager.createNotificationChannel(loveTimeChannel)
            manager.createNotificationChannel(generalChannel)

            // Migration : anciens canaux sans suffixe (remplacés par les variantes son/vibration)
            for (legacy in listOf(CHANNEL_CALLS_ID, CHANNEL_MESSAGES_ID, CHANNEL_GAMES_ID, CHANNEL_CALENDAR_ID)) {
                if (manager.getNotificationChannel(legacy) != null) manager.deleteNotificationChannel(legacy)
            }
        }
    }

    // --- 1. NOTIFICATION D'APPEL ENTRANT (Style WhatsApp avec Décrocher / Refuser) ---
    fun showIncomingCallNotification(context: Context, callerName: String, isVideo: Boolean, callId: String = "") {
        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_CALL", true)
            putExtra(com.example.mikayala.util.IntentGuard.EXTRA, com.example.mikayala.util.IntentGuard.token(context))
            putExtra("CALLER_NAME", callerName)
            putExtra("IS_VIDEO", isVideo)
            if (callId.isNotBlank()) putExtra("CALL_ID", callId)
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            context, 0, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action Décrocher 💚 : ouvre DIRECTEMENT l'appli (Android 12+ interdit d'ouvrir une activité
        // depuis un récepteur lancé par une notification : avant, « Décrocher » ne faisait rien).
        val answerIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_CALL", true)
            putExtra(com.example.mikayala.util.IntentGuard.EXTRA, com.example.mikayala.util.IntentGuard.token(context))
            putExtra("AUTO_ANSWER", true)
            putExtra("CALLER_NAME", callerName)
            putExtra("IS_VIDEO", isVideo)
            if (callId.isNotBlank()) putExtra("CALL_ID", callId)
        }
        val answerPendingIntent = PendingIntent.getActivity(
            context, 1, answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action Refuser ❌
        val declineIntent = Intent(context, com.example.mikayala.services.CallActionReceiver::class.java).apply {
            action = com.example.mikayala.services.CallActionReceiver.ACTION_DECLINE_CALL
            if (callId.isNotBlank()) putExtra("CALL_ID", callId)
        }
        val declinePendingIntent = PendingIntent.getBroadcast(
            context, 2, declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val profile = NotificationPrefs.alertProfile(context)
        val builder = NotificationCompat.Builder(context, ringChannel(context))
            .also {
                // Android 7 (sans canaux) : sonnerie du téléphone et vibration longue
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    if (profile.sound) it.setSound(ringtoneUri(), android.media.AudioManager.STREAM_RING)
                    if (profile.vibrate) it.setVibrate(RING_VIBRATION)
                }
            }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setTimeoutAfter(60_000) // l'appel est manqué au bout d'une minute
            .setContentTitle(if (isVideo) "📹 Appel Vidéo Entrant" else "📞 Appel Vocal Entrant")
            .setContentText("$callerName vous appelle...")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(true)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .addAction(R.mipmap.ic_launcher, "Refuser ❌", declinePendingIntent)
            .addAction(R.mipmap.ic_launcher, "Décrocher 💚", answerPendingIntent)

        // FLAG_INSISTENT : la sonnerie et la vibration se répètent jusqu'à Décrocher / Refuser / fin d'appel
        val notification = builder.build().apply { flags = flags or android.app.Notification.FLAG_INSISTENT }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID_CALL, notification)
    }

    private val RING_VIBRATION = longArrayOf(0, 1000, 800, 1000, 800)

    private fun ringtoneUri(): android.net.Uri = android.provider.Settings.System.DEFAULT_RINGTONE_URI

    /**
     * Canal « Sonnerie d'appel » : sonnerie du téléphone (et non le petit son de notification),
     * en boucle grâce à FLAG_INSISTENT. Respecte le choix son / vibration de l'utilisateur.
     */
    private fun ringChannel(context: Context): String {
        val profile = NotificationPrefs.alertProfile(context)
        val id = CHANNEL_RING_ID + profile.channelSuffix
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(id) == null) {
                val channel = NotificationChannel(id, "Sonnerie d'appel", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Fait sonner et vibrer le téléphone pendant un appel entrant"
                    if (profile.sound) {
                        setSound(
                            ringtoneUri(),
                            android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                    } else {
                        setSound(null, null)
                    }
                    enableVibration(profile.vibrate)
                    vibrationPattern = if (profile.vibrate) RING_VIBRATION else null
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                    setBypassDnd(false)
                }
                manager.createNotificationChannel(channel)
                for (other in SUFFIXES) {
                    val otherId = CHANNEL_RING_ID + other
                    if (otherId != id && manager.getNotificationChannel(otherId) != null) {
                        manager.deleteNotificationChannel(otherId)
                    }
                }
            }
        }
        return id
    }

    fun dismissIncomingCallNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIF_ID_CALL)
    }

    fun showCallDeclinedNotification(context: Context, partnerName: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 4, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_CALLS_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("Appel refusé")
            .setContentText("$partnerName a refusé votre appel")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID_CALL + 2, builder.build())
    }

    fun showMissedCallNotification(context: Context, callerName: String, isVideo: Boolean, callId: String = "") {
        // Appel terminé : ouvre l'historique des appels (avant, l'écran d'appel entrant s'ouvrait pour rien)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_CALLS_TAB", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 3, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_CALLS_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle(if (isVideo) "Appel vidéo manqué" else "Appel vocal manqué")
            .setContentText("Appel manqué de $callerName")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID_CALL + 1, builder.build())
    }

    // --- 2. ÉPINGLAGE DU LOVE TIME DANS LA BARRE DE NOTIFICATION ---
    fun showLoveTimeOngoingNotification(context: Context, anniversaryMs: Long, coupleNames: String) {
        createNotificationChannels(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dayMs = 24L * 60 * 60 * 1000
        val now = System.currentTimeMillis()
        val days = ((now - anniversaryMs).coerceAtLeast(0L)) / dayMs
        val sinceDate = java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.FRANCE).format(java.util.Date(anniversaryMs))

        val builder = NotificationCompat.Builder(context, CHANNEL_LOVE_TIME_ID)
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("💖 $days jours ensemble")
            .setContentText("$coupleNames · depuis le $sinceDate")
            // Chronomètre système : heures, minutes et secondes du jour en cours, en direct
            .setWhen(anniversaryMs + days * dayMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID_LOVE_TIME, builder.build())
    }

    fun cancelLoveTimeNotification(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIF_ID_LOVE_TIME)
    }

    // --- 3. RAPPEL DU CYCLE MENSTRUEL / PÉRIODE ---
    /** Texte neutre imposé : aucune donnée de cycle (phase, dates, symptômes, surnom) n'est affichée. */
    const val CYCLE_NEUTRAL_TITLE = "Mikayla"
    const val CYCLE_NEUTRAL_TEXT = "Vous avez une nouvelle notification"

    fun showCycleReminderNotification(context: Context) {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_NOTIFS_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle(CYCLE_NEUTRAL_TITLE)
            .setContentText(CYCLE_NEUTRAL_TEXT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID_CYCLE, builder.build())
    }

    // --- 4. RAPPEL D'ANNIVERSAIRE ---
    fun showAnniversaryNotification(context: Context, anniversaryText: String) {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_CALENDAR_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("🎉 Joyeux Anniversaire de Couple ! 🎉")
            .setContentText(anniversaryText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID_ANNIVERSARY, builder.build())
    }

    // --- 5. NOTIFICATION DE JEU DU PARTENAIRE ---
    fun showGameActivityNotification(context: Context, partnerName: String, gameTitle: String) {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_GAMES_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("🎮 Jeu de Couple • $partnerName")
            .setContentText("$partnerName vient de jouer à « $gameTitle » ! Découvrez son score 🔥")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID_GAME, builder.build())
    }

    // --- 6. NOTIFICATION DE NOUVEAU MESSAGE (style WhatsApp : une conversation, messages empilés) ---
    const val NOTIF_ID_CHAT = 2000
    private const val CHAT_PREFS = "mikayala_chat_notif"
    private const val CHAT_KEY = "history"
    private const val CHAT_MAX_LINES = 12

    data class ChatNotifLine(val id: String, val sender: String, val text: String, val time: Long, val coupleId: String)

    @Synchronized
    private fun loadChatHistory(context: Context): MutableList<ChatNotifLine> {
        val raw = context.getSharedPreferences(CHAT_PREFS, Context.MODE_PRIVATE).getString(CHAT_KEY, null)
            ?: return mutableListOf()
        return try {
            val arr = org.json.JSONArray(raw)
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                ChatNotifLine(o.optString("id"), o.optString("s"), o.optString("t"), o.optLong("w"), o.optString("c"))
            }
        } catch (_: Exception) { mutableListOf() }
    }

    @Synchronized
    private fun saveChatHistory(context: Context, lines: List<ChatNotifLine>) {
        val arr = org.json.JSONArray()
        for (l in lines) arr.put(org.json.JSONObject().apply {
            put("id", l.id); put("s", l.sender); put("t", l.text); put("w", l.time); put("c", l.coupleId)
        })
        context.getSharedPreferences(CHAT_PREFS, Context.MODE_PRIVATE).edit().putString(CHAT_KEY, arr.toString()).commit()
    }

    /** Messages actuellement affichés dans la notification (pour « Marquer comme lu »). */
    fun pendingChatLines(context: Context): List<ChatNotifLine> = loadChatHistory(context)

    /** Conversation ouverte / messages lus : retire la notification et vide son historique. */
    fun clearChatNotifications(context: Context) {
        saveChatHistory(context, emptyList())
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIF_ID_CHAT)
    }

    /** Indispensable après une réponse directe : Android laisse tourner le rond d'attente tant que la notification n'est pas mise à jour. */
    fun showReplyStatus(context: Context, notifId: Int, title: String, text: String) {
        createNotificationChannels(context)
        val discreet = NotificationPrefs.privacyMode(context) != "romantic"
        val isFailure = title.contains("non", ignoreCase = true) || title.contains("impossible", ignoreCase = true)
        val safeTitle = if (!discreet) title else if (isFailure) "Envoi impossible" else "Envoi en cours"
        val safeText = if (!discreet) text else if (isFailure) "Ouvre Mikayla." else "Mikayla"
        val open = PendingIntent.getActivity(
            context,
            notifId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("OPEN_CHAT", true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, CHANNEL_NOTIFS_ID)
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle(safeTitle)
            .setContentText(safeText)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .build()
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(notifId, n)
    }

    const val NOTIF_ID_VIBRATION = 3050
    private const val CHANNEL_PARTNER_VIBRATION_ID = "partner_vibration_v2"
    @Volatile private var activePartnerVibrator: android.os.Vibrator? = null

    private fun resolveVibrator(context: Context): android.os.Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
        }
    } catch (_: Exception) {
        null
    }

    /** Déclenche directement le moteur de vibration du téléphone (fiable sur Android 8+ même si le canal ignore la vibration). */
    fun startPartnerVibration(context: Context, wave: LongArray) {
        try {
            val appCtx = context.applicationContext
            val vibrator = resolveVibrator(appCtx) ?: return
            if (!vibrator.hasVibrator()) return
            try { activePartnerVibrator?.cancel() } catch (_: Exception) {}
            try { vibrator.cancel() } catch (_: Exception) {}
            activePartnerVibrator = vibrator

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = if (vibrator.hasAmplitudeControl()) {
                    val amps = IntArray(wave.size) { i -> if (i % 2 == 1) 255 else 0 }
                    android.os.VibrationEffect.createWaveform(wave, amps, -1)
                } else {
                    android.os.VibrationEffect.createWaveform(wave, -1)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val attrs = android.os.VibrationAttributes.Builder()
                        .setUsage(android.os.VibrationAttributes.USAGE_ALARM)
                        .build()
                    vibrator.vibrate(effect, attrs)
                } else {
                    val attrs = android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(effect, attrs)
                }
            } else {
                val attrs = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vibrator.vibrate(wave, -1, attrs)
            }
        } catch (e: Exception) {
            android.util.Log.w("NotificationHelper", "Impossible de faire vibrer : ${e.message}")
        }
    }

    /** Arrête immédiatement la vibration partenaire et retire la notification associée. */
    fun stopPartnerVibration(context: Context) {
        try { activePartnerVibrator?.cancel() } catch (_: Exception) {}
        activePartnerVibrator = null
        try { resolveVibrator(context.applicationContext)?.cancel() } catch (_: Exception) {}
        try {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .cancel(NOTIF_ID_VIBRATION)
        } catch (_: Exception) {}
    }

    fun showPartnerVibration(context: Context, partnerName: String, pattern: String) {
        val isLong = pattern == "long"
        val count = pattern.toIntOrNull()?.coerceIn(2, 4) ?: 2
        val wave: LongArray =
            if (isLong) LongArray(61) { if (it == 0) 0L else if (it % 2 == 1) 700L else 300L } // environ 30 s
            else LongArray(1 + 2 * count) { if (it == 0) 0L else if (it % 2 == 1) 400L else 220L }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = CHANNEL_PARTNER_VIBRATION_ID
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(channelId) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    "Vibration partenaire",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Notification affichée quand ton partenaire fait vibrer ton téléphone"
                    setSound(null, null)
                    // Le vibreur matériel est piloté directement par startPartnerVibration()
                    enableVibration(false)
                }
            )
        }
        val stop = PendingIntent.getBroadcast(
            context,
            NOTIF_ID_VIBRATION,
            Intent(context, DirectReplyReceiver::class.java).setAction(DirectReplyReceiver.ACTION_STOP_VIBRATION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openApp = PendingIntent.getActivity(
            context,
            NOTIF_ID_VIBRATION + 1,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val discreet = NotificationPrefs.privacyMode(context) != "romantic"
        manager.cancel(NOTIF_ID_VIBRATION)
        manager.notify(
            NOTIF_ID_VIBRATION,
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_mikayala)
                .setContentTitle(if (discreet) "Mikayla" else partnerName)
                .setContentText(if (discreet) "Nouvelle notification" else "pense à toi")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setSound(null)
                .setVibrate(null)
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .setDeleteIntent(stop)
                .setTimeoutAfter(if (isLong) 32_000L else 10_000L)
                .addAction(0, "Arrêter", stop)
                .build()
        )
        startPartnerVibration(context, wave)
    }

    fun showNewMessageNotification(
        context: Context,
        senderName: String,
        messageText: String,
        messageId: String = "msg_${System.currentTimeMillis()}",
        coupleId: String = "",
        silent: Boolean = false
    ) {
        val history = loadChatHistory(context)
        if (history.none { it.id == messageId }) {
            history.add(ChatNotifLine(messageId, senderName, messageText, System.currentTimeMillis(), coupleId))
        }
        while (history.size > CHAT_MAX_LINES) history.removeAt(0)
        saveChatHistory(context, history)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_CHAT", true)
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context, NOTIF_ID_CHAT, openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(DirectReplyReceiver.KEY_TEXT_REPLY)
            .setLabel("Répondre à $senderName…")
            .build()
        val replyIntent = Intent(context, DirectReplyReceiver::class.java).apply {
            action = DirectReplyReceiver.ACTION_REPLY
            putExtra(DirectReplyReceiver.NOTIFICATION_ID_KEY, NOTIF_ID_CHAT)
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context, NOTIF_ID_CHAT, replyIntent,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
        )
        val replyAction = NotificationCompat.Action.Builder(R.drawable.ic_stat_mikayala, "Répondre", replyPendingIntent)
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()

        val markReadIntent = Intent(context, DirectReplyReceiver::class.java).apply {
            action = DirectReplyReceiver.ACTION_MARK_READ
        }
        val markReadPendingIntent = PendingIntent.getBroadcast(
            context, NOTIF_ID_CHAT + 1, markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val markReadAction = NotificationCompat.Action.Builder(R.drawable.ic_stat_mikayala, "Marquer comme lu", markReadPendingIntent)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build()

        val me = androidx.core.app.Person.Builder().setName("Moi").build()
        val style = NotificationCompat.MessagingStyle(me)
        for (line in history) {
            val person = androidx.core.app.Person.Builder().setName(line.sender.ifBlank { senderName }).build()
            style.addMessage(line.text, line.time, person)
        }

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_MESSAGES_ID))
            .also {
                if (silent) it.setSilent(true)
                else applyLegacyAlerts(context, it)
            }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle(senderName)
            .setContentText(if (history.size > 1) "${history.size} nouveaux messages" else messageText)
            .setStyle(style)
            .setNumber(history.size)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent)
            .addAction(replyAction)
            .addAction(markReadAction)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIF_ID_CHAT, builder.build())
    }

    fun showCalendarEventNotification(context: Context, eventTitle: String, eventDate: String, location: String = "") {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val text = if (location.isNotBlank()) "À $eventDate • Lieu: $location" else "À $eventDate"

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_CALENDAR_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("📅 Rappel d'Événement : $eventTitle")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(eventTitle.hashCode(), builder.build())
    }

    // --- 8. NOTIFICATION DE TOUR DE JEU ("C'est à ton tour de jouer !") ---
    fun showGameTurnNotification(context: Context, partnerName: String, gameTitle: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_GAMES", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_GAMES_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("🎮 C'est à ton tour de jouer !")
            .setContentText("$partnerName a validé son coup dans « $gameTitle ». À toi de jouer ! 🔥")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(3001, builder.build())
    }

    // --- 9. NOTIFICATION PROXIMITÉ HORS-LIGNE (SOCKET / P2P) AVEC QUICK REPLY ---
    fun showProximityMessageNotification(
        context: Context,
        senderName: String,
        content: String,
        isFile: Boolean = false
    ) {
        // Catégorie Messages désactivée : rien n'est affiché (pas de son ni de vibration)
        if (!NotificationPrefs.isEnabled(context, NotificationPrefs.Category.MESSAGES)) return

        val notifId = ("p2p_" + System.currentTimeMillis()).hashCode()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_CHAT", true)
            putExtra("P2P_MODE", true)
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(DirectReplyReceiver.KEY_TEXT_REPLY)
            .setLabel("Répondre en mode Proximité...")
            .build()

        val replyIntent = Intent(context, DirectReplyReceiver::class.java).apply {
            action = DirectReplyReceiver.ACTION_REPLY
            putExtra(DirectReplyReceiver.NOTIFICATION_ID_KEY, notifId)
            putExtra("IS_P2P", true)
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId,
            replyIntent,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
        )

        val replyAction = NotificationCompat.Action.Builder(
            R.mipmap.ic_launcher,
            "Répondre 💬",
            replyPendingIntent
        ).addRemoteInput(remoteInput).build()

        val displayText = if (isFile) "📁 Fichier reçu en mode Proximité : $content" else "⚡ [Mode Proximité] $content"

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_MESSAGES_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("📡 Proximité • $senderName")
            .setContentText(displayText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent)
            .addAction(replyAction)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(notifId, builder.build())
    }

    // --- 10. NOTIFICATION COFFRE-FORT SECRET ---
    fun showVaultItemAddedNotification(context: Context, partnerName: String, itemTitle: String) {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_NOTIFS_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("🔒 Coffre-Fort Intime • $partnerName")
            .setContentText("$partnerName a ajouté un nouveau souvenir secret (« $itemTitle ») ! ✨")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(3002, builder.build())
    }

    // --- 11. NOTIFICATION HUMEUR DU JOUR ---
    fun showMoodUpdateNotification(context: Context, partnerName: String, moodEmoji: String, moodLabel: String) {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_NOTIFS_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("🎭 Humeur du Jour • $partnerName")
            .setContentText("$partnerName se sent $moodEmoji $moodLabel aujourd'hui. Envoie-lui un mot doux ! 💕")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(3003, builder.build())
    }

    // --- 12. NOTIFICATION SONDAGE DE COUPLE ---
    fun showPollCreatedNotification(context: Context, partnerName: String, pollQuestion: String) {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_NOTIFS_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("📊 Sondage de Couple • $partnerName")
            .setContentText("$partnerName demande : « $pollQuestion » ! Donne ton avis 🗳️")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(3004, builder.build())
    }

    // --- 13. NOTIFICATION BISOU VOLANT / LOVE BOMB ---
    fun showLoveBombNotification(context: Context, partnerName: String, kissCount: Int = 100) {
        val intent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_NOTIFS_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("💋 Bisou Volant Envoyé ! 💖")
            .setContentText("$partnerName vient de t'envoyer $kissCount bisous virtuels ! Pluie d'amour 🌧️💕")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(3005, builder.build())
    }

    /** « Petit mot » du partenaire (espace couple) : une vraie notification, sans message dans le chat. */
    fun showPartnerNoteNotification(context: Context, partnerName: String, noteText: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("OPEN_NOTES", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 3006, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, alertChannel(context, CHANNEL_NOTIFS_ID))
            .also { applyLegacyAlerts(context, it) }
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle("$partnerName 💜")
            .setContentText(noteText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(noteText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(3006 + (System.currentTimeMillis() % 1000).toInt(), builder.build())
    }
}
