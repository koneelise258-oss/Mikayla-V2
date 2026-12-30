package com.example.mikayala.util

import android.content.Context
import android.graphics.Bitmap
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation

class VaultBlurTransformation : Transformation {
    override val cacheKey: String = "vault_blur_v1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val ratio = input.height.toFloat() / input.width.coerceAtLeast(1)
        val tiny = Bitmap.createScaledBitmap(input, 10, (10 * ratio).toInt().coerceIn(6, 24), true)
        val mid = Bitmap.createScaledBitmap(tiny, 48, (48 * ratio).toInt().coerceIn(28, 116), true)
        val blurred = Bitmap.createScaledBitmap(mid, 240, (240 * ratio).toInt().coerceIn(140, 580), true)
        if (tiny !== input && tiny !== blurred) tiny.recycle()
        if (mid !== input && mid !== tiny && mid !== blurred) mid.recycle()
        return blurred
    }
}

fun vaultThumbRequest(context: Context, url: String, path: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .memoryCacheKey("vault_blur:$path")
        .diskCacheKey(path) // le lien signé change, pas le chemin
        .size(360)
        .allowHardware(false)
        .transformations(VaultBlurTransformation())
        .crossfade(150)
        .build()
