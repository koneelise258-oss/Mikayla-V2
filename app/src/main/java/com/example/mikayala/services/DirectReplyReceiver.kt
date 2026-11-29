package com.example.mikayala.services

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.example.mikayala.R
import com.example.mikayala.data.repository.MikayalaRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

class DirectReplyReceiver : BroadcastReceiver() {

    companion object {
        const val KEY_TEXT_REPLY = "key_text_reply"
        const val NOTIFICATION_ID_KEY = "notification_id"
        const val CHANNEL_NOTIFS_ID = "mikayala_general_notifs"
        const val ACTION_REPLY = "com.example.mikayala.ACTION_REPLY"
        const val ACTION_MARK_READ = "com.example.mikayala.ACTION_MARK_READ"

        /** Accusé « lu » (deux traits bleus) pour les messages affichés dans la notification. */
        suspend fun markNotificationMessagesRead(context: Context) {
            val lines = com.example.mikayala.util.NotificationHelper.pendingChatLines(context)
            com.example.mikayala.util.NotificationHelper.clearChatNotifications(context)
            val byCouple = lines.filter { it.coupleId.isNotBlank() && !it.id.startsWith("msg_") }.groupBy { it.coupleId }
            if (byCouple.isEmpty()) return
            val repository = MikayalaRepository.getInstance(context.applicationContext)
            if (!repository.userSettings.value.readReceiptsEnabled) return
            for ((coupleId, group) in byCouple) {
                val ids = group.map { it.id }
                try {
                    if (repository.isFirebaseMode()) {
                        val svc = com.example.mikayala.data.firebase.FirebaseService.getInstance(context.applicationContext)
                        svc.awaitSessionReady(5_000L)
                        svc.markMessagesReadIds(coupleId, ids)
                    } else {
                        val svc = com.example.mikayala.data.SupabaseService.getInstance()
                        svc.awaitSessionReady()
                        svc.markMessagesReadIds(coupleId, ids)
                    }
                } catch (e: Exception) {
                    Log.w("DirectReplyReceiver", "Accusé de lecture impossible : ${e.message}")
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_MARK_READ) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try { markNotificationMessagesRead(context) } finally { pending.finish() }
            }
            return
        }
        val remoteInput = RemoteInput.getResultsFromIntent(intent)
        if (remoteInput != null) {
            val replyText = remoteInput.getCharSequence(KEY_TEXT_REPLY)?.toString()
            val notifId = intent.getIntExtra(NOTIFICATION_ID_KEY, 2001)

            if (!replyText.isNullOrBlank()) {
                Log.d("DirectReplyReceiver", "Réponse rapide reçue depuis la notification : $replyText")
                val pendingResult = goAsync()

                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val repository = MikayalaRepository.getInstance(context.applicationContext)
                        // App fermée : attendre le rechargement de la session avant d'envoyer
                        if (repository.isFirebaseMode()) {
                            com.example.mikayala.data.firebase.FirebaseService
                                .getInstance(context.applicationContext)
                                .awaitSessionReady(5_000L)
                        } else {
                            com.example.mikayala.data.SupabaseService.getInstance().awaitSessionReady()
                        }
                        // Répondre = avoir lu (comme WhatsApp)
                        markNotificationMessagesRead(context)
                        repository.sendMessage(replyText)
                        // Attendre la confirmation réelle du serveur (le message reste sinon en attente
                        // et sera renvoyé automatiquement à la prochaine ouverture)
                        val confirmed = kotlinx.coroutines.withTimeoutOrNull(15_000L) {
                            repository.allMessages.first { list ->
                                val mine = list.lastOrNull { it.content == replyText && repository.isMessageFromMe(it) }
                                mine != null && mine.status != "pending" && mine.status != "failed"
                            }
                        } != null

                        // Mettre à jour la notification pour indiquer que le message a été envoyé
                        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        val updatedNotif = NotificationCompat.Builder(context, CHANNEL_NOTIFS_ID)
                            .setSmallIcon(R.drawable.ic_stat_mikayala)
                            .setContentTitle(if (confirmed) "Message envoyé" else "Réponse en attente d'envoi")
                            .setContentText(replyText)
                            .setTimeoutAfter(3000)
                            .build()

                        manager.notify(notifId, updatedNotif)
                    } catch (e: Exception) {
                        Log.e("DirectReplyReceiver", "Erreur lors de l'envoi de la réponse directe : ${e.message}", e)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
