package com.example.data.db

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey
import com.example.model.ChatMessage
import com.example.model.MediaAttachment
import com.example.model.ReplyInfo

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val username: String,
    val message: String,
    val time: String,
    val timestamp: String,
    val mediaType: String? = null,
    val mediaUrl: String? = null,
    val mediaName: String? = null,
    val replyToId: String? = null,
    val replyToUsername: String? = null,
    val replyToText: String? = null,
    val edited: Boolean = false
) {
    fun toDomain(): ChatMessage {
        val media = if (!mediaUrl.isNullOrEmpty() || !mediaType.isNullOrEmpty()) {
            MediaAttachment(
                type = mediaType ?: "image",
                url = mediaUrl ?: "",
                name = mediaName
            )
        } else null

        val replyInfo = if (!replyToId.isNullOrEmpty()) {
            ReplyInfo(
                id = replyToId,
                username = replyToUsername ?: "",
                text = replyToText ?: ""
            )
        } else null

        return ChatMessage(
            id = id,
            username = username,
            message = message,
            time = time,
            timestamp = timestamp,
            media = media,
            replyTo = replyInfo,
            edited = edited
        )
    }

    companion object {
        fun fromDomain(msg: ChatMessage, chatId: String): ChatMessageEntity {
            return ChatMessageEntity(
                id = msg.id.ifEmpty { java.util.UUID.randomUUID().toString() },
                chatId = chatId,
                username = msg.username,
                message = msg.message,
                time = msg.time,
                timestamp = msg.timestamp,
                mediaType = msg.media?.type,
                mediaUrl = msg.media?.url,
                mediaName = msg.media?.name,
                replyToId = msg.replyTo?.id,
                replyToUsername = msg.replyTo?.username,
                replyToText = msg.replyTo?.text,
                edited = msg.edited
            )
        }
    }
}

@Entity(tableName = "chat_messages_fts")
@Fts4(contentEntity = ChatMessageEntity::class)
data class ChatMessageFtsEntity(
    val message: String,
    val username: String
)
