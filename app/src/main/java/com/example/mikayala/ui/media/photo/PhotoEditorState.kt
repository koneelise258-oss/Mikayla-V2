package com.example.mikayala.ui.media.photo

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.example.mikayala.ui.media.SendQuality
import java.util.UUID

enum class PhotoFilterType(val label: String) {
    NORMAL("Normal"),
    BLACK_AND_WHITE("Noir & Blanc"),
    WARM("Chaud"),
    COLD("Froid")
}

data class DrawPathItem(
    val id: String = UUID.randomUUID().toString(),
    val points: List<Offset>, // fractional [0..1]
    val color: Color,
    val strokeFraction: Float, // relative to image width
    val isEraser: Boolean = false,
    val isBlur: Boolean = false
)

data class TextOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val color: Color = Color.White,
    val centerFrac: Offset = Offset(0.5f, 0.5f),
    val sizeFrac: Float = 0.085f, // relative to image width
    val scale: Float = 1f,
    val rotationDeg: Float = 0f
)

data class StickerOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val emoji: String = "",
    val filePath: String? = null,
    val centerFrac: Offset = Offset(0.5f, 0.5f),
    val sizeFrac: Float = 0.16f, // relative to image width
    val scale: Float = 1f,
    val rotationDeg: Float = 0f
)

enum class PhotoEditorActiveTab {
    NONE,
    FILTERS,
    DRAW,
    TEXT,
    STICKERS
}

enum class DrawBrushMode {
    COLOR,
    BLUR,
    ERASER
}

data class PhotoAdjustment(
    val brightness: Float = 0f, // -100 to 100
    val contrast: Float = 1f,   // 0.5 to 2.0
    val saturation: Float = 1f  // 0.0 to 2.0
)

data class PhotoEditorState(
    val originalUri: Uri? = null,
    val sourceBitmap: Bitmap? = null,
    val workingBitmap: Bitmap? = null,
    val blurredBitmap: Bitmap? = null,
    val isLoading: Boolean = false,

    // Adjustments & Filters
    val adjustments: PhotoAdjustment = PhotoAdjustment(),
    val activeFilter: PhotoFilterType = PhotoFilterType.NORMAL,
    val filterSubTab: Int = 0, // 0 = Filtres, 1 = Réglages

    // Annotations (all in fractional coordinates of workingBitmap)
    val drawPaths: List<DrawPathItem> = emptyList(),
    val textOverlays: List<TextOverlayItem> = emptyList(),
    val stickerOverlays: List<StickerOverlayItem> = emptyList(),

    // Caption & Options
    val caption: String = "",
    val isViewOnce: Boolean = false,
    val quality: SendQuality = SendQuality.HD,

    // Tool UI state
    val activeTab: PhotoEditorActiveTab = PhotoEditorActiveTab.NONE,
    val currentBrushColor: Color = Color.Red,
    val brushMode: DrawBrushMode = DrawBrushMode.COLOR,
    val brushSizeIndex: Int = 1, // 0 = fin, 1 = moyen, 2 = épais
    val viewWidth: Float = 0f,
    val viewHeight: Float = 0f,

    // Undo stack (max 2 extra bitmaps retained in history)
    val undoStack: List<PhotoEditorSnapshot> = emptyList()
)

data class PhotoEditorSnapshot(
    val workingBitmap: Bitmap?,
    val adjustments: PhotoAdjustment,
    val activeFilter: PhotoFilterType,
    val drawPaths: List<DrawPathItem>,
    val textOverlays: List<TextOverlayItem>,
    val stickerOverlays: List<StickerOverlayItem>
)
