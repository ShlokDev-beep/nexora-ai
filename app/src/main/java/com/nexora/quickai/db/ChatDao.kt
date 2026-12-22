package com.nexora.quickai.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(chat: Chat)

    @Update
    suspend fun update(chat: Chat)

    @Query("SELECT * FROM chats WHERE id = :id")
    suspend fun getChatById(id: String): Chat?

    @Query("SELECT * FROM chats WHERE id = 'phone_chat'")
    suspend fun getPhoneChat(): Chat?

    @Query("SELECT * FROM chats WHERE id = 'phone_chat'")
    fun observePhoneChat(): Flow<Chat?>

    @Query("SELECT * FROM chats ORDER BY updatedAt DESC")
    fun getAllChats(): Flow<List<Chat>>

    @Query("DELETE FROM chats WHERE id = :id")
    suspend fun deleteChat(id: String)

    @Query("UPDATE chats SET parentMessageId = :parentId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateParentMessageId(id: String, parentId: String, updatedAt: Long)

    @Query("UPDATE chats SET model = :model, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateModel(id: String, model: String, updatedAt: Long)
}