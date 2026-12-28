package com.example.mikayala.ui.chat

import com.example.mikayala.data.model.MessageEntity

sealed interface ChatRow {
    val key: String
    val items: List<MessageEntity>

    data class Single(val message: MessageEntity) : ChatRow {
        override val key: String get() = message.id
        override val items: List<MessageEntity> get() = listOf(message)
    }

    data class Album(override val items: List<MessageEntity>) : ChatRow {
        override val key: String get() = "album_" + items.first().id
    }
}

private const val ALBUM_MAX_GAP_MS = 10 * 60_000L
private val DEFAULT_CAPTIONS = setOf(
    "Photo partagée 🖼️", "Photo instantanée 📸", "Vidéo partagée 🎬"
)

private fun MessageEntity.canJoinAlbum(): Boolean =
    type in setOf("image", "photo", "video") && !isViewOnce && !isDeletedForEveryone &&
        replyToContent.isNullOrBlank() && (content.isBlank() || content in DEFAULT_CAPTIONS)

/** Regroupe les photos/vidéos qui se suivent, même personne, même jour. */
fun buildChatRows(messages: List<MessageEntity>, dayOf: (Long) -> String): List<ChatRow> {
    val rows = ArrayList<ChatRow>(messages.size)
    val run = ArrayList<MessageEntity>()
    fun flush() {
        when {
            run.size >= 2 -> rows.add(ChatRow.Album(run.toList()))
            run.size == 1 -> rows.add(ChatRow.Single(run[0]))
        }
        run.clear()
    }
    for (m in messages) {
        if (!m.canJoinAlbum()) {
            flush()
            rows.add(ChatRow.Single(m))
            continue
        }
        val last = run.lastOrNull()
        if (last != null && (last.senderId != m.senderId ||
                m.createdAt - last.createdAt > ALBUM_MAX_GAP_MS ||
                dayOf(last.createdAt) != dayOf(m.createdAt))
        ) {
            flush()
        }
        run.add(m)
    }
    flush()
    return rows
}

/** Retourne l'état d'envoi le moins avancé parmi les éléments d'un album. */
fun worstAlbumStatus(items: List<MessageEntity>): String {
    if (items.isEmpty()) return "sent"
    val rank = mapOf(
        "failed" to 0,
        "pending" to 1,
        "sent" to 2,
        "delivered" to 3,
        "read" to 4
    )
    return items.minByOrNull { rank[it.status] ?: 2 }?.status ?: "sent"
}
