package com.example.mikayala

import com.example.mikayala.util.AnimatedWebPDecoder
import com.example.mikayala.util.DeviceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileAndWebpTest {
    private val gb = 1024L * 1024L * 1024L

    @Test
    fun infinixHot8Lite_android8Go_usesLowEndProfile() {
        val p = DeviceProfile.resolveProfile(sdkInt = 27, totalMemBytes = 2L * gb, isLowRamDevice = true)
        assertEquals(DeviceProfile.Tier.LOW_END, p.tier)
        assertEquals(480, p.videoCallWidth)
        assertEquals(360, p.videoCallHeight)
        assertEquals(15, p.videoCallFps)
        assertEquals(720, p.wallpaperMaxPx)
        assertEquals(1, p.callRingWaveCount)
        assertFalse(p.supportsRealtimeBlur)
        assertFalse(p.supportsRichMotion)
        assertFalse(p.supportsRichHaptics)
        assertFalse(p.allowHardwareBitmaps)
        assertFalse(p.allowImageCrossfade)
        assertTrue(p.coilMemoryPercent <= 0.12)
    }

    @Test
    fun android7_usesLowEndProfile() {
        val p = DeviceProfile.resolveProfile(sdkInt = 24, totalMemBytes = 3L * gb, isLowRamDevice = false)
        assertEquals(DeviceProfile.Tier.LOW_END, p.tier)
        assertEquals(120, p.appleEmojiCacheSize)
    }

    @Test
    fun android10_helioP22_usesBalancedProfile() {
        val p = DeviceProfile.resolveProfile(sdkInt = 29, totalMemBytes = 4L * gb, isLowRamDevice = false)
        assertEquals(DeviceProfile.Tier.BALANCED, p.tier)
        assertEquals(640, p.videoCallWidth)
        assertEquals(480, p.videoCallHeight)
        assertEquals(24, p.videoCallFps)
        assertEquals(1080, p.wallpaperMaxPx)
        assertEquals(2, p.callRingWaveCount)
        assertFalse(p.supportsRealtimeBlur)
        assertFalse(p.supportsRichHaptics)
        assertTrue(p.allowImageCrossfade)
    }

    @Test
    fun android12Go_lowRam_staysLowEndWithoutBlur() {
        val p = DeviceProfile.resolveProfile(sdkInt = 31, totalMemBytes = 2L * gb, isLowRamDevice = true)
        assertEquals(DeviceProfile.Tier.LOW_END, p.tier)
        assertFalse(p.supportsRealtimeBlur)
        assertFalse(p.supportsRichHaptics)
    }

    @Test
    fun android13_flagship_usesHighProfile() {
        val p = DeviceProfile.resolveProfile(sdkInt = 33, totalMemBytes = 8L * gb, isLowRamDevice = false)
        assertEquals(DeviceProfile.Tier.HIGH, p.tier)
        assertEquals(1280, p.videoCallWidth)
        assertEquals(720, p.videoCallHeight)
        assertEquals(30, p.videoCallFps)
        assertEquals(1440, p.wallpaperMaxPx)
        assertEquals(3, p.callRingWaveCount)
        assertTrue(p.supportsRealtimeBlur)
        assertTrue(p.supportsRichMotion)
        assertTrue(p.supportsRichHaptics)
        assertTrue(p.allowHardwareBitmaps)
    }

    @Test
    fun animatedWebpHeader_detectsVp8xAnimationFlag() {
        val header = ByteArray(32)
        "RIFF".toByteArray().copyInto(header, 0)
        "WEBP".toByteArray().copyInto(header, 8)
        "VP8X".toByteArray().copyInto(header, 12)
        header[20] = 0x02 // bit d'animation actif
        assertTrue(AnimatedWebPDecoder.isAnimatedWebpHeader(header))
    }

    @Test
    fun animatedWebpHeader_detectsAnimChunk() {
        val header = ByteArray(48)
        "RIFF".toByteArray().copyInto(header, 0)
        "WEBP".toByteArray().copyInto(header, 8)
        "VP8X".toByteArray().copyInto(header, 12)
        header[20] = 0x10 // alpha seul, mais chunk ANIM plus loin
        "ANIM".toByteArray().copyInto(header, 30)
        assertTrue(AnimatedWebPDecoder.isAnimatedWebpHeader(header))
    }

    @Test
    fun animatedWebpHeader_rejectsStaticWebpAndPng() {
        val staticWebp = ByteArray(32)
        "RIFF".toByteArray().copyInto(staticWebp, 0)
        "WEBP".toByteArray().copyInto(staticWebp, 8)
        "VP8X".toByteArray().copyInto(staticWebp, 12)
        staticWebp[20] = 0x10 // alpha uniquement
        assertFalse(AnimatedWebPDecoder.isAnimatedWebpHeader(staticWebp))

        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)
        assertFalse(AnimatedWebPDecoder.isAnimatedWebpHeader(png))
    }
}
