package com.example.mikayala.ui.media

import java.io.File

enum class SendQuality(
    val label: String,
    val photoMaxSide: Int,
    val photoQuality: Int,
    val shortSide: Int,
    val videoBitrate: Int
) {
    LOW("Économie", 1280, 72, 480, 1_200_000),
    STANDARD("Standard", 1600, 80, 720, 2_500_000),
    HD("HD", 2560, 88, 1080, 6_000_000);

    companion object {
        fun fromPref(pref: String): SendQuality = when (pref.lowercase()) {
            "low", "economy" -> LOW
            "standard" -> STANDARD
            else -> HD
        }
    }
}

data class OutgoingDraft(
    val uri: android.net.Uri,
    val isVideo: Boolean,
    val editedFile: File? = null,
    val caption: String = ""
)
