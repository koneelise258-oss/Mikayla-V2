package com.example.mikayala.ui.media.video

import android.graphics.Bitmap
import android.net.Uri
import com.example.mikayala.ui.media.SendQuality
import com.example.mikayala.ui.media.crop.CropResult

data class VideoEditorState(
    val videoUri: Uri? = null,
    val isLoading: Boolean = false,
    val durationMs: Long = 0L,
    val videoWidth: Int = 1280,
    val videoHeight: Int = 720,
    val sourceMime: String = "video/mp4",
    val sourceSizeBytes: Long = -1L,
    val previewFrame: Bitmap? = null,
    val filmstripFrames: List<Bitmap> = emptyList(),
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val isMuted: Boolean = false,
    val crop: CropResult? = null,
    val quality: SendQuality = SendQuality.HD,
    val caption: String = "",
    val isViewOnce: Boolean = false
)
