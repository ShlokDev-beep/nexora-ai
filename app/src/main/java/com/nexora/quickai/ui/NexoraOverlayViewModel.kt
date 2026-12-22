package com.nexora.quickai.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableStateFlow
import androidx.lifecycle.viewModelScope
import com.nexora.quickai.api.NimApiClient
import com.nexora.quickai.api.NimMessage
import com.nexora.quickai.db.Message
import com.nexora.quickai.db.NexoraRepository
import com.nexora.quickai.memory.MemoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

sealed interface OverlayState {
    data class Collapsed(val hasConversation: Boolean) : OverlayState
    data class Expanded(
        val messages: List<Message>,
        val streamingContent: String?,
        val isStreaming: Boolean,
        val status: String?
    ) : OverlayState
    data class Configuring(val message: String?) : OverlayState
    data class Error(val message: String) : OverlayState
}

class NexoraOverlayViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = NexoraRepository(application)
    private var apiClient: NimApiClient? = null
    private var memoryManager: MemoryManager? = null
    private var currentModel: String? = null
    private var apiKey: String? = null

    private val _state = MutableStateFlow<OverlayState>(OverlayState.Collapsed(false))
    val state = _state.asStateFlow()

    private val _isConfigured = MutableStateFlow(false)
    val isConfigured = _isConfigured.asStateFlow()

    init {
        loadConfiguration()
        observeConversation()
    }

    private fun loadConfiguration() {
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = application.getSharedPreferences("nexora_v5", 0)
            apiKey = prefs.getString("api_key", null)
            currentModel = prefs.getString("selected_model", null)

            if (apiKey != null && currentModel != null) {
                apiClient = NimApiClient(apiKey!!)
                memoryManager = MemoryManager(application, repository, apiClient!!, this)
                _isConfigured.value = true
                _state.value = OverlayState.Collapsed(true)
            } else {
                _state.value = OverlayState.Configuring("Enter your NVIDIA NIM API key")
            }
        }
    }

    private fun observeConversation() {
        viewModelScope.launch {
            repository.messagesForPhoneChat.collect { messages ->
                val hasConv = messages.isNotEmpty()
                when (val currentState = _state.value) {
                    is OverlayState.Collapsed -> {
                        if (hasConv != currentState.hasConversation) {
                            _state.value = OverlayState.Collapsed(hasConv)
                        }
                    }
                    is OverlayState.Expanded -> {
                        _state.value = OverlayState.Expanded(
                            messages = messages,
                            streamingContent = currentState.streamingContent,
                            isStreaming = currentState.isStreaming,
                            status = currentState.status
                        )
                    }
                    else -> {}
                }
            }
        }
    }

    fun configure(apiKey: String, model: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val client = NimApiClient(apiKey)
            val modelsResult = client.fetchModels().await()

            if (modelsResult.isSuccess) {
                val models = modelsResult.getOrNull() ?: emptyList()
                if (model in models) {
                    val prefs = application.getSharedPreferences("nexora_v5", 0)
                    prefs.edit()
                        .putString("api_key", apiKey)
                        .putString("selected_model", model)
                        .apply()

                    this.apiKey = apiKey
                    currentModel = model
                    apiClient = client
                    memoryManager = MemoryManager(application, repository, client, this)
                    _isConfigured.value = true
                    _state.value = OverlayState.Collapsed(true)
                    ensurePhoneChat(model)
                } else {
                    _state.value = OverlayState.Error("Selected model not available")
                }
            } else {
                _state.value = OverlayState.Error(modelsResult.exceptionOrNull()?.message ?: "Failed to fetch models")
            }
        }
    }

    private suspend fun ensurePhoneChat(model: String) {
        val chat = repository.getOrCreatePhoneChat(model).await()
        if (chat.model != model) {
            repository.updateChatModel(model).await()
        }
    }

    fun fetchAvailableModels(onResult: (Result<List<String>>) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val client = NimApiClient(apiKey!!)
            val result = client.fetchModels().await()
            onResult(result)
        }
    }

    fun sendMessage(prompt: String) {
        if (!_isConfigured.value || apiClient == null || currentModel == null) return

        val currentState = _state.value
        val messages = when (currentState) {
            is OverlayState.Collapsed -> repository.getMessagesForPhoneChatOnce().await()
            is OverlayState.Expanded -> currentState.messages
            else -> emptyList()
        }

        val userMessage = Message.createUser(
            chatId = "phone_chat",
            parentId = messages.lastOrNull()?.id,
            content = prompt,
            model = currentModel!!
        )

        val assistantMessage = Message.createAssistant(
            chatId = "phone_chat",
            parentId = userMessage.id,
            model = currentModel!!
        )

        viewModelScope.launch(Dispatchers.IO) {
            repository.insertMessage(userMessage).await()
            repository.insertMessage(assistantMessage).await()

            _state.value = OverlayState.Expanded(
                messages = messages + userMessage,
                streamingContent = "Thinking…",
                isStreaming = true,
                status = null
            )
        }

        // Get relevant memories
        viewModelScope.launch(Dispatchers.IO) {
            val memories = memoryManager?.getRelevantMemories(prompt)?.await() ?: emptyList()
            val memoryContext = if (memories.isNotEmpty()) {
                "\n\n[Relevant memories:\n${memories.map { "- ${it.fact} (confidence: ${it.confidence})" }.joinToString("\n")}\n]"
            } else ""

            // Build message history for API
            val apiMessages = mutableListOf<NimMessage>()
            
            // System prompt with memories
            val systemPrompt = buildSystemPrompt(memoryContext)
            apiMessages.add(NimMessage("system", systemPrompt))

            // Recent conversation (last 20 messages to manage context)
            val recentMessages = messages.takeLast(20)
            apiMessages.addAll(NimApiClient.messagesFromDb(recentMessages))
            apiMessages.add(NimMessage("user", prompt))

            // Stream response
            apiClient!!.sendChatStream(
                model = currentModel!!,
                messages = apiMessages,
                onChunk = { content ->
                    viewModelScope.launch {
                        val state = _state.value
                        if (state is OverlayState.Expanded) {
                            _state.value = OverlayState.Expanded(
                                messages = state.messages,
                                streamingContent = content,
                                isStreaming = true,
                                status = null
                            )
                        }
                    }
                },
                onComplete = { result ->
                    viewModelScope.launch(Dispatchers.IO) {
                        when (result) {
                            is Result.Success -> {
                                val finalContent = result.getOrNull() ?: ""
                                
                                // Update assistant message with final content
                                val updatedAssistant = assistantMessage.copy(
                                    content = finalContent,
                                    isStreaming = false
                                )
                                repository.updateMessage(updatedAssistant).await()
                                repository.updateParentMessageId(updatedAssistant.id).await()

                                // Extract memories from this exchange
                                val exchangeMessages = (recentMessages + userMessage + updatedAssistant).map { it.toNimMessage() }
                                memoryManager?.extractMemoriesFromConversation(exchangeMessages)

                                _state.value = OverlayState.Expanded(
                                    messages = messages + userMessage + updatedAssistant,
                                    streamingContent = null,
                                    isStreaming = false,
                                    status = null
                                )
                            }
                            is Result.Failure -> {
                                val errorMsg = result.exceptionOrNull()?.message ?: "Request failed"
                                
                                // Remove streaming message, show error
                                repository.deleteMessage(assistantMessage.id).await()
                                
                                val currentState = _state.value
                                val currentMessages = when (currentState) {
                                    is OverlayState.Expanded -> currentState.messages
                                    else -> messages
                                }
                                
                                _state.value = OverlayState.Expanded(
                                    messages = currentMessages + userMessage,
                                    streamingContent = null,
                                    isStreaming = false,
                                    status = "Error: $errorMsg"
                                )
                            }
                        }
                    }
                }
            )
        }
    }

    private fun buildSystemPrompt(memoryContext: String): String {
        return """
            You are NEXORA AI, a private personal AI assistant created by Shlok Arora.
            
            Respond directly, accurately and concisely.
            Answer simple questions immediately.
            Retrieve personal memories only when relevant.
            Automatically remember useful long-term information through the application's supported memory mechanism.
            When the user states a preference, acknowledge it briefly instead of providing an unsolicited tutorial.
            Never fabricate information or claim unperformed actions.
            Protect user privacy and credentials.
            Prioritise free, local and open-source solutions.
            Provide complete replacement code when modifying files.
            Never intentionally implement malicious functionality.
            Never use em dashes.
            $memoryContext
        """.trimIndent()
    }

    fun expand() {
        val currentState = _state.value
        if (currentState is OverlayState.Collapsed) {
            val messages = repository.getMessagesForPhoneChatOnce().await()
            _state.value = OverlayState.Expanded(
                messages = messages,
                streamingContent = null,
                isStreaming = false,
                status = null
            )
        }
    }

    fun collapse() {
        _state.value = OverlayState.Collapsed(
            hasConversation = repository.getMessagesForPhoneChatOnce().await().isNotEmpty()
        )
    }

    fun clearConversation() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearPhoneChatMessages().await()
            _state.value = OverlayState.Collapsed(false)
        }
    }

    fun clearMemories() {
        viewModelScope.launch(Dispatchers.IO) {
            memoryManager?.clearAllMemories()?.await()
        }
    }

    fun exportData(): String {
        return viewModelScope.coroutineContext.runBlocking {
            val messages = repository.getMessagesForPhoneChatOnce().await()
            val memories = repository.getAllMemoriesOnce().await()
            val chat = repository.getOrCreatePhoneChat(currentModel ?: "").await()
            
            val export = JSONObject()
            export.put("version", 5)
            export.put("exportedAt", System.currentTimeMillis())
            export.put("chat", JSONObject().apply {
                put("id", chat.id)
                put("title", chat.title)
                put("model", chat.model)
                put("createdAt", chat.createdAt)
                put("updatedAt", chat.updatedAt)
            })
            export.put("messages", JSONArray(messages.map { msg ->
                JSONObject().apply {
                    put("id", msg.id)
                    put("chatId", msg.chatId)
                    put("parentId", msg.parentId ?: JSONObject.NULL)
                    put("role", msg.role)
                    put("content", msg.content)
                    put("timestamp", msg.timestamp)
                    put("model", msg.model ?: JSONObject.NULL)
                }
            }))
            export.put("memories", JSONArray(memories.map { mem ->
                JSONObject().apply {
                    put("id", mem.id)
                    put("fact", mem.fact)
                    put("category", mem.category)
                    put("confidence", mem.confidence)
                    put("sourceMessageId", mem.sourceMessageId ?: JSONObject.NULL)
                    put("createdAt", mem.createdAt)
                    put("updatedAt", mem.updatedAt)
                    put("accessCount", mem.accessCount)
                    put("lastAccessed", mem.lastAccessed)
                }
            }))
            export.toString(2)
        }
    }

    fun importData(json: String): Boolean {
        return try {
            val obj = JSONObject(json)
            val messagesArray = obj.getJSONArray("messages")
            val memoriesArray = obj.optJSONArray("memories") ?: JSONArray()

            viewModelScope.launch(Dispatchers.IO) {
                repository.clearPhoneChatMessages().await()
                repository.clearAllMemories().await()

                val messages = mutableListOf<Message>()
                for (i in 0 until messagesArray.length()) {
                    val m = messagesArray.getJSONObject(i)
                    messages.add(Message(
                        id = m.getString("id"),
                        chatId = m.getString("chatId"),
                        parentId = m.optString("parentId", null)?.takeIf { it != "null" },
                        role = m.getString("role"),
                        content = m.getString("content"),
                        timestamp = m.getLong("timestamp"),
                        model = m.optString("model", null)?.takeIf { it != "null" },
                        isStreaming = false
                    ))
                }
                repository.insertMessages(messages).await()

                val memories = mutableListOf<Memory>()
                for (i in 0 until memoriesArray.length()) {
                    val m = memoriesArray.getJSONObject(i)
                    memories.add(Memory(
                        id = m.getString("id"),
                        fact = m.getString("fact"),
                        category = m.getString("category"),
                        confidence = m.getDouble("confidence").toFloat(),
                        sourceMessageId = m.optString("sourceMessageId", null)?.takeIf { it != "null" },
                        createdAt = m.getLong("createdAt"),
                        updatedAt = m.getLong("updatedAt"),
                        accessCount = m.getInt("accessCount"),
                        lastAccessed = m.getLong("lastAccessed")
                    ))
                }
                repository.insertMemories(memories).await()
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    override fun onCleared() {
        apiClient?.shutdown()
        super.onCleared()
    }
}