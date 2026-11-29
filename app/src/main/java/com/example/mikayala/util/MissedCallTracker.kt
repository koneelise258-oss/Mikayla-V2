package com.example.mikayala.util

import android.content.Context

/**
 * Évite d'afficher deux fois la même notification d'appel manqué : elle peut venir du push
 * "call_cancelled" (application fermée) ET de l'écouteur Firestore (application ouverte).
 * Un appel décroché ou refusé ici est aussi marqué, pour ne jamais être signalé comme manqué.
 */
object MissedCallTracker {
    private const val PREFS = "mikayala_call_tracker"
    private const val KEY = "handled_call_ids"
    private const val MAX_IDS = 80

    /** true si cet appel n'avait jamais été traité (et le marque comme traité). */
    @Synchronized
    fun markNotified(context: Context, callId: String): Boolean {
        if (callId.isBlank()) return true
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ids = (prefs.getString(KEY, "") ?: "").split(',').filter { it.isNotBlank() }.toMutableList()
        if (callId in ids) return false
        ids.add(callId)
        while (ids.size > MAX_IDS) ids.removeAt(0)
        prefs.edit().putString(KEY, ids.joinToString(",")).commit()
        return true
    }

    fun wasHandled(context: Context, callId: String): Boolean {
        if (callId.isBlank()) return false
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return (prefs.getString(KEY, "") ?: "").split(',').contains(callId)
    }
}
