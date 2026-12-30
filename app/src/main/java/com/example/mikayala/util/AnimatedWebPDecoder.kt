package com.example.mikayala.util

import coil.ImageLoader
import coil.decode.DecodeResult
import coil.decode.Decoder
import coil.decode.ImageSource
import coil.fetch.SourceResult
import coil.request.Options
import com.github.penfeizhou.animation.loader.FileLoader
import com.github.penfeizhou.animation.webp.WebPDrawable
import okio.BufferedSource

/**
 * Décodeur Coil de secours pour les stickers WebP animés sur Android 7 et 8 (API < 28).
 * Sur Android 9+ (API 28+), ImageDecoderDecoder gère déjà le WebP animé nativement.
 *
 * Les WebP statiques renvoient null pour laisser BitmapFactoryDecoder les charger
 * rapidement avec une empreinte mémoire minimale (Android Go / Infinix Hot 8 Lite).
 */
class AnimatedWebPDecoder(
    private val source: ImageSource
) : Decoder {

    override suspend fun decode(): DecodeResult {
        val path = source.file().toFile().absolutePath
        val drawable = WebPDrawable(FileLoader(path)).apply {
            setAutoPlay(true)
            setLoopLimit(0) // boucle infinie comme sur WhatsApp
        }
        return DecodeResult(
            drawable = drawable,
            isSampled = false
        )
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceResult,
            options: Options,
            imageLoader: ImageLoader
        ): Decoder? {
            if (!isAnimatedWebp(result.source.source())) return null
            return AnimatedWebPDecoder(result.source)
        }
    }

    companion object {
        /**
         * Inspecte l'en-tête RIFF/WEBP sans consommer le flux.
         * Un WebP animé possède soit le bit d'animation (0x02) dans le drapeau VP8X,
         * soit un chunk « ANIM » dans les premiers octets.
         */
        fun isAnimatedWebpHeader(bytes: ByteArray, length: Int = bytes.size): Boolean {
            if (length < 21) return false
            // "RIFF" aux octets 0..3 et "WEBP" aux octets 8..11
            if (bytes[0] != 'R'.code.toByte() ||
                bytes[1] != 'I'.code.toByte() ||
                bytes[2] != 'F'.code.toByte() ||
                bytes[3] != 'F'.code.toByte() ||
                bytes[8] != 'W'.code.toByte() ||
                bytes[9] != 'E'.code.toByte() ||
                bytes[10] != 'B'.code.toByte() ||
                bytes[11] != 'P'.code.toByte()
            ) {
                return false
            }
            // Chunk VP8X (octets 12..15) : le bit 1 (0x02) de l'octet 20 indique l'animation
            if (bytes[12] == 'V'.code.toByte() &&
                bytes[13] == 'P'.code.toByte() &&
                bytes[14] == '8'.code.toByte() &&
                bytes[15] == 'X'.code.toByte()
            ) {
                val flags = bytes[20].toInt() and 0xFF
                if ((flags and 0x02) != 0) return true
            }
            // Recherche de secours d'un chunk "ANIM" dans les premiers octets lus
            var i = 12
            val limit = length - 4
            while (i <= limit) {
                if (bytes[i] == 'A'.code.toByte() &&
                    bytes[i + 1] == 'N'.code.toByte() &&
                    bytes[i + 2] == 'I'.code.toByte() &&
                    bytes[i + 3] == 'M'.code.toByte()
                ) {
                    return true
                }
                i++
            }
            return false
        }

        private fun isAnimatedWebp(source: BufferedSource): Boolean {
            return runCatching {
                val peek = source.peek()
                if (!peek.request(21)) return false
                peek.request(256)
                val available = peek.buffer.size.toInt().coerceAtMost(256)
                val header = peek.readByteArray(available.toLong())
                isAnimatedWebpHeader(header, header.size)
            }.getOrDefault(false)
        }
    }
}
