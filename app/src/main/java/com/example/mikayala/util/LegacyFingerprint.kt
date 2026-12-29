package com.example.mikayala.util

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.hardware.fingerprint.FingerprintManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** Lecteur d'empreinte pour Android 6.0 à 8.1 (API 23 à 27). */
@Suppress("DEPRECATION")
@SuppressLint("MissingPermission")
object LegacyFingerprint {

    enum class State { READY, NONE_ENROLLED, UNAVAILABLE }

    private const val ERROR_TIMEOUT = 3
    private const val ERROR_CANCELED = 5
    private const val ERROR_LOCKOUT = 7
    private const val ERROR_LOCKOUT_PERMANENT = 9

    private var current: Session? = null

    fun isNeeded(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.P

    private fun manager(context: Context): FingerprintManager? = try {
        context.applicationContext.getSystemService(Context.FINGERPRINT_SERVICE) as? FingerprintManager
    } catch (e: Throwable) {
        Log.w("LegacyFingerprint", "Service indisponible : ${e.message}")
        null
    }

    fun state(context: Context): State = try {
        val m = manager(context)
        when {
            m == null || !m.isHardwareDetected -> State.UNAVAILABLE
            !m.hasEnrolledFingerprints() -> State.NONE_ENROLLED
            else -> State.READY
        }
    } catch (e: Throwable) {
        Log.w("LegacyFingerprint", "Capteur illisible : ${e.message}")
        State.UNAVAILABLE
    }

    /** À appeler sur le fil principal, écran actif. */
    fun authenticate(activity: FragmentActivity, onSuccess: () -> Unit, onError: (String) -> Unit) {
        when (state(activity)) {
            State.UNAVAILABLE -> { onError("Biométrie non disponible sur ce téléphone"); return }
            State.NONE_ENROLLED -> {
                onError("Aucune empreinte enregistrée : ajoutez-en une dans les paramètres du téléphone")
                return
            }
            State.READY -> Unit
        }
        val fingerprintManager = manager(activity)
        if (fingerprintManager == null || activity.isFinishing) {
            onError("Impossible de lancer la biométrie")
            return
        }
        current?.close()
        current = Session(activity, fingerprintManager, onSuccess, onError).also { it.start() }
    }

    private class Session(
        private val activity: FragmentActivity,
        private val manager: FingerprintManager,
        private val onSuccess: () -> Unit,
        private val onError: (String) -> Unit
    ) {
        private val handler = Handler(Looper.getMainLooper())
        private var signal: CancellationSignal? = null
        private var dialog: AlertDialog? = null
        private var closed = false
        private var retried = false

        // L'appli passe en arrière-plan : on libère le capteur
        private val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) close()
        }

        fun start() {
            try {
                dialog = AlertDialog.Builder(activity)
                    .setTitle("Espace Sécurisé Mikayla 🔒")
                    .setMessage("Posez votre doigt sur le capteur d'empreinte.")
                    .setNegativeButton("Utiliser le code PIN") { _, _ -> finish { onError("Utilisation du code PIN") } }
                    .setOnCancelListener { close() }
                    .create()
                    .also {
                        it.setCanceledOnTouchOutside(false)
                        it.show()
                    }
                activity.lifecycle.addObserver(observer)
                listen()
            } catch (e: Throwable) {
                Log.e("LegacyFingerprint", "Lancement impossible : ${e.message}", e)
                finish { onError("Impossible de lancer la biométrie") }
            }
        }

        private fun listen() {
            if (closed) return
            val cancel = CancellationSignal()
            signal = cancel
            manager.authenticate(null, cancel, 0, object : FingerprintManager.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: FingerprintManager.AuthenticationResult?) {
                    finish { onSuccess() }
                }

                override fun onAuthenticationFailed() {
                    if (!closed) dialog?.setMessage("Empreinte non reconnue. Réessayez.")
                }

                override fun onAuthenticationHelp(helpCode: Int, helpString: CharSequence?) {
                    if (!closed && !helpString.isNullOrBlank()) dialog?.setMessage(helpString)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    if (closed) return
                    when (errorCode) {
                        // Capteur encore occupé (écran du téléphone tout juste déverrouillé) : un second essai
                        ERROR_CANCELED -> if (!retried) {
                            retried = true
                            handler.postDelayed({
                                try { listen() } catch (_: Throwable) {
                                    finish { onError("Impossible de lancer la biométrie") }
                                }
                            }, 400L)
                        } else close()
                        ERROR_TIMEOUT -> close()
                        ERROR_LOCKOUT -> finish { onError("Trop d'essais : attendez 30 secondes ou utilisez le code PIN") }
                        ERROR_LOCKOUT_PERMANENT -> finish { onError("Empreinte bloquée : déverrouillez d'abord le téléphone avec son code") }
                        else -> finish { onError(errString?.toString().orEmpty().ifBlank { "Erreur d'authentification" }) }
                    }
                }
            }, handler)
        }

        private fun finish(then: () -> Unit) {
            if (closed) return
            close()
            then()
        }

        fun close() {
            if (closed) return
            closed = true
            handler.removeCallbacksAndMessages(null)
            activity.lifecycle.removeObserver(observer)
            try { signal?.cancel() } catch (_: Throwable) {}
            try { dialog?.dismiss() } catch (_: Throwable) {}
            if (current === this) current = null
        }
    }
}
