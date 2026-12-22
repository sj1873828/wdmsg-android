package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.ChatTarget

@Entity(tableName = "chat_targets")
data class ChatTargetEntity(
    @PrimaryKey val id: String,
    val type: String,
    val title: String,
    val avatarUrl: String? = null,
    val otherUser: String? = null,
    val lastMsg: String = "",
    val lastTime: String = "",
    val lastTimestamp: Long = 0L,
    val unreadCount: Int = 0,
    val status: String = "offline",
    val statusText: String = "desconectado"
) {
    fun toDomain(): ChatTarget {
        return ChatTarget(
            id = id,
            type = type,
            title = title,
            avatarUrl = avatarUrl,
            otherUser = otherUser,
            lastMsg = lastMsg,
            lastTime = lastTime,
            lastTimestamp = lastTimestamp,
            unreadCount = unreadCount,
            status = status,
            statusText = statusText
        )
    }

    companion object {
        fun fromDomain(target: ChatTarget): ChatTargetEntity {
            return ChatTargetEntity(
                id = target.id,
                type = target.type,
                title = target.title,
                avatarUrl = target.avatarUrl,
                otherUser = target.otherUser,
                lastMsg = target.lastMsg,
                lastTime = target.lastTime,
                lastTimestamp = target.lastTimestamp,
                unreadCount = target.unreadCount,
                status = target.status,
                statusText = target.statusText
            )
        }
    }
}
