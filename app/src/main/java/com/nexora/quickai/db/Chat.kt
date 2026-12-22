package com.nexora.quickai.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "chats")
@Serializable
data class Chat(
    @PrimaryKey val id: String,
    val title: String,
    val model: String,
    val createdAt: Long,
    val updatedAt: Long,
    val parentMessageId: String? = null
) {
    companion object {
        fun createPhoneChat(model: String): Chat {
            return Chat(
                id = "phone_chat",
                title = "PhoneChat",
                model = model,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        }
    }
}