package com.nexora.quickai.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "memories")
@Serializable
data class Memory(
    @PrimaryKey val id: String,
    val fact: String,
    val category: String, // "preference", "personal", "technical", "general"
    val confidence: Float, // 0.0 to 1.0
    val sourceMessageId: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val accessCount: Int = 0,
    val lastAccessed: Long = 0
) {
    companion object {
        fun create(
            fact: String,
            category: String,
            confidence: Float,
            sourceMessageId: String? = null
        ): Memory {
            val now = System.currentTimeMillis()
            return Memory(
                id = java.util.UUID.randomUUID().toString(),
                fact = fact,
                category = category,
                confidence = confidence,
                sourceMessageId = sourceMessageId,
                createdAt = now,
                updatedAt = now
            )
        }
    }
}