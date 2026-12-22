package com.nexora.quickai.db

import android.content.Context
import kotlinx.coroutines.flow.Flow
import androidx.room.withTransaction
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

@OptIn(ExperimentalCoroutinesApi::class)
class NexoraRepository(private val context: Context) {
    private val db = NexoraDatabase.getInstance(context)
    private val chatDao = db.chatDao()
    private val messageDao = db.messageDao()
    private val memoryDao = db.memoryDao()

    // Chat operations
    suspend fun getOrCreatePhoneChat(model: String): Chat = db.withTransaction {
        chatDao.getPhoneChat() ?: Chat.createPhoneChat(model).also { chatDao.insert(it) }
    }

    suspend fun updateChatModel(model: String) {
        val chat = chatDao.getPhoneChat() ?: return
        chatDao.updateModel(chat.id, model, System.currentTimeMillis())
    }

    suspend fun updateParentMessageId(parentId: String) {
        val chat = chatDao.getPhoneChat() ?: return
        chatDao.updateParentMessageId(chat.id, parentId, System.currentTimeMillis())
    }

    val phoneChat: Flow<Chat?> = chatDao.observePhoneChat()

    // Message operations
    suspend fun insertMessage(message: Message) = messageDao.insert(message)

    suspend fun insertMessages(messages: List<Message>) = messageDao.insertAll(messages)

    suspend fun updateMessage(message: Message) = messageDao.update(message)

    val messagesForPhoneChat: Flow<List<Message>> = phoneChat.flatMapLatest { chat ->
        if (chat == null) flowOf(emptyList()) else messageDao.getMessagesForChat(chat.id)
    }

    suspend fun getMessagesForPhoneChatOnce(): List<Message> {
        val chat = chatDao.getPhoneChat() ?: return emptyList()
        return messageDao.getMessagesForChatOnce(chat.id)
    }

    suspend fun getStreamingAssistantMessage(): Message? {
        val chat = chatDao.getPhoneChat() ?: return null
        return messageDao.getStreamingAssistantMessage(chat.id)
    }

    suspend fun clearPhoneChatMessages() {
        val chat = chatDao.getPhoneChat() ?: return
        messageDao.deleteMessagesForChat(chat.id)
        chatDao.updateParentMessageId(chat.id, "", System.currentTimeMillis())
    }

    suspend fun getRecentMessages(limit: Int): List<Message> {
        val chat = chatDao.getPhoneChat() ?: return emptyList()
        return messageDao.getRecentMessages(chat.id, limit)
    }

    suspend fun deleteMessage(id: String) = messageDao.deleteMessage(id)

    // Validate import before calling; replace data atomically.
    suspend fun replaceData(model: String, messages: List<Message>, memories: List<Memory>) = db.withTransaction {
        val chat = getOrCreatePhoneChat(model)
        messageDao.deleteMessagesForChat(chat.id)
        memoryDao.clearAllMemories()
        messageDao.insertAll(messages.map { it.copy(chatId = chat.id, isStreaming = false) })
        memoryDao.insertAll(memories)
        chatDao.updateParentMessageId(chat.id, messages.lastOrNull()?.id.orEmpty(), System.currentTimeMillis())
    }

    // Memory operations
    suspend fun insertMemory(memory: Memory) = memoryDao.insert(memory)

    suspend fun insertMemories(memories: List<Memory>) = memoryDao.insertAll(memories)

    suspend fun updateMemory(memory: Memory) = memoryDao.update(memory)

    val allMemories: Flow<List<Memory>> = memoryDao.getAllMemories()

    suspend fun getAllMemoriesOnce(): List<Memory> = memoryDao.getAllMemoriesOnce()

    suspend fun searchMemories(query: String, limit: Int = 10): List<Memory> {
        return memoryDao.searchMemories("%$query%", limit)
    }

    suspend fun getMemoriesByCategory(category: String): List<Memory> {
        return memoryDao.getMemoriesByCategory(category)
    }

    suspend fun deleteMemory(id: String) = memoryDao.deleteMemory(id)

    suspend fun clearAllMemories() = memoryDao.clearAllMemories()

    suspend fun recordMemoryAccess(id: String) {
        memoryDao.recordAccess(id, System.currentTimeMillis())
    }

    suspend fun getMemoryCount(): Int = memoryDao.getMemoryCount()
}