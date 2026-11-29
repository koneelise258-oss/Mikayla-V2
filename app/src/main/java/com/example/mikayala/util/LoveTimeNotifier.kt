package com.example.mikayala.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Compteur « Love Time » épinglé dans la barre de notification (option dans Espace couple > Love Time
 * et dans Paramètres). Le nombre de jours est dans le titre ; les heures, minutes et secondes du jour
 * en cours défilent en direct grâce au chronomètre système (aucune batterie consommée par l'app).
 * Une alarme met à jour le nombre de jours à chaque nouveau jour.
 */
object LoveTimeNotifier {
    private const val PREFS = "mikayala_prefs"
    const val KEY_ENABLED = "love_time_pinned_enabled"
    private const val KEY_ANNIVERSARY = "love_anniversary_ms"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val REQUEST_CODE = 7301

    fun isEnabled(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        refresh(context)
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        try {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val anniversary = prefs.getLong(KEY_ANNIVERSARY, 0L)
            if (!prefs.getBoolean(KEY_ENABLED, false) || anniversary <= 0L) {
                NotificationHelper.cancelLoveTimeNotification(app)
                cancelAlarm(app)
                return
            }
            val me = prefs.getString("display_name", "")?.takeIf { it.isNotBlank() } ?: "Moi"
            val partner = prefs.getString("partner_custom_nickname", "")?.takeIf { it.isNotBlank() }
                ?: prefs.getString("fb_partner_name", "")?.takeIf { it.isNotBlank() }
                ?: prefs.getString("partner_name", "")?.takeIf { it.isNotBlank() }
                ?: "Mon amour"
            NotificationHelper.showLoveTimeOngoingNotification(app, anniversary, "$me & $partner")
            scheduleNextDay(app, anniversary)
        } catch (e: Exception) {
            Log.w("LoveTimeNotifier", "refresh: ${e.message}")
        }
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(context, LoveTimeReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun scheduleNextDay(context: Context, anniversary: Long) {
        val now = System.currentTimeMillis()
        val days = ((now - anniversary).coerceAtLeast(0L)) / DAY_MS
        val next = anniversary + (days + 1) * DAY_MS + 1_000L
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        // Alarme non exacte : aucune autorisation spéciale, quelques minutes de décalage au pire
        am.set(AlarmManager.RTC, next, pendingIntent(context))
    }

    private fun cancelAlarm(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(pendingIntent(context))
    }
}

/** Nouveau jour (ou redémarrage) : met à jour le compteur épinglé. */
class LoveTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LoveTimeNotifier.refresh(context)
    }
}
