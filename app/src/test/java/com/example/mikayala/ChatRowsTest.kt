package com.example.mikayala

import com.example.mikayala.data.model.MessageEntity
import com.example.mikayala.ui.chat.ChatRow
import com.example.mikayala.ui.chat.buildChatRows
import com.example.mikayala.ui.chat.worstAlbumStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRowsTest {

    private fun msg(
        id: String,
        sender: String = "u1",
        type: String = "image",
        content: String = "Photo partagée 🖼️",
        createdAt: Long = 1_000_000L,
        isViewOnce: Boolean = false,
        replyToContent: String? = null,
        status: String = "sent"
    ) = MessageEntity(
        id = id,
        coupleId = "c1",
        senderId = sender,
        receiverId = "u2",
        content = content,
        type = type,
        createdAt = createdAt,
        isViewOnce = isViewOnce,
        replyToContent = replyToContent,
        status = status
    )

    private val dayOf: (Long) -> String = { ts -> (ts / 86_400_000L).toString() }

    @Test
    fun singlePhotoStaysSingle() {
        val rows = buildChatRows(listOf(msg("1")), dayOf)
        assertEquals(1, rows.size)
        assertTrue(rows[0] is ChatRow.Single)
    }

    @Test
    fun sixPhotosGroupIntoSingleAlbum() {
        val msgs = (1..6).map { i -> msg("$i", createdAt = 1_000_000L + i * 5_000L) }
        val rows = buildChatRows(msgs, dayOf)
        assertEquals(1, rows.size)
        assertTrue(rows[0] is ChatRow.Album)
        assertEquals(6, rows[0].items.size)
        assertEquals("album_1", rows[0].key)
    }

    @Test
    fun textInMiddleSplitsAlbums() {
        val msgs = listOf(
            msg("1", createdAt = 1_000_000L),
            msg("2", createdAt = 1_005_000L),
            msg("t", type = "text", content = "Regarde", createdAt = 1_010_000L),
            msg("3", createdAt = 1_015_000L),
            msg("4", createdAt = 1_020_000L)
        )
        val rows = buildChatRows(msgs, dayOf)
        assertEquals(3, rows.size)
        assertTrue(rows[0] is ChatRow.Album)
        assertTrue(rows[1] is ChatRow.Single)
        assertTrue(rows[2] is ChatRow.Album)
    }

    @Test
    fun differentSendersSplitAlbums() {
        val msgs = listOf(
            msg("1", sender = "u1", createdAt = 1_000_000L),
            msg("2", sender = "u2", createdAt = 1_005_000L)
        )
        val rows = buildChatRows(msgs, dayOf)
        assertEquals(2, rows.size)
        assertTrue(rows[0] is ChatRow.Single)
        assertTrue(rows[1] is ChatRow.Single)
    }

    @Test
    fun dayChangeSplitsAlbums() {
        val msgs = listOf(
            msg("1", createdAt = 86_400_000L - 2_000L),
            msg("2", createdAt = 86_400_000L + 2_000L)
        )
        val rows = buildChatRows(msgs, dayOf)
        assertEquals(2, rows.size)
        assertTrue(rows[0] is ChatRow.Single)
        assertTrue(rows[1] is ChatRow.Single)
    }

    @Test
    fun viewOnceNeverJoinsAlbum() {
        val msgs = listOf(
            msg("1", createdAt = 1_000_000L),
            msg("2", createdAt = 1_005_000L, isViewOnce = true),
            msg("3", createdAt = 1_010_000L)
        )
        val rows = buildChatRows(msgs, dayOf)
        assertEquals(3, rows.size)
        assertTrue(rows.all { it is ChatRow.Single })
    }

    @Test
    fun customCaptionNeverJoinsAlbum() {
        val msgs = listOf(
            msg("1", createdAt = 1_000_000L),
            msg("2", createdAt = 1_005_000L, content = "Notre couchée de soleil"),
            msg("3", createdAt = 1_010_000L)
        )
        val rows = buildChatRows(msgs, dayOf)
        assertEquals(3, rows.size)
        assertTrue(rows.all { it is ChatRow.Single })
    }

    @Test
    fun worstAlbumStatusPicksLeastAdvanced() {
        assertEquals("failed", worstAlbumStatus(listOf(msg("1", status = "read"), msg("2", status = "failed"))))
        assertEquals("pending", worstAlbumStatus(listOf(msg("1", status = "delivered"), msg("2", status = "pending"))))
        assertEquals("sent", worstAlbumStatus(listOf(msg("1", status = "read"), msg("2", status = "sent"))))
        assertEquals("read", worstAlbumStatus(listOf(msg("1", status = "read"), msg("2", status = "read"))))
    }
}
