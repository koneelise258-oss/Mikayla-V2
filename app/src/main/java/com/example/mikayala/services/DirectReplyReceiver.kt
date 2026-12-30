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
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager)
                .cancel(NotificationHelper.NOTIF_ID_VIBRATION)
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
                val lines = NotificationHelper.pendingChatLines(app)
                val messageId = MikayalaRepository.getInstance(app).queueTextMessage(reply)
                NotificationHelper.clearChatNotifications(app)
                if (messageId == null) {
                    // Rien n'est perdu : le texte reste visible dans la notification
                    NotificationHelper.showReplyStatus(app, notifId, "Réponse non envoyée, ouvre Mikayla", reply)
                } else {
                    NotificationHelper.showReplyStatus(app, notifId, "Envoi de ta réponse…", reply)
                    val coupleId = lines.firstOrNull { it.coupleId.isNotBlank() }?.coupleId.orEmpty()
                    OutgoingMessageWorker.enqueue(
                        app,
                        messageId,
                        coupleId,
                        lines.filter { it.coupleId == coupleId && !it.id.startsWith("msg_") }.map { it.id },
                        notifId
                    )
                }
            } catch (e: Exception) {
                Log.e("DirectReplyReceiver", "Réponse directe : ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }
}
