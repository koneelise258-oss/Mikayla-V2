package com.example.mikayala.call

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.mikayala.MainActivity
import com.example.mikayala.R
import com.example.mikayala.util.IntentGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Garde l'appel actif quand l'écran est verrouillé ou que l'on change d'application
 * (notification système persistante « Appel en cours » façon WhatsApp, CallStyle sur Android 12+).
 * Le cycle de vie de l'appel est détaché de celui de l'écran Compose : quitter l'appli ne raccroche jamais.
 */
class CallForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HANG_UP -> {
                activeCall?.hangUp()
                stopSelfSafely()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopSelfSafely()
                return START_NOT_STICKY
            }
        }
        val call = activeCall
        val isVideo = intent?.getBooleanExtra(EXTRA_VIDEO, call?.videoActive?.value ?: false) == true
        val name = intent?.getStringExtra(EXTRA_NAME).orEmpty().ifBlank { activePartnerName.ifBlank { "ton amour" } }
        val connectedAt = intent?.getLongExtra(EXTRA_CONNECTED_AT, call?.connectedAt ?: 0L) ?: 0L
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(isVideo, name, connectedAt), serviceType(isVideo))
        } catch (e: Exception) {
            // Repli : sur Android 14+ si la caméra ne peut pas être promue en arrière-plan, garder au moins le micro
            if (isVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIF_ID,
                        buildNotification(isVideo, name, connectedAt),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                    return START_NOT_STICKY
                } catch (_: Exception) {}
            }
            Log.w(TAG, "Service d'appel non démarré : ${e.message}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun serviceType(isVideo: Boolean): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        val cameraGranted = ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (isVideo && cameraGranted) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        return type
    }

    private fun buildNotification(isVideo: Boolean, name: String, connectedAt: Long): android.app.Notification {
        ensureChannel(this)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra(EXTRA_OPEN_ACTIVE_CALL, true)
            putExtra(IntentGuard.EXTRA, IntentGuard.token(this@CallForegroundService))
        }
        val openPending = PendingIntent.getActivity(
            this,
            NOTIF_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hangUpPending = PendingIntent.getService(
            this,
            NOTIF_ID + 1,
            Intent(this, CallForegroundService::class.java).setAction(ACTION_HANG_UP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val subtitle = when {
            connectedAt > 0L && isVideo -> "Appel vidéo en cours"
            connectedAt > 0L -> "Appel vocal en cours"
            isVideo -> "Appel vidéo…"
            else -> "Appel vocal…"
        }
        val whenMs = if (connectedAt > 0L) connectedAt else System.currentTimeMillis()
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mikayala)
            .setContentTitle(name)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setUsesChronometer(connectedAt > 0L)
            .setWhen(whenMs)
            .setShowWhen(connectedAt > 0L)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPending)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Pilule d'appel système dans la barre de statut (comme WhatsApp sur Android 12+)
            val caller = Person.Builder()
                .setName(name)
                .setImportant(true)
                .build()
            val callStyle = NotificationCompat.CallStyle.forOngoingCall(caller, hangUpPending)
                .setIsVideo(isVideo)
            builder.setStyle(callStyle)
        } else {
            builder.addAction(0, "Raccrocher", hangUpPending)
        }
        return builder.build()
    }

    private fun stopSelfSafely() {
        try { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        stopSelf()
    }

    companion object {
        private const val TAG = "MikayalaCallService"
        private const val CHANNEL_ID = "mikayala_call_ongoing_v2"
        private const val LEGACY_CHANNEL_ID = "mikayala_call_ongoing"
        private const val NOTIF_ID = 4711
        private const val EXTRA_VIDEO = "video"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_CONNECTED_AT = "connected_at"
        const val EXTRA_OPEN_ACTIVE_CALL = "OPEN_ACTIVE_CALL"
        private const val ACTION_HANG_UP = "com.mikayla.app.CALL_HANG_UP"
        private const val ACTION_STOP = "com.mikayla.app.CALL_STOP"

        /** Appel actif conservé hors du cycle de vie Compose (survit à Home, rotation, verrouillage). */
        @Volatile var activeCall: WebRtcCall? = null
        @Volatile var activePartnerName: String = ""
        @Volatile var activePartnerAvatarUrl: String = ""
        @Volatile var activeIsIncoming: Boolean = false
        @Volatile var activeCallId: String = ""

        private val _hasActiveCall = MutableStateFlow(false)
        val hasActiveCall: StateFlow<Boolean> = _hasActiveCall.asStateFlow()

        private val _expandRequest = MutableStateFlow(0)
        val expandRequest: StateFlow<Int> = _expandRequest.asStateFlow()

        fun requestExpand() {
            _expandRequest.value = _expandRequest.value + 1
        }

        fun hasLiveCall(): Boolean = activeCall?.isFinished() == false

        fun start(
            context: Context,
            call: WebRtcCall,
            partnerName: String,
            isIncoming: Boolean = false,
            partnerAvatarUrl: String = ""
        ) {
            activeCall = call
            activePartnerName = partnerName
            if (partnerAvatarUrl.isNotBlank()) activePartnerAvatarUrl = partnerAvatarUrl
            activeIsIncoming = isIncoming
            activeCallId = call.callId
            _hasActiveCall.value = true
            dispatchUpdate(context, call.videoActive.value, partnerName, call.connectedAt, startForeground = true)
        }

        fun update(context: Context, call: WebRtcCall, partnerName: String = activePartnerName) {
            if (activeCall !== call || call.isFinished()) return
            if (partnerName.isNotBlank()) activePartnerName = partnerName
            dispatchUpdate(context, call.videoActive.value, activePartnerName, call.connectedAt, startForeground = true)
        }

        private fun dispatchUpdate(
            context: Context,
            isVideo: Boolean,
            partnerName: String,
            connectedAt: Long,
            startForeground: Boolean
        ) {
            val intent = Intent(context.applicationContext, CallForegroundService::class.java)
                .putExtra(EXTRA_VIDEO, isVideo)
                .putExtra(EXTRA_NAME, partnerName)
                .putExtra(EXTRA_CONNECTED_AT, connectedAt)
            try {
                if (startForeground) ContextCompat.startForegroundService(context.applicationContext, intent)
                else context.applicationContext.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Mise à jour du service d'appel impossible : ${e.message}")
            }
        }

        fun stop(context: Context, call: WebRtcCall) {
            if (activeCall !== call) return
            activeCall = null
            activeCallId = ""
            activePartnerName = ""
            activePartnerAvatarUrl = ""
            activeIsIncoming = false
            _hasActiveCall.value = false
            try {
                context.applicationContext.startService(Intent(context.applicationContext, CallForegroundService::class.java).setAction(ACTION_STOP))
            } catch (_: Exception) {
                try { context.applicationContext.stopService(Intent(context.applicationContext, CallForegroundService::class.java)) } catch (_: Exception) {}
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(LEGACY_CHANNEL_ID) != null) {
                try { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) } catch (_: Exception) {}
            }
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Appel en cours", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Garde l'appel actif quand tu quittes l'application ou verrouilles l'écran"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }
}
