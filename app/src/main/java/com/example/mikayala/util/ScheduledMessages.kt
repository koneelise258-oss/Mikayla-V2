package com.example.mikayala.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.services.OutgoingMessageWorker
import com.example.mikayala.services.ScheduledMessageReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class ScheduledMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val at: Long,
    val silent: Boolean = false
)

object ScheduledMessages {
    private const val PREFS = "mikayala_prefs"
    private const val KEY = "scheduled_messages"
    const val EXTRA_ID = "scheduled_message_id"

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    @Volatile private var loaded = false

    private val _items = MutableStateFlow<List<ScheduledMessage>>(emptyList())
    val items: StateFlow<List<ScheduledMessage>> = _items.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun ensureLoaded(context: Context): List<ScheduledMessage> {
        synchronized(lock) {
            if (!loaded) {
                val raw = prefs(context).getString(KEY, null).orEmpty()
                val parsed = if (raw.isBlank()) emptyList() else try {
                    json.decodeFromString<List<ScheduledMessage>>(raw)
                } catch (_: Exception) {
                    emptyList()
                }
                _items.value = parsed.sortedBy { it.at }
                loaded = true
            }
            return _items.value
        }
    }

    private fun save(context: Context, list: List<ScheduledMessage>) {
        val sorted = list.sortedBy { it.at }
        _items.value = sorted
        prefs(context).edit().putString(KEY, json.encodeToString(sorted)).apply()
    }

    fun list(context: Context): List<ScheduledMessage> = ensureLoaded(context)

    fun add(context: Context, message: ScheduledMessage) {
        val app = context.applicationContext
        val clean = message.copy(text = message.text.trim())
        if (clean.text.isEmpty()) return
        synchronized(lock) {
            val current = ensureLoaded(app).filterNot { it.id == clean.id }
            save(app, current + clean)
        }
        if (clean.at <= System.currentTimeMillis()) {
            dispatchDue(app, clean.id)
        } else {
            scheduleAlarm(app, clean)
        }
    }

    /** Utilisé en cas d'échec temporaire pour remettre le message sans boucler immédiatement. */
    fun restore(context: Context, message: ScheduledMessage) {
        val app = context.applicationContext
        synchronized(lock) {
            val current = ensureLoaded(app).filterNot { it.id == message.id }
            save(app, current + message)
        }
        scheduleAlarm(app, message.copy(at = maxOf(message.at, System.currentTimeMillis() + 60_000L)))
    }

    fun update(context: Context, message: ScheduledMessage) {
        val app = context.applicationContext
        val clean = message.copy(text = message.text.trim())
        if (clean.text.isEmpty()) return
        cancelAlarm(app, clean.id)
        synchronized(lock) {
            val current = ensureLoaded(app).filterNot { it.id == clean.id }
            save(app, current + clean)
        }
        if (clean.at <= System.currentTimeMillis()) {
            dispatchDue(app, clean.id)
        } else {
            scheduleAlarm(app, clean)
        }
    }

    fun remove(context: Context, id: String): ScheduledMessage? {
        val app = context.applicationContext
        cancelAlarm(app, id)
        synchronized(lock) {
            val current = ensureLoaded(app)
            val removed = current.firstOrNull { it.id == id } ?: return null
            save(app, current.filterNot { it.id == id })
            return removed
        }
    }

    fun rescheduleAll(context: Context) {
        val app = context.applicationContext
        val current = ensureLoaded(app)
        if (current.isEmpty()) return
        val now = System.currentTimeMillis()
        current.forEach { msg ->
            if (msg.at <= now) {
                dispatchDue(app, msg.id)
            } else {
                scheduleAlarm(app, msg)
            }
        }
    }

    private fun pendingIntent(context: Context, id: String): PendingIntent {
        val intent = Intent(context, ScheduledMessageReceiver::class.java).apply {
            action = "com.example.mikayala.ACTION_SEND_SCHEDULED_$id"
            putExtra(EXTRA_ID, id)
        }
        return PendingIntent.getBroadcast(
            context,
            id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleAlarm(context: Context, message: ScheduledMessage) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = maxOf(message.at, System.currentTimeMillis() + 1_000L)
        try {
            CycleAndCalendarScheduler.setAlarm(alarmManager, triggerAt, pendingIntent(context, message.id))
        } catch (_: SecurityException) {
        }
    }

    private fun cancelAlarm(context: Context, id: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context, id))
    }

    /** Déclenche tout de suite un message arrivé à échéance (retiré d'abord pour éviter tout doublon). */
    fun dispatchDue(context: Context, id: String) {
        val app = context.applicationContext
        val msg = remove(app, id) ?: return
        val repo = MikayalaRepository.getInstance(app)
        val messageUuid = repo.queueTextMessage(msg.text, msg.silent)
        if (messageUuid != null) {
            OutgoingMessageWorker.enqueue(
                context = app,
                messageId = messageUuid,
                coupleId = repo.activeCoupleSpace.value.id
            )
        } else {
            restore(app, msg)
            NotificationHelper.showReplyStatus(
                app,
                4050 + (msg.id.hashCode() and 0xFF),
                "Message programmé non envoyé",
                "Ouvre Mikayla pour envoyer : ${msg.text.take(60)}"
            )
        }
    }
}
