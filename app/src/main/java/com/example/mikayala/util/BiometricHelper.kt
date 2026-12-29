package com.example.mikayala.util

import android.content.Context
import android.util.Log
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Biométrie via la bibliothèque officielle AndroidX : fonctionne dès Android 6 (empreinte),
 * y compris sur les téléphones Android 8 / Go (ex. Infinix Hot 8 Lite). L'ancienne version
 * utilisait l'API système réservée à Android 9+ et désactivait la biométrie en dessous.
 */
object BiometricHelper {

    // BIOMETRIC_WEAK inclut aussi les capteurs « forts » (empreinte) : le plus large possible
    private const val AUTHENTICATORS = BIOMETRIC_WEAK

    private fun systemStatus(context: Context): Int = try {
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS)
    } catch (e: Throwable) {
        Log.w("BiometricHelper", "État biométrique illisible : ${e.message}")
        BiometricManager.BIOMETRIC_STATUS_UNKNOWN
    }

    /** true = lecture directe du capteur ; false = fenêtre du système. */
    private fun useDirectSensor(context: Context): Boolean {
        if (LegacyFingerprint.isNeeded()) return true
        if (android.os.Build.VERSION.SDK_INT > android.os.Build.VERSION_CODES.Q) return false
        val status = systemStatus(context)
        val systemWorks = status == BiometricManager.BIOMETRIC_SUCCESS ||
            status == BiometricManager.BIOMETRIC_STATUS_UNKNOWN ||
            status == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
        return !systemWorks && LegacyFingerprint.state(context) == LegacyFingerprint.State.READY
    }

    /** Vrai si le téléphone a un capteur utilisable (même si aucune empreinte n'est encore enregistrée). */
    fun isBiometricAvailable(context: Context): Boolean {
        if (useDirectSensor(context)) return LegacyFingerprint.state(context) != LegacyFingerprint.State.UNAVAILABLE
        return when (systemStatus(context)) {
            BiometricManager.BIOMETRIC_SUCCESS,
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN,
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> true
            else -> false
        }
    }

    private fun findActivity(context: Context): FragmentActivity? {
        var c = context
        while (c is android.content.ContextWrapper) {
            if (c is FragmentActivity) return c
            c = c.baseContext
        }
        return null
    }

    /**
     * Déclenche l'invite d'authentification biométrique (empreinte, ou visage si le téléphone
     * le propose aux applications).
     */
    fun authenticate(
        context: Context,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val activity = findActivity(context)
        if (activity == null) {
            onError("Impossible de lancer la biométrie")
            return
        }
        if (useDirectSensor(activity)) {
            LegacyFingerprint.authenticate(activity, onSuccess, onError)
            return
        }

        when (systemStatus(activity)) {
            BiometricManager.BIOMETRIC_SUCCESS,
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN -> Unit
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                onError("Aucune empreinte enregistrée : ajoutez-en une dans les paramètres du téléphone")
                return
            }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
                onError("Biométrie non disponible sur ce téléphone")
                return
            }
            else -> {
                onError("Biométrie non disponible pour le moment")
                return
            }
        }

        try {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    Log.d("BiometricHelper", "Authentification biométrique réussie !")
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    Log.d("BiometricHelper", "Code erreur biométrique: $errorCode ($errString)")
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> onError("Utilisation du code PIN")
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> Unit
                        BiometricPrompt.ERROR_LOCKOUT -> onError("Trop d'essais : attendez 30 secondes ou utilisez le code PIN")
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> onError("Empreinte bloquée : déverrouillez d'abord le téléphone avec son code")
                        BiometricPrompt.ERROR_TIMEOUT -> Unit
                        else -> onError(errString.toString().ifBlank { "Erreur d'authentification" })
                    }
                }

                override fun onAuthenticationFailed() {
                    // Doigt non reconnu : la fenêtre reste ouverte et affiche elle-même « réessayez ».
                    // Avant, chaque essai raté était traité comme une erreur (retour au code PIN).
                    Log.d("BiometricHelper", "Empreinte non reconnue, nouvel essai possible")
                }
            })

            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Espace Sécurisé Mikayla 🔒")
                .setSubtitle("Déverrouillage Biométrique")
                .setDescription("Scannez votre empreinte digitale pour accéder à votre espace de couple.")
                .setNegativeButtonText("Utiliser le code PIN 🔢")
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build()

            prompt.authenticate(info)
        } catch (e: Exception) {
            Log.e("BiometricHelper", "Erreur lors du lancement de la biométrie: ${e.message}", e)
            onError("Impossible de lancer la biométrie")
        }
    }
}
