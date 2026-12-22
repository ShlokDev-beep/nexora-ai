package com.nexora.quickai.api

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.nexora.quickai.db.Message
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

data class NimMessage(
    val role: String,
    val content: String
)

data class NimChatRequest(
    val model: String,
    val messages: List<NimMessage>,
    val stream: Boolean = true,
    val temperature: Float = 0.7f,
    val max_tokens: Int = 4096,
    val top_p: Float = 1.0f
)

data class NimChoice(
    val index: Int,
    val delta: NimDelta?,
    val message: NimDelta?,
    val finish_reason: String?
)

data class NimDelta(
    val role: String?,
    val content: String?
)

data class NimChatResponse(
    val id: String,
    val object: String,
    val created: Long,
    val model: String,
    val choices: List<NimChoice>,
    val usage: NimUsage?
)

data class NimUsage(
    val prompt_tokens: Int,
    val completion_tokens: Int,
    val total_tokens: Int
)

data class NimModel(
    val id: String,
    val object: String,
    val owned_by: String
)

data class NimModelsResponse(
    val object: String,
    val data: List<NimModel>
)

class NimApiClient(
    private val apiKey: String,
    private val baseUrl: String = "https://integrate.api.nvidia.com/v1"
) {
    private val gson = GsonBuilder().create()
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchModels(): Result<List<String>> = withContext(okhttp3.Dispatcher().executorService.asCoroutineDispatcher()) {
        val request = Request.Builder()
            .url("$baseUrl/models")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Accept", "application/json")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    return@withContext Result.failure(Exception("HTTP ${response.code}: $errorBody"))
                }
                val json = response.body?.string() ?: "{}"
                val modelsResponse = gson.fromJson(json, NimModelsResponse::class.java)
                val modelIds = modelsResponse.data.map { it.id }
                Result.success(modelIds)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendChatStream(
        model: String,
        messages: List<NimMessage>,
        onChunk: (String) -> Unit,
        onComplete: (Result<String>) -> Unit
    ) {
        val requestBody = NimChatRequest(
            model = model,
            messages = messages
        )
        val json = gson.toJson(requestBody)

        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Accept", "text/event-stream")
            .addHeader("Content-Type", jsonMediaType)
            .post(json.toRequestBody(jsonMediaType))
            .build()

        val eventSourceListener = object : EventSourceListener() {
            private val buffer = StringBuilder()

            override fun onOpen(eventSource: EventSource, response: Response) {
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: "Unknown error"
                    onComplete(Result.failure(Exception("HTTP ${response.code}: $errorBody")))
                    eventSource.cancel()
                }
            }

            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                if (data == "[DONE]") {
                    onComplete(Result.success(buffer.toString()))
                    return
                }

                try {
                    val response = gson.fromJson(data, NimChatResponse::class.java)
                    val choice = response.choices.firstOrNull()
                    val delta = choice?.delta?.content ?: choice?.message?.content
                    if (delta != null && delta.isNotEmpty()) {
                        buffer.append(delta)
                        onChunk(buffer.toString())
                    }
                    if (choice?.finish_reason != null) {
                        onComplete(Result.success(buffer.toString()))
                        eventSource.cancel()
                    }
                } catch (e: Exception) {
                    // Ignore parsing errors for partial chunks
                }
            }

            override fun onClosed(eventSource: EventSource) {
                if (buffer.isNotEmpty()) {
                    onComplete(Result.success(buffer.toString()))
                }
            }

            override fun onFailure(eventSource: EventSource?, t: Throwable, response: Response?) {
                val errorMsg = response?.body?.string() ?: t.message ?: "Stream failed"
                onComplete(Result.failure(Exception(errorMsg)))
            }
        }

        EventSources.createFactory(client).newEventSource(request, eventSourceListener)
    }

    suspend fun sendChatNonStream(
        model: String,
        messages: List<NimMessage>
    ): Result<NimChatResponse> = withContext(okhttp3.Dispatcher().executorService.asCoroutineDispatcher()) {
        val requestBody = NimChatRequest(
            model = model,
            messages = messages,
            stream = false
        )
        val json = gson.toJson(requestBody)

        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Accept", "application/json")
            .addHeader("Content-Type", jsonMediaType)
            .post(json.toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: "{}"
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code}: $body"))
                }
                val nimResponse = gson.fromJson(body, NimChatResponse::class.java)
                Result.success(nimResponse)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun cancelAll() {
        client.dispatcher().cancelAll()
    }

    fun shutdown() {
        client.connectionPool().evictAll()
    }

    companion object {
        fun messagesFromDb(messages: List<Message>): List<NimMessage> {
            return messages.map { Message.toNimMessage(it) }
        }
    }
}

internal fun Message.toNimMessage(): NimMessage {
    return NimMessage(role = role, content = content)
}