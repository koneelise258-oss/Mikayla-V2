package com.example.mikayala.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DirectReplyReceiver : BroadcastReceiver() {

    companion object {
        const val KEY_TEXT_REPLY = "key_text_reply"
        const val NOTIFICATION_ID_KEY = "notification_id"
        const val CHANNEL_NOTIFS_ID = "mikayala_general_notifs"
        const val ACTION_REPLY = "com.example.mikayala.ACTION_REPLY"
        const val ACTION_MARK_READ = "com.example.mikayala.ACTION_MARK_READ"
        const val ACTION_STOP_VIBRATION = "com.example.mikayala.ACTION_STOP_VIBRATION"

        /** Accusé « lu » (deux traits bleus) pour les messages affichés dans la notification. */
        suspend fun markNotificationMessagesRead(context: Context) {
            val lines = NotificationHelper.pendingChatLines(context)
            NotificationHelper.clearChatNotifications(context)
            val byCouple = lines.filter { it.coupleId.isNotBlank() && !it.id.startsWith("msg_") }.groupBy { it.coupleId }
            if (byCouple.isEmpty()) return
            val repository = MikayalaRepository.getInstance(context.applicationContext)
            if (!repository.userSettings.value.readReceiptsEnabled) return
            for ((coupleId, group) in byCouple) {
                val ids = group.map { it.id }
                try {
                    val svc = com.example.mikayala.data.SupabaseService.getInstance()
                    svc.awaitSessionReady()
                    svc.markMessagesReadIds(coupleId, ids)
                } catch (e: Exception) {
                    Log.w("DirectReplyReceiver", "Accusé de lecture impossible : ${e.message}")
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_STOP_VIBRATION) {
            NotificationHelper.stopPartnerVibration(context)
            return
        }
        if (intent.action == ACTION_MARK_READ) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try { markNotificationMessagesRead(context) } finally { pending.finish() }
            }
            return
        }
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_TEXT_REPLY)?.toString()?.trim()
        if (reply.isNullOrEmpty()) return
        val notifId = intent.getIntExtra(NOTIFICATION_ID_KEY, 2001)
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                com.example.mikayala.util.E2ECrypto.init(app)
                val lines = NotificationHelper.pendingChatLines(app)
                val repo = MikayalaRepository.getInstance(app)
                val messageId = repo.queueTextMessage(reply)
                if (messageId == null) {
                    Log.w("DirectReplyReceiver", "queueTextMessage a retourné null (couple non prêt)")
                    NotificationHelper.showReplyStatus(app, notifId, "Réponse non envoyée, ouvre Mikayla", reply)
                    return@launch
                }

                NotificationHelper.clearChatNotifications(app)
                // Indispensable pour arrêter le rond de chargement de la notification sur Android
                NotificationHelper.showReplyStatus(app, notifId, "Envoi de ta réponse…", reply)

                val coupleId = lines.firstOrNull { it.coupleId.isNotBlank() }?.coupleId.orEmpty()
                val readIds = lines.filter { it.coupleId == coupleId && !it.id.startsWith("msg_") }.map { it.id }

                // Envoi IMMÉDIAT dans la fenêtre goAsync() : sur Android 12–16, WorkManager est souvent
                // retardé ou bloqué en arrière-plan (Doze / optimisation batterie).
                val sentNow = try {
                    kotlinx.coroutines.withTimeoutOrNull(7_500L) {
                        repo.deliverQueuedMessage(messageId, sessionTimeoutMs = 3_500L)
                    } ?: false
                } catch (e: Exception) {
                    Log.w("DirectReplyReceiver", "Envoi immédiat échoué : ${e.message}")
                    false
                }

                if (sentNow) {
                    if (coupleId.isNotBlank() && readIds.isNotEmpty() && repo.userSettings.value.readReceiptsEnabled) {
                        try {
                            com.example.mikayala.data.SupabaseService.getInstance().markMessagesReadIds(coupleId, readIds)
                        } catch (_: Exception) {}
                    }
                    if (NotificationHelper.pendingChatLines(app).isEmpty()) {
                        androidx.core.app.NotificationManagerCompat.from(app).cancel(notifId)
                    }
                } else {
                    // Repli automatique via WorkManager si hors-ligne / session pas encore renouvelée
                    NotificationHelper.showReplyStatus(app, notifId, "En attente de réseau…", reply)
                    OutgoingMessageWorker.enqueue(app, messageId, coupleId, readIds, notifId)
                }
            } catch (e: Exception) {
                Log.e("DirectReplyReceiver", "Réponse directe : ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }
}
