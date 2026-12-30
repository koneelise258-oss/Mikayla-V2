package com.example.mikayala.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Profil matériel et système calculé une seule fois au démarrage :
 * - LOW_END : Android 7–8, Android Go (ex. Infinix Hot 8 Lite) ou <= 3,2 Go RAM
 * - BALANCED : Android 9–10 (ex. MediaTek Helio P22) ou <= 4,5 Go RAM
 * - HIGH : Android 11+ avec > 4,5 Go RAM (flou temps réel, vidéo HD, haptique riche, animations complètes)
 */
object DeviceProfile {
    enum class Tier {
        LOW_END,
        BALANCED,
        HIGH
    }

    data class Profile(
        val tier: Tier,
        val coilMemoryPercent: Double,
        val coilDiskCacheBytes: Long,
        val allowImageCrossfade: Boolean,
        val allowHardwareBitmaps: Boolean,
        val wallpaperMaxPx: Int,
        val supportsRealtimeBlur: Boolean,
        val supportsRichMotion: Boolean,
        val supportsRichHaptics: Boolean,
        val videoCallWidth: Int,
        val videoCallHeight: Int,
        val videoCallFps: Int,
        val videoMaxBitrateBps: Int,
        val callRingWaveCount: Int,
        val appleEmojiCacheSize: Int,
        val loveEffectBurstMultiplier: Float,
        val loveEffectAmbientCount: Int,
        val loveEffectMaxParticles: Int,
        val labelFr: String
    )

    private const val GB = 1024L * 1024L * 1024L
    private const val MB = 1024L * 1024L

    @Volatile
    private var cached: Profile? = null

    /** Fonction pure testable sur JVM sans appareil ni émulateur. */
    fun resolveProfile(
        sdkInt: Int,
        totalMemBytes: Long,
        isLowRamDevice: Boolean
    ): Profile {
        val lowEndThreshold = (3.2 * GB).toLong()
        val balancedThreshold = (4.5 * GB).toLong()

        val tier = when {
            isLowRamDevice ||
                sdkInt < Build.VERSION_CODES.P ||
                (totalMemBytes > 0L && totalMemBytes <= lowEndThreshold) -> Tier.LOW_END
            sdkInt < Build.VERSION_CODES.R ||
                (totalMemBytes > 0L && totalMemBytes <= balancedThreshold) -> Tier.BALANCED
            else -> Tier.HIGH
        }

        val allowBlur = sdkInt >= Build.VERSION_CODES.S && tier != Tier.LOW_END
        val allowRichHaptics = sdkInt >= Build.VERSION_CODES.R && tier != Tier.LOW_END
        val allowHwBitmaps = sdkInt >= Build.VERSION_CODES.P && tier != Tier.LOW_END

        return when (tier) {
            Tier.LOW_END -> Profile(
                tier = Tier.LOW_END,
                coilMemoryPercent = 0.10,
                coilDiskCacheBytes = 80L * MB,
                allowImageCrossfade = false,
                allowHardwareBitmaps = false,
                wallpaperMaxPx = 720,
                supportsRealtimeBlur = false,
                supportsRichMotion = false,
                supportsRichHaptics = false,
                videoCallWidth = 480,
                videoCallHeight = 360,
                videoCallFps = 15,
                videoMaxBitrateBps = 380_000,
                callRingWaveCount = 1,
                appleEmojiCacheSize = 120,
                loveEffectBurstMultiplier = 0.55f,
                loveEffectAmbientCount = 2,
                loveEffectMaxParticles = 16,
                labelFr = "Mode léger (fluide & économe)"
            )
            Tier.BALANCED -> Profile(
                tier = Tier.BALANCED,
                coilMemoryPercent = 0.15,
                coilDiskCacheBytes = 160L * MB,
                allowImageCrossfade = true,
                allowHardwareBitmaps = allowHwBitmaps,
                wallpaperMaxPx = 1080,
                supportsRealtimeBlur = allowBlur,
                supportsRichMotion = false,
                supportsRichHaptics = allowRichHaptics,
                videoCallWidth = 640,
                videoCallHeight = 480,
                videoCallFps = 24,
                videoMaxBitrateBps = 700_000,
                callRingWaveCount = 2,
                appleEmojiCacheSize = 220,
                loveEffectBurstMultiplier = 1.0f,
                loveEffectAmbientCount = 4,
                loveEffectMaxParticles = 30,
                labelFr = "Mode équilibré"
            )
            Tier.HIGH -> Profile(
                tier = Tier.HIGH,
                coilMemoryPercent = 0.22,
                coilDiskCacheBytes = 280L * MB,
                allowImageCrossfade = true,
                allowHardwareBitmaps = allowHwBitmaps,
                wallpaperMaxPx = 1440,
                supportsRealtimeBlur = allowBlur,
                supportsRichMotion = true,
                supportsRichHaptics = allowRichHaptics,
                videoCallWidth = 1280,
                videoCallHeight = 720,
                videoCallFps = 30,
                videoMaxBitrateBps = 1_500_000,
                callRingWaveCount = 3,
                appleEmojiCacheSize = 320,
                loveEffectBurstMultiplier = 1.35f,
                loveEffectAmbientCount = 6,
                loveEffectMaxParticles = 46,
                labelFr = "Mode dynamique HD"
            )
        }
    }

    fun init(context: Context): Profile {
        val app = context.applicationContext ?: context
        val am = runCatching { app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager }.getOrNull()
        val isLowRam = runCatching { am?.isLowRamDevice == true }.getOrDefault(false)
        val totalMem = runCatching {
            val info = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(info)
            info.totalMem
        }.getOrDefault(0L)
        return resolveProfile(Build.VERSION.SDK_INT, totalMem, isLowRam).also { cached = it }
    }

    fun current(context: Context): Profile = cached ?: init(context)

    fun isLowEnd(context: Context): Boolean = current(context).tier == Tier.LOW_END

    fun isHighEnd(context: Context): Boolean = current(context).tier == Tier.HIGH

    fun supportsRealtimeBlur(context: Context): Boolean = current(context).supportsRealtimeBlur

    fun supportsRichMotion(context: Context): Boolean = current(context).supportsRichMotion

    fun supportsRichHaptics(context: Context): Boolean = current(context).supportsRichHaptics

    /** Retour haptique enrichi sur Android 11+, léger et compatible dès Android 6+. */
    fun performConfirmHaptic(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsRichHaptics(view.context)) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        runCatching { view.performHapticFeedback(constant) }
    }

    /** Retour haptique discret pour un changement d'onglet ou un geste. */
    fun performGestureHaptic(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsRichHaptics(view.context)) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        runCatching { view.performHapticFeedback(constant) }
    }
}
