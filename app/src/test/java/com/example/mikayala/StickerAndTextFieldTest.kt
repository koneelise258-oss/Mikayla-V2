package com.example.mikayala

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.mikayala.ui.chat.StickerCatalog
import com.example.mikayala.ui.chat.backspace
import com.example.mikayala.ui.chat.decodeSticker
import com.example.mikayala.ui.chat.encodeSticker
import com.example.mikayala.ui.chat.insert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerAndTextFieldTest {

    @Test
    fun catalogHas32UniqueStickers() {
        assertEquals(32, StickerCatalog.all.size)
        assertEquals(32, StickerCatalog.all.map { it.id }.toSet().size)
    }

    @Test
    fun encodeAndDecodeStickerRoundTrip() {
        val stk = StickerCatalog.all.first()
        val encoded = encodeSticker(stk)
        val (id, fallback) = decodeSticker(encoded)
        assertEquals(stk.id, id)
        assertTrue(fallback.contains(stk.emoji))
        assertTrue(fallback.contains(stk.text))
    }

    @Test
    fun decodeUnknownContentFallsBackGracefully() {
        val (id, fallback) = decodeSticker("Bonjour sans pipe")
        assertEquals("", id)
        assertEquals("Bonjour sans pipe", fallback)
    }

    @Test
    fun insertPlacesEmojiAtCursor() {
        val v = TextFieldValue("Salut toi", TextRange(6))
        val updated = v.insert("❤️ ")
        assertEquals("Salut ❤️ toi", updated.text)
        assertEquals(9, updated.selection.start)
    }

    @Test
    fun backspaceRemovesWholeEmojiSurrogatePair() {
        val v = TextFieldValue("Coucou ❤️", TextRange("Coucou ❤️".length))
        val updated = v.backspace()
        assertEquals("Coucou ", updated.text)
    }

    @Test
    fun backspaceRemovesSelectedRange() {
        val v = TextFieldValue("Bonjour amour", TextRange(8, 13))
        val updated = v.backspace()
        assertEquals("Bonjour ", updated.text)
        assertEquals(8, updated.selection.start)
    }
}
