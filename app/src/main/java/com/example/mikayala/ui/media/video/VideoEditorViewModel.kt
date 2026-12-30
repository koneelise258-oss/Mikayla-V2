package com.example.mikayala.ui.media.video

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mikayala.ui.media.SendQuality
import com.example.mikayala.ui.media.crop.CropResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VideoEditorViewModel : ViewModel() {

    private val _state = MutableStateFlow(VideoEditorState())
    val state: StateFlow<VideoEditorState> = _state.asStateFlow()

    fun loadVideo(
        context: Context,
        uri: Uri,
        initialQuality: SendQuality = SendQuality.HD,
        initialCaption: String = ""
    ) {
        _state.update {
            it.copy(
                videoUri = uri,
                isLoading = true,
                quality = initialQuality,
                caption = initialCaption,
                crop = null,
                isMuted = false,
                isViewOnce = false
            )
        }
        viewModelScope.launch {
            try {
                val meta = withContext(Dispatchers.IO) {
                    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
                    val size = querySize(context, uri)
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 10_000L
                        val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
                        val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
                        val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                        val dispW = if (rot == 90 || rot == 270) rawH else rawW
                        val dispH = if (rot == 90 || rot == 270) rawW else rawH
                        val frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?.let { clampBitmap(it, 1280) }
                        val stripCount = 8
                        val frames = (0 until stripCount).mapNotNull { idx ->
                            val us = ((dur * idx) / stripCount.coerceAtLeast(1)) * 1000L
                            retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                ?.let { clampBitmap(it, 140) }
                        }
                        LoadedVideoMeta(dur, dispW.coerceAtLeast(16), dispH.coerceAtLeast(16), mime, size, frame, frames)
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
                _state.update {
                    it.copy(
                        isLoading = false,
                        durationMs = meta.durationMs,
                        trimStartMs = 0L,
                        trimEndMs = meta.durationMs,
                        videoWidth = meta.width,
                        videoHeight = meta.height,
                        sourceMime = meta.mime,
                        sourceSizeBytes = meta.sizeBytes,
                        previewFrame = meta.previewFrame,
                        filmstripFrames = meta.filmstrip
                    )
                }
            } catch (e: Exception) {
                Log.e("VideoEditorViewModel", "Failed to load video meta: ${e.message}", e)
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun querySize(context: Context, uri: Uri): Long {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) {
                    val s = c.getLong(0)
                    if (s > 0L) return s
                }
            }
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun clampBitmap(src: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide) return src
        val k = maxSide.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            src,
            (src.width * k).toInt().coerceAtLeast(2),
            (src.height * k).toInt().coerceAtLeast(2),
            true
        )
        if (scaled !== src) src.recycle()
        return scaled
    }

    fun updateTrim(startMs: Long, endMs: Long) {
        val safeStart = startMs.coerceIn(0L, (_state.value.durationMs - 250L).coerceAtLeast(0L))
        val safeEnd = endMs.coerceIn(safeStart + 250L, _state.value.durationMs.coerceAtLeast(250L))
        _state.update { it.copy(trimStartMs = safeStart, trimEndMs = safeEnd) }
    }

    fun toggleMute() {
        _state.update { it.copy(isMuted = !it.isMuted) }
    }

    fun setCrop(crop: CropResult?) {
        _state.update { it.copy(crop = crop) }
    }

    fun setQuality(quality: SendQuality) {
        _state.update { it.copy(quality = quality) }
    }

    fun updateCaption(caption: String) {
        _state.update { it.copy(caption = caption) }
    }

    fun toggleViewOnce() {
        _state.update { it.copy(isViewOnce = !it.isViewOnce) }
    }

    fun setPlaying(playing: Boolean) {
        _state.update { it.copy(isPlaying = playing) }
    }

    fun updateCurrentPosition(pos: Long) {
        _state.update { it.copy(currentPositionMs = pos) }
    }

    private data class LoadedVideoMeta(
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val mime: String,
        val sizeBytes: Long,
        val previewFrame: Bitmap?,
        val filmstrip: List<Bitmap>
    )
}
