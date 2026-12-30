package com.example.mikayala

import android.app.Application
import android.os.Build
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.mikayala.services.MyFirebaseMessagingService

class MikayalaApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val profile = com.example.mikayala.util.DeviceProfile.current(this)
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(profile.coilMemoryPercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("images"))
                    .maxSizeBytes(profile.coilDiskCacheBytes)
                    .build()
            }
            .allowHardware(profile.allowHardwareBitmaps)
            .components {
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory(enforceMinimumFrameDelay = true))
                } else {
                    // Android 7–8 : WebP animé (stickers WhatsApp) décodé en pur Java, puis GIF classique
                    add(com.example.mikayala.util.AnimatedWebPDecoder.Factory())
                    add(GifDecoder.Factory(enforceMinimumFrameDelay = true))
                }
            }
            .respectCacheHeaders(false)
            .crossfade(profile.allowImageCrossfade)
            .build()
    }

    override fun onCreate() {
        Log.d("MikayalaStartup", "Application.onCreate started")
        super.onCreate()
        val profile = com.example.mikayala.util.DeviceProfile.init(applicationContext)
        Log.d("MikayalaStartup", "DeviceProfile=${profile.tier} (${profile.labelFr}), SDK=${Build.VERSION.SDK_INT}")
        try {
            com.example.mikayala.util.AppIconManager.repairIfRemoved(this)
        } catch (_: Exception) {
        }
        
        // Journalisation des plantages, PUIS gestionnaire d'Android. Avant, le gestionnaire d'Android
        // était remplacé : après une erreur sur le fil principal, l'application restait figée
        // (écran bloqué, plus aucune réaction) au lieu de se fermer et de pouvoir redémarrer.
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("MikayalaCrash", "Exception non gérée dans ${thread.name}: ${throwable.javaClass.name}: ${throwable.message}", throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }

        // Émojis : police Noto Color Emoji embarquée + visuels Apple (si présents dans assets)
        try {
            com.example.mikayala.ui.components.AppleEmoji.init(applicationContext)
            androidx.emoji2.text.EmojiCompat.init(
                androidx.emoji2.bundled.BundledEmojiCompatConfig(this)
                    .setReplaceAll(true)
            )
        } catch (e: Throwable) {
            Log.w("MikayalaStartup", "EmojiCompat : ${e.message}")
        }

        // Initialize Firebase Messaging safely with token masking and sync queue
        try {
            val fcm = com.google.firebase.messaging.FirebaseMessaging.getInstance()
            fcm.isAutoInitEnabled = true
            // Enregistrement et synchronisation centralisés avec garde d'anti-concurrence
            MyFirebaseMessagingService.fetchAndSyncToken(applicationContext)
        } catch (e: Throwable) {
            Log.w("MikayalaStartup", "FirebaseMessaging initialisation : ${e.message}")
        }

        // Compteur Love Time épinglé (si activé) : réaffiché après une mise à jour ou un arrêt de l'app
        try {
            com.example.mikayala.util.LoveTimeNotifier.refresh(applicationContext)
        } catch (e: Throwable) {
            Log.w("MikayalaStartup", "LoveTime : ${e.message}")
        }

        Log.d("MikayalaStartup", "Application.onCreate finished")
    }
}
