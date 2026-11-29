package com.example.mikayala.util

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Code secret propre au Coffre (différent du code de l'application).
 * Seule une empreinte salée (SHA-256) est enregistrée sur le téléphone, jamais le code lui-même.
 */
object VaultLock {
    private const val PREFS = "mikayala_vault_lock"
    private const val KEY_HASH = "pin_hash"
    private const val KEY_SALT = "pin_salt"
    private const val KEY_BIO = "biometric"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hasPin(context: Context): Boolean = !prefs(context).getString(KEY_HASH, null).isNullOrBlank()

    fun isValidFormat(pin: String): Boolean = pin.length in 4..8 && pin.all { it.isDigit() }

    private fun hash(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + ":" + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun setPin(context: Context, pin: String): Boolean {
        if (!isValidFormat(pin)) return false
        val saltBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val salt = saltBytes.joinToString("") { "%02x".format(it) }
        prefs(context).edit().putString(KEY_SALT, salt).putString(KEY_HASH, hash(pin, salt)).apply()
        return true
    }

    fun check(context: Context, pin: String): Boolean {
        val p = prefs(context)
        val salt = p.getString(KEY_SALT, null) ?: return false
        val expected = p.getString(KEY_HASH, null) ?: return false
        return MessageDigest.isEqual(hash(pin, salt).toByteArray(), expected.toByteArray())
    }

    fun removePin(context: Context) {
        prefs(context).edit().remove(KEY_HASH).remove(KEY_SALT).remove(KEY_BIO).apply()
    }

    fun biometricEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_BIO, true)

    fun setBiometricEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BIO, enabled).apply()
    }
}
