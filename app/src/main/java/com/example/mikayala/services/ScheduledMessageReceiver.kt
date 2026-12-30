package com.example.mikayala.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.util.NotificationHelper
import com.example.mikayala.util.ScheduledMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScheduledMessageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(ScheduledMessages.EXTRA_ID).orEmpty()
        if (id.isBlank()) return
        val app = context.applicationContext
        // Retire d'abord le message de la liste pour garantir l'absence de doublon
        val msg = ScheduledMessages.remove(app, id) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = MikayalaRepository.getInstance(app)
                val messageUuid = repo.queueTextMessage(msg.text, msg.silent)
                if (messageUuid != null) {
                    OutgoingMessageWorker.enqueue(
                        context = app,
                        messageId = messageUuid,
                        coupleId = repo.activeCoupleSpace.value.id
                    )
                } else {
                    ScheduledMessages.restore(app, msg)
                    NotificationHelper.showReplyStatus(
                        app,
                        4050 + (msg.id.hashCode() and 0xFF),
                        "Message programmé non envoyé",
                        "Ouvre Mikayla pour envoyer : ${msg.text.take(60)}"
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}
