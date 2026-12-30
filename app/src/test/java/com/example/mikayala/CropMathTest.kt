package com.example.mikayala

import androidx.compose.ui.geometry.Rect
import com.example.mikayala.ui.media.crop.CropHandle
import com.example.mikayala.ui.media.crop.CropMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class CropMathTest {

    @Test
    fun thousandRandomGestures_freeRatio_staysInsideBounds() {
        val rng = Random(42)
        var r = CropMath.full()
        val handles = CropHandle.entries
        repeat(1000) {
            val h = handles[rng.nextInt(handles.size)]
            val dx = (rng.nextFloat() - 0.5f) * 0.6f
            val dy = (rng.nextFloat() - 0.5f) * 0.6f
            r = CropMath.drag(r, h, dx, dy, null)
            assertBoundsValid(r)
        }
    }

    @Test
    fun thousandRandomGestures_fixedRatios_stayInsideBoundsAndKeepRatio() {
        val rng = Random(123)
        val ratios = listOf(1f, 0.5625f, 0.8f, 1.7777f, 2.3f)
        val handles = CropHandle.entries
        for (ratio in ratios) {
            var r = CropMath.centered(ratio)
            assertBoundsValid(r)
            assertEquals(ratio, r.width / r.height, 1e-3f)
            repeat(1000) {
                val h = handles[rng.nextInt(handles.size)]
                val dx = (rng.nextFloat() - 0.5f) * 0.5f
                val dy = (rng.nextFloat() - 0.5f) * 0.5f
                r = CropMath.drag(r, h, dx, dy, ratio)
                assertBoundsValid(r)
                assertTrue(
                    "Ratio mismatch after drag: expected=$ratio actual=${r.width / r.height}",
                    abs(r.width / r.height - ratio) < 1e-2f
                )
            }
        }
    }

    private fun assertBoundsValid(r: Rect) {
        assertTrue("left out of bounds: ${r.left}", r.left >= -1e-4f)
        assertTrue("top out of bounds: ${r.top}", r.top >= -1e-4f)
        assertTrue("right out of bounds: ${r.right}", r.right <= 1f + 1e-4f)
        assertTrue("bottom out of bounds: ${r.bottom}", r.bottom <= 1f + 1e-4f)
        assertTrue("invalid width: ${r.width}", r.width > 0f)
        assertTrue("invalid height: ${r.height}", r.height > 0f)
    }
}
