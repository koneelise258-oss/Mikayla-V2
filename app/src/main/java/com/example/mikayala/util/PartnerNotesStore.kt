package com.example.mikayala.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Historique des « petits mots » (envoyés et reçus) gardé sur le téléphone,
 * plus les petits mots personnalisés enregistrés par l'utilisateur.
 */
object PartnerNotesStore {
    data class Note(val text: String, val fromMe: Boolean, val author: String, val timestamp: Long)

    private const val PREFS = "mikayala_partner_notes"
    private const val KEY_HISTORY = "history_v1"
    private const val KEY_CUSTOM = "custom_presets_v1"
    private const val MAX = 60

    private val _history = MutableStateFlow<List<Note>>(emptyList())
    val history: StateFlow<List<Note>> = _history.asStateFlow()
    private val _custom = MutableStateFlow<List<String>>(emptyList())
    val custom: StateFlow<List<String>> = _custom.asStateFlow()
    @Volatile private var loaded = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val arr = JSONArray(prefs(context).getString(KEY_HISTORY, "[]"))
            _history.value = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Note(o.optString("t"), o.optBoolean("me"), o.optString("a"), o.optLong("ts"))
            }
        } catch (_: Exception) {}
        try {
            val arr = JSONArray(prefs(context).getString(KEY_CUSTOM, "[]"))
            _custom.value = (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {}
    }

    fun addSent(context: Context, text: String) = add(context, Note(text, true, "", System.currentTimeMillis()))

    fun addReceived(context: Context, author: String, text: String) =
        add(context, Note(text, false, author, System.currentTimeMillis()))

    @Synchronized
    private fun add(context: Context, note: Note) {
        load(context)
        val list = (listOf(note) + _history.value).take(MAX)
        _history.value = list
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("t", it.text).put("me", it.fromMe).put("a", it.author).put("ts", it.timestamp)) }
        prefs(context).edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    @Synchronized
    fun saveCustom(context: Context, text: String) {
        load(context)
        val t = text.trim().take(180)
        if (t.isEmpty() || t in _custom.value) return
        setCustom(context, (_custom.value + t).takeLast(20))
    }

    @Synchronized
    fun removeCustom(context: Context, text: String) {
        load(context)
        setCustom(context, _custom.value - text)
    }

    private fun setCustom(context: Context, list: List<String>) {
        _custom.value = list
        val arr = JSONArray(); list.forEach { arr.put(it) }
        prefs(context).edit().putString(KEY_CUSTOM, arr.toString()).apply()
    }

    @Synchronized
    fun clearHistory(context: Context) {
        _history.value = emptyList()
        prefs(context).edit().remove(KEY_HISTORY).apply()
    }
}
