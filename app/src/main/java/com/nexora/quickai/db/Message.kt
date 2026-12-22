package com.nexora.quickai.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "messages")
@Serializable
data class Message(
    @PrimaryKey val id: String,
    val chatId: String,
    val parentId: String?,
    val role: String, // "user" or "assistant"
    val content: String,
    val timestamp: Long,
    val model: String?,
    val isStreaming: Boolean = false
) {
    companion object {
        fun createUser(chatId: String, parentId: String?, content: String, model: String): Message {
            return Message(
                id = java.util.UUID.randomUUID().toString(),
                chatId = chatId,
                parentId = parentId,
                role = "user",
                content = content,
                timestamp = System.currentTimeMillis(),
                model = model
            )
        }

        fun createAssistant(chatId: String, parentId: String?, model: String): Message {
            return Message(
                id = java.util.UUID.randomUUID().toString(),
                chatId = chatId,
                parentId = parentId,
                role = "assistant",
                content = "",
                timestamp = System.currentTimeMillis(),
                model = model,
                isStreaming = true
            )
        }
    }
}