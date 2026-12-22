package com.nexora.quickai.db

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class NexoraRepository(private val context: Context) {
    private val db = NexoraDatabase.getInstance(context)
    private val chatDao = db.chatDao()
    private val messageDao = db.messageDao()
    private val memoryDao = db.memoryDao()

    // Chat operations
    suspend fun getOrCreatePhoneChat(model: String): Chat {
        val existing = chatDao.getPhoneChat().await()
        return existing ?: Chat.createPhoneChat(model).also { chatDao.insert(it).await() }
    }

    suspend fun updateChatModel(model: String) {
        val chat = chatDao.getPhoneChat().await() ?: return
        chatDao.updateModel(chat.id, model, System.currentTimeMillis()).await()
    }

    suspend fun updateParentMessageId(parentId: String) {
        val chat = chatDao.getPhoneChat().await() ?: return
        chatDao.updateParentMessageId(chat.id, parentId, System.currentTimeMillis()).await()
    }

    val phoneChat: Flow<Chat?> = chatDao.getPhoneChat().map { it }

    // Message operations
    suspend fun insertMessage(message: Message) = messageDao.insert(message).await()

    suspend fun insertMessages(messages: List<Message>) = messageDao.insertAll(messages).await()

    suspend fun updateMessage(message: Message) = messageDao.update(message).await()

    val messagesForPhoneChat: Flow<List<Message>> = chatDao.getPhoneChat()
        .filterNotNull()
        .flatMapLatest { chat -> messageDao.getMessagesForChat(chat.id) }

    suspend fun getMessagesForPhoneChatOnce(): List<Message> {
        val chat = chatDao.getPhoneChat().await() ?: return emptyList()
        return messageDao.getMessagesForChatOnce(chat.id)
    }

    suspend fun getStreamingAssistantMessage(): Message? {
        val chat = chatDao.getPhoneChat().await() ?: return null
        return messageDao.getStreamingAssistantMessage(chat.id).await()
    }

    suspend fun clearPhoneChatMessages() {
        val chat = chatDao.getPhoneChat().await() ?: return
        messageDao.deleteMessagesForChat(chat.id).await()
        chatDao.updateParentMessageId(chat.id, "", System.currentTimeMillis()).await()
    }

    suspend fun getRecentMessages(limit: Int): List<Message> {
        val chat = chatDao.getPhoneChat().await() ?: return emptyList()
        return messageDao.getRecentMessages(chat.id, limit).await()
    }

    // Memory operations
    suspend fun insertMemory(memory: Memory) = memoryDao.insert(memory).await()

    suspend fun insertMemories(memories: List<Memory>) = memoryDao.insertAll(memories).await()

    suspend fun updateMemory(memory: Memory) = memoryDao.update(memory).await()

    val allMemories: Flow<List<Memory>> = memoryDao.getAllMemories()

    suspend fun getAllMemoriesOnce(): List<Memory> = memoryDao.getAllMemoriesOnce().await()

    suspend fun searchMemories(query: String, limit: Int = 10): List<Memory> {
        return memoryDao.searchMemories("%$query%", limit).await()
    }

    suspend fun getMemoriesByCategory(category: String): List<Memory> {
        return memoryDao.getMemoriesByCategory(category).await()
    }

    suspend fun deleteMemory(id: String) = memoryDao.deleteMemory(id).await()

    suspend fun clearAllMemories() = memoryDao.clearAllMemories().await()

    suspend fun recordMemoryAccess(id: String) {
        memoryDao.recordAccess(id, System.currentTimeMillis()).await()
    }

    suspend fun getMemoryCount(): Int = memoryDao.getMemoryCount().await()
}