package com.example.mikayala.util

import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.security.SecureRandom

/**
 * L'écran principal peut être ouvert par d'autres applis (icône, raccourcis). Les ordres sensibles
 * (« décrocher l'appel », « ouvrir l'appel ») ne sont acceptés que s'ils viennent des notifications
 * de Mikayla : elles portent un jeton secret propre à cette installation.
 * Avant, n'importe quelle appli installée pouvait envoyer AUTO_ANSWER et décrocher un appel à votre insu.
 */
object IntentGuard {
    private const val PREFS = "mikayala_intent_guard"
    private const val KEY = "token"
    const val EXTRA = "MIK_TOKEN"
    private val SENSITIVE = listOf("AUTO_ANSWER", "OPEN_CALL", "CALL_ID", "IS_VIDEO", "CALLER_NAME")

    @Synchronized
    fun token(context: Context): String {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.getString(KEY, null)?.let { return it }
        val t = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        p.edit().putString(KEY, t).apply()
        return t
    }

    fun sign(context: Context, intent: Intent): Intent = intent.putExtra(EXTRA, token(context))

    /** Retire les ordres sensibles si l'intention ne vient pas de Mikayla. */
    fun filter(context: Context, extras: Bundle?): Bundle? {
        if (extras == null) return null
        if (extras.getString(EXTRA) == token(context)) return extras
        val hasSensitive = SENSITIVE.any { extras.containsKey(it) }
        if (!hasSensitive) return extras
        return Bundle(extras).apply { SENSITIVE.forEach { remove(it) } }
    }
}
