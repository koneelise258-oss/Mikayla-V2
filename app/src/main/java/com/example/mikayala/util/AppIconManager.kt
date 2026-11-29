package com.example.mikayala.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.mikayala.R

/**
 * Changement RÉEL de l'icône de l'écran d'accueil.
 * Android ne permet pas de dessiner une icône à la volée : chaque icône est un <activity-alias>
 * déclaré dans le manifeste. On active l'alias choisi et on désactive tous les autres.
 *
 * Limites Android (à afficher à l'utilisateur) :
 * - le lanceur peut mettre quelques secondes à afficher la nouvelle icône ;
 * - certains lanceurs retirent le raccourci de l'écran d'accueil (l'app reste dans le tiroir) ;
 * - une image de la galerie ne devient pas icône d'application : elle peut en revanche devenir un
 *   raccourci sur l'écran d'accueil (voir pinCustomShortcut).
 */
object AppIconManager {
    data class AppIcon(val id: String, val alias: String, val label: String, val preview: Int)

    val ICONS = listOf(
        AppIcon("main", ".LauncherMain", "Bulle lumineuse et papillons (principal)", R.mipmap.ic_launcher_round),
        AppIcon("a", ".LauncherA", "Calques néon papillon", R.mipmap.ic_launcher_a_round),
        AppIcon("b", ".LauncherB", "Trois papillons violets", R.mipmap.ic_launcher_b_round),
        AppIcon("c", ".LauncherC", "Bulle néon verte", R.mipmap.ic_launcher_c_round),
        AppIcon("d", ".LauncherD", "Téléphone néon", R.mipmap.ic_launcher_d_round),
        AppIcon("e", ".LauncherE", "Cœur de flammes vert", R.mipmap.ic_launcher_e_round),
        AppIcon("f", ".LauncherF", "Cœur violet lumineux", R.mipmap.ic_launcher_f_round),
        AppIcon("n1", ".LauncherN1", "Papillon vert", R.mipmap.ic_launcher_n1_round),
        AppIcon("n2", ".LauncherN2", "Cœur vert et violet", R.mipmap.ic_launcher_n2_round),
        AppIcon("n3", ".LauncherN3", "Étreinte violette", R.mipmap.ic_launcher_n3_round),
        // Icônes violet & vert dessinées (version du 25/11)
        AppIcon("v1", ".LauncherV1", "Cœur violet", R.mipmap.ic_launcher_v1),
        AppIcon("v2", ".LauncherV2", "Papillon vert", R.mipmap.ic_launcher_v2),
        AppIcon("v3", ".LauncherV3", "Violet & vert", R.mipmap.ic_launcher_v3),
        AppIcon("v4", ".LauncherV4", "Nuit étoilée", R.mipmap.ic_launcher_v4)
    )

    /**
     * Les noms ".LauncherX" du manifeste se résolvent depuis le namespace du code (com.example.mikayala),
     * PAS depuis l'applicationId (com.mikayla.app). ComponentName prend le package de l'app + ce nom complet.
     */
    private val CLASS_PREFIX: String = com.example.mikayala.MainActivity::class.java.name.substringBeforeLast('.')

    private const val PREFS = "mikayala_prefs"
    private const val KEY = "app_icon_id"

    /** Fonction pure (testable) : quels alias activer / désactiver pour un choix donné. */
    fun planFor(selectedId: String): Pair<String, List<String>> {
        val chosen = ICONS.firstOrNull { it.id == selectedId } ?: ICONS.first()
        return chosen.alias to ICONS.filter { it.alias != chosen.alias }.map { it.alias }
    }

    fun current(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "main") ?: "main"

    /** Applique l'icône. Retourne false si le système refuse (rien n'est alors enregistré). */
    fun apply(context: Context, id: String): Boolean {
        val pm = context.packageManager
        val (enable, disable) = planFor(id)
        return try {
            // Activer d'abord le nouvel alias : l'app garde toujours au moins une entrée de lancement
            pm.setComponentEnabledSetting(
                ComponentName(context, CLASS_PREFIX + enable),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            for (alias in disable) {
                pm.setComponentEnabledSetting(
                    ComponentName(context, CLASS_PREFIX + alias),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY, ICONS.firstOrNull { it.id == id }?.id ?: "main").apply()
            true
        } catch (e: Exception) {
            android.util.Log.e("AppIconManager", "Changement d'icône refusé : ${e.message}")
            false
        }
    }

    /**
     * Une photo de la galerie → raccourci Mikayala sur l'écran d'accueil (icône personnalisée).
     * Android n'autorise pas une image quelconque comme icône d'application, mais il autorise un
     * raccourci épinglé avec n'importe quelle image : on peut ensuite retirer l'ancienne icône de
     * l'écran d'accueil (l'app reste dans la liste des applications).
     * Retourne false si le lanceur ne gère pas les raccourcis épinglés.
     */
    fun pinCustomShortcut(context: Context, imageUri: android.net.Uri, label: String = "Mikayala"): Boolean {
        return try {
            if (!androidx.core.content.pm.ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
            val src = context.contentResolver.openInputStream(imageUri)?.use {
                android.graphics.BitmapFactory.decodeStream(it)
            } ?: return false
            // Carré centré, 432 px avec marge : format « adaptatif » (le lanceur découpe le centre)
            val side = minOf(src.width, src.height)
            val square = android.graphics.Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val out = android.graphics.Bitmap.createBitmap(432, 432, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            canvas.drawColor(android.graphics.Color.BLACK)
            val inner = 300
            val off = (432 - inner) / 2f
            canvas.drawBitmap(
                android.graphics.Bitmap.createScaledBitmap(square, inner, inner, true),
                off, off, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            )
            val icon = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                androidx.core.graphics.drawable.IconCompat.createWithAdaptiveBitmap(out)
            } else {
                androidx.core.graphics.drawable.IconCompat.createWithBitmap(
                    android.graphics.Bitmap.createScaledBitmap(square, 192, 192, true)
                )
            }
            val launch = android.content.Intent(context, com.example.mikayala.MainActivity::class.java).apply {
                action = android.content.Intent.ACTION_MAIN
                addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            }
            val info = androidx.core.content.pm.ShortcutInfoCompat.Builder(context, "custom_icon_${System.currentTimeMillis()}")
                .setShortLabel(label)
                .setIcon(icon)
                .setIntent(launch)
                .build()
            androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(context, info, null)
        } catch (e: Exception) {
            android.util.Log.e("AppIconManager", "Raccourci personnalisé impossible : ${e.message}")
            false
        }
    }
}
