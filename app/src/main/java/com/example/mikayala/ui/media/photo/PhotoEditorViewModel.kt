package com.example.mikayala.ui.media.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mikayala.ui.media.SendQuality
import com.example.mikayala.ui.media.crop.CropResult
import com.example.mikayala.ui.media.crop.cropTo
import com.example.mikayala.ui.media.crop.mirror
import com.example.mikayala.ui.media.crop.quarterTurn
import com.example.mikayala.util.ImageDecode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

class PhotoEditorViewModel : ViewModel() {

    private val _state = MutableStateFlow(PhotoEditorState())
    val state: StateFlow<PhotoEditorState> = _state.asStateFlow()

    fun loadMedia(
        context: Context,
        uri: Uri? = null,
        bitmap: Bitmap? = null,
        url: String? = null,
        initialQuality: SendQuality = SendQuality.HD
    ) {
        _state.update { it.copy(isLoading = true, originalUri = uri, quality = initialQuality) }
        viewModelScope.launch {
            try {
                val loadedBitmap: Bitmap? = withContext(Dispatchers.IO) {
                    val raw = when {
                        bitmap != null -> clampBitmapMaxSide(bitmap, 2560)
                        uri != null -> ImageDecode.decodeOriented(context, uri, 2560)
                        !url.isNullOrBlank() -> decodeFromUrlOrPath(context, url, 2560)
                        else -> null
                    }
                    raw?.let { clampBitmapMaxSide(it, 2560) }
                }

                val blurred = if (loadedBitmap != null) {
                    withContext(Dispatchers.Default) { strongBlur(loadedBitmap) }
                } else null

                _state.update {
                    it.copy(
                        sourceBitmap = loadedBitmap,
                        workingBitmap = loadedBitmap,
                        blurredBitmap = blurred,
                        adjustments = PhotoAdjustment(),
                        activeFilter = PhotoFilterType.NORMAL,
                        drawPaths = emptyList(),
                        textOverlays = emptyList(),
                        stickerOverlays = emptyList(),
                        undoStack = emptyList(),
                        activeTab = PhotoEditorActiveTab.NONE,
                        isLoading = false
                    )
                }
            } catch (e: Exception) {
                Log.e("PhotoEditorViewModel", "Failed to load media: ${e.message}", e)
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun clampBitmapMaxSide(src: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(src.width, src.height)
        if (longest <= maxSide) return src
        val k = maxSide.toFloat() / longest
        val w = (src.width * k).toInt().coerceAtLeast(1)
        val h = (src.height * k).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun decodeFromUrlOrPath(context: Context, urlOrPath: String, maxSide: Int): Bitmap? {
        return try {
            val localFile = File(urlOrPath.removePrefix("file://"))
            if (localFile.exists()) {
                return ImageDecode.decodeOriented(context, Uri.fromFile(localFile), maxSide)
            }
            if (urlOrPath.startsWith("content://") || urlOrPath.startsWith("file://")) {
                return ImageDecode.decodeOriented(context, Uri.parse(urlOrPath), maxSide)
            }
            val tmp = File(context.cacheDir, "edit_src_${System.currentTimeMillis()}.tmp")
            try {
                URL(urlOrPath).openStream().use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out) }
                }
                ImageDecode.decodeOriented(context, Uri.fromFile(tmp), maxSide)
                    ?: BitmapFactory.decodeFile(tmp.absolutePath)
            } finally {
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.e("PhotoEditorViewModel", "decodeFromUrlOrPath failed: ${e.message}")
            null
        }
    }

    private fun pushSnapshot(includeBitmap: Boolean = false) {
        val s = _state.value
        val snapshot = PhotoEditorSnapshot(
            workingBitmap = if (includeBitmap) s.workingBitmap else null,
            adjustments = s.adjustments,
            activeFilter = s.activeFilter,
            drawPaths = s.drawPaths,
            textOverlays = s.textOverlays,
            stickerOverlays = s.stickerOverlays
        )
        // Garder au maximum 2 images supplémentaires dans l'historique d'annulation
        var history = s.undoStack + snapshot
        val withBmpIndices = history.mapIndexedNotNull { index, snap -> if (snap.workingBitmap != null) index else null }
        if (withBmpIndices.size > 2) {
            val dropBefore = withBmpIndices[withBmpIndices.size - 2]
            history = history.drop(dropBefore)
        }
        _state.update { it.copy(undoStack = history) }
    }

    fun undo() {
        val s = _state.value
        if (s.undoStack.isEmpty()) return
        val last = s.undoStack.last()
        val restoredWorking = last.workingBitmap ?: s.workingBitmap
        val bitmapChanged = last.workingBitmap != null && last.workingBitmap !== s.workingBitmap
        _state.update {
            it.copy(
                workingBitmap = restoredWorking,
                adjustments = last.adjustments,
                activeFilter = last.activeFilter,
                drawPaths = last.drawPaths,
                textOverlays = last.textOverlays,
                stickerOverlays = last.stickerOverlays,
                undoStack = it.undoStack.dropLast(1)
            )
        }
        if (bitmapChanged && restoredWorking != null) {
            viewModelScope.launch(Dispatchers.Default) {
                val blurred = strongBlur(restoredWorking)
                _state.update { it.copy(blurredBitmap = blurred) }
            }
        }
    }

    fun applyCrop(result: CropResult) {
        val s = _state.value
        val current = s.workingBitmap ?: return
        val identity = !result.mirrored &&
            result.quarterTurns % 4 == 0 &&
            result.rect.left <= 0.001f &&
            result.rect.top <= 0.001f &&
            result.rect.right >= 0.999f &&
            result.rect.bottom >= 0.999f
        if (identity) return

        pushSnapshot(includeBitmap = true)
        val turns = result.quarterTurns % 4
        val oldW = current.width.toFloat()

        fun remapPoint(p: Offset): Offset {
            var x = p.x
            var y = p.y
            if (result.mirrored) x = 1f - x
            repeat(turns) {
                val nx = 1f - y
                val ny = x
                x = nx
                y = ny
            }
            val rw = result.rect.width.coerceAtLeast(0.01f)
            val rh = result.rect.height.coerceAtLeast(0.01f)
            return Offset((x - result.rect.left) / rw, (y - result.rect.top) / rh)
        }

        val cropped = clampBitmapMaxSide(
            current.mirror(result.mirrored).quarterTurn(turns).cropTo(result.rect),
            2560
        )
        val widthRatio = oldW / cropped.width.toFloat().coerceAtLeast(1f)
        val deltaDeg = (turns * 90f)

        val newPaths = s.drawPaths.map { d ->
            d.copy(
                points = d.points.map(::remapPoint),
                strokeFraction = d.strokeFraction * widthRatio
            )
        }
        val newTexts = s.textOverlays.map { t ->
            t.copy(
                centerFrac = remapPoint(t.centerFrac),
                sizeFrac = t.sizeFrac * widthRatio,
                rotationDeg = (t.rotationDeg + deltaDeg) % 360f
            )
        }
        val newStickers = s.stickerOverlays.map { st ->
            st.copy(
                centerFrac = remapPoint(st.centerFrac),
                sizeFrac = st.sizeFrac * widthRatio,
                rotationDeg = (st.rotationDeg + deltaDeg) % 360f
            )
        }

        _state.update {
            it.copy(
                workingBitmap = cropped,
                drawPaths = newPaths,
                textOverlays = newTexts,
                stickerOverlays = newStickers
            )
        }
        viewModelScope.launch(Dispatchers.Default) {
            val blurred = strongBlur(cropped)
            _state.update { it.copy(blurredBitmap = blurred) }
        }
    }

    fun setActiveTab(tab: PhotoEditorActiveTab) {
        _state.update {
            if (it.activeTab == tab) it.copy(activeTab = PhotoEditorActiveTab.NONE)
            else it.copy(activeTab = tab)
        }
    }

    fun closePanel() {
        _state.update { it.copy(activeTab = PhotoEditorActiveTab.NONE) }
    }

    fun setFilterSubTab(sub: Int) {
        _state.update { it.copy(filterSubTab = sub) }
    }

    fun beginAdjustmentEdit() {
        pushSnapshot(includeBitmap = false)
    }

    fun updateBrightness(value: Float) {
        _state.update { it.copy(adjustments = it.adjustments.copy(brightness = value)) }
    }

    fun updateContrast(value: Float) {
        _state.update { it.copy(adjustments = it.adjustments.copy(contrast = value)) }
    }

    fun updateSaturation(value: Float) {
        _state.update { it.copy(adjustments = it.adjustments.copy(saturation = value)) }
    }

    fun resetBrightness() {
        pushSnapshot()
        _state.update { it.copy(adjustments = it.adjustments.copy(brightness = 0f)) }
    }

    fun resetContrast() {
        pushSnapshot()
        _state.update { it.copy(adjustments = it.adjustments.copy(contrast = 1f)) }
    }

    fun resetSaturation() {
        pushSnapshot()
        _state.update { it.copy(adjustments = it.adjustments.copy(saturation = 1f)) }
    }

    fun setFilter(filter: PhotoFilterType) {
        if (_state.value.activeFilter == filter) return
        pushSnapshot()
        _state.update { it.copy(activeFilter = filter) }
    }

    // --- Drawing / Blur / Eraser ---
    fun setBrushColor(color: Color) {
        _state.update { it.copy(currentBrushColor = color, brushMode = DrawBrushMode.COLOR) }
    }

    fun selectBlurBrush() {
        _state.update { it.copy(brushMode = DrawBrushMode.BLUR) }
    }

    fun selectEraser() {
        _state.update { it.copy(brushMode = DrawBrushMode.ERASER) }
    }

    fun setBrushSizeIndex(index: Int) {
        _state.update { it.copy(brushSizeIndex = index.coerceIn(0, 2)) }
    }

    fun currentStrokeFraction(): Float {
        val s = _state.value
        return when (s.brushMode) {
            DrawBrushMode.BLUR -> when (s.brushSizeIndex) {
                0 -> 0.032f
                2 -> 0.088f
                else -> 0.056f
            }
            DrawBrushMode.ERASER -> when (s.brushSizeIndex) {
                0 -> 0.018f
                2 -> 0.055f
                else -> 0.032f
            }
            DrawBrushMode.COLOR -> when (s.brushSizeIndex) {
                0 -> 0.008f
                2 -> 0.034f
                else -> 0.018f
            }
        }
    }

    fun addDrawPath(pointsFrac: List<Offset>) {
        if (pointsFrac.isEmpty()) return
        pushSnapshot()
        val s = _state.value
        val newPath = DrawPathItem(
            points = pointsFrac,
            color = s.currentBrushColor,
            strokeFraction = currentStrokeFraction(),
            isEraser = s.brushMode == DrawBrushMode.ERASER,
            isBlur = s.brushMode == DrawBrushMode.BLUR
        )
        _state.update { it.copy(drawPaths = it.drawPaths + newPath) }
    }

    // --- Text Overlays ---
    fun addTextOverlay(text: String, color: Color) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        pushSnapshot()
        val offsetIndex = _state.value.textOverlays.size % 4
        val newText = TextOverlayItem(
            text = trimmed,
            color = color,
            centerFrac = Offset(0.5f, 0.42f + offsetIndex * 0.06f)
        )
        _state.update {
            it.copy(
                textOverlays = it.textOverlays + newText,
                activeTab = PhotoEditorActiveTab.NONE
            )
        }
    }

    fun updateTextTransform(id: String, centerFrac: Offset, scale: Float, rotationDeg: Float) {
        _state.update { s ->
            s.copy(
                textOverlays = s.textOverlays.map { item ->
                    if (item.id == id) item.copy(centerFrac = centerFrac, scale = scale, rotationDeg = rotationDeg)
                    else item
                }
            )
        }
    }

    fun removeTextOverlay(id: String) {
        pushSnapshot()
        _state.update { s -> s.copy(textOverlays = s.textOverlays.filterNot { it.id == id }) }
    }

    // --- Stickers (AppleEmoji + Mes stickers) ---
    fun addEmojiSticker(emoji: String) {
        if (emoji.isBlank()) return
        pushSnapshot()
        val offsetIndex = _state.value.stickerOverlays.size % 4
        val item = StickerOverlayItem(
            emoji = emoji,
            centerFrac = Offset(0.5f, 0.45f + offsetIndex * 0.05f)
        )
        _state.update {
            it.copy(
                stickerOverlays = it.stickerOverlays + item,
                activeTab = PhotoEditorActiveTab.NONE
            )
        }
    }

    fun addFileSticker(filePath: String) {
        if (filePath.isBlank()) return
        pushSnapshot()
        val offsetIndex = _state.value.stickerOverlays.size % 4
        val item = StickerOverlayItem(
            filePath = filePath,
            centerFrac = Offset(0.5f, 0.45f + offsetIndex * 0.05f),
            sizeFrac = 0.24f
        )
        _state.update {
            it.copy(
                stickerOverlays = it.stickerOverlays + item,
                activeTab = PhotoEditorActiveTab.NONE
            )
        }
    }

    fun updateStickerTransform(id: String, centerFrac: Offset, scale: Float, rotationDeg: Float) {
        _state.update { s ->
            s.copy(
                stickerOverlays = s.stickerOverlays.map { item ->
                    if (item.id == id) item.copy(centerFrac = centerFrac, scale = scale, rotationDeg = rotationDeg)
                    else item
                }
            )
        }
    }

    fun removeSticker(id: String) {
        pushSnapshot()
        _state.update { s -> s.copy(stickerOverlays = s.stickerOverlays.filterNot { it.id == id }) }
    }

    fun updateCaption(caption: String) {
        _state.update { it.copy(caption = caption) }
    }

    fun toggleViewOnce() {
        _state.update { it.copy(isViewOnce = !it.isViewOnce) }
    }

    fun setQuality(quality: SendQuality) {
        _state.update { it.copy(quality = quality) }
    }

    fun updateViewDimensions(width: Float, height: Float) {
        if (width > 0f && height > 0f && (_state.value.viewWidth != width || _state.value.viewHeight != height)) {
            _state.update { it.copy(viewWidth = width, viewHeight = height) }
        }
    }
}
