package com.example.mikayala.util

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.nio.ByteOrder

object VoiceWaveform {
    /** Vraies amplitudes (0..1) d'un fichier audio. À appeler sur Dispatchers.IO. Liste vide si illisible. */
    fun extract(file: File, bars: Int = 44): List<Float> {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            ex.setDataSource(file.absolutePath)
            val track = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return emptyList()
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            if (!format.containsKey(MediaFormat.KEY_DURATION)) return emptyList()
            val durationUs = format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1L)
            val peaks = FloatArray(bars)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            val deadline = SystemClock.elapsedRealtime() + 15_000L
            while (SystemClock.elapsedRealtime() < deadline) {
                if (!inputDone) {
                    val i = c.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = c.dequeueOutputBuffer(info, 5_000)
                if (o >= 0) {
                    if (info.size > 0) {
                        val buf = c.getOutputBuffer(o)!!
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val pcm = buf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        var max = 0
                        while (pcm.hasRemaining()) max = maxOf(max, kotlin.math.abs(pcm.get().toInt()))
                        val bar = (info.presentationTimeUs * bars / durationUs).toInt().coerceIn(0, bars - 1)
                        peaks[bar] = maxOf(peaks[bar], max / 32768f)
                    }
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            val top = (peaks.maxOrNull() ?: 0f).coerceAtLeast(0.02f)
            peaks.map { (it / top).coerceIn(0.08f, 1f) }
        } catch (e: Exception) {
            Log.w("VoiceWaveform", "Ondes illisibles : ${e.message}")
            emptyList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { ex.release() }
        }
    }
}
