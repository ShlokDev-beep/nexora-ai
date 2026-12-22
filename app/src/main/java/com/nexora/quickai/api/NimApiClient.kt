package com.nexora.quickai.api

import com.google.gson.GsonBuilder
import com.nexora.quickai.db.Message
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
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
    val `object`: String,
    val created: Long,
    val model: String,
    val choices: List<NimChoice>?,
    val usage: NimUsage?
)

data class NimUsage(
    val prompt_tokens: Int,
    val completion_tokens: Int,
    val total_tokens: Int
)

data class NimModel(
    val id: String,
    val `object`: String,
    val owned_by: String
)

data class NimModelsResponse(
    val `object`: String,
    val data: List<NimModel>
)

class NimApiClient(
    private val apiKey: String,
    private val baseUrl: String = "https://integrate.api.nvidia.com/v1"
) {
    private val gson = GsonBuilder().create()
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchModels(): Result<List<String>> = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl/models")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Accept", "application/json")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("NVIDIA HTTP ${response.code}"))
                }
                val json = response.body?.string() ?: "{}"
                val modelsResponse = gson.fromJson(json, NimModelsResponse::class.java)
                val modelIds = modelsResponse.data.map { it.id }
                Result.success(modelIds)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun streamChat(model: String, messages: List<NimMessage>): Flow<String> = callbackFlow<String> {
        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Accept", "text/event-stream")
            .post(gson.toJson(NimChatRequest(model, messages)).toRequestBody(jsonMediaType))
            .build()

        val listener = object : EventSourceListener() {
            private val output = StringBuilder()
            private var finished = false

            private fun complete() {
                if (finished) return
                finished = true
                if (output.isEmpty()) close(IllegalStateException("The model returned no text"))
                else close()
            }

            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (finished) return
                if (data.trim() == "[DONE]") {
                    complete()
                    return
                }
                try {
                    val json = com.google.gson.JsonParser.parseString(data).asJsonObject
                    if (json.has("error")) throw IllegalStateException("NVIDIA returned a streaming error")
                    val response = gson.fromJson(json, NimChatResponse::class.java)
                    val choice = response.choices?.firstOrNull()
                    val delta = choice?.delta?.content ?: choice?.message?.content
                    if (!delta.isNullOrEmpty()) {
                        output.append(delta)
                        trySend(output.toString())
                    }
                    if (choice?.finish_reason != null) complete()
                } catch (e: Exception) {
                    finished = true
                    close(e)
                }
            }

            override fun onClosed(eventSource: EventSource) {
                complete()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (finished) return
                finished = true
                val message = response?.let { "NVIDIA HTTP ${it.code}" }
                    ?: t?.message ?: "Stream failed"
                close(java.io.IOException(message, t))
            }
        }
        val source = EventSources.createFactory(client).newEventSource(request, listener)
        awaitClose { source.cancel() }
    }.buffer(Channel.CONFLATED)

    suspend fun sendChatNonStream(
        model: String,
        messages: List<NimMessage>
    ): Result<NimChatResponse> = withContext(kotlinx.coroutines.Dispatchers.IO) {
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
            .addHeader("Content-Type", jsonMediaType.toString())
            .post(json.toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: "{}"
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("NVIDIA HTTP ${response.code}"))
                }
                val nimResponse = gson.fromJson(body, NimChatResponse::class.java)
                Result.success(nimResponse)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun cancelAll() {
        client.dispatcher.cancelAll()
    }

    fun shutdown() {
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
    }

    companion object {
        fun messagesFromDb(messages: List<Message>): List<NimMessage> {
            return messages.map { it.toNimMessage() }
        }
    }
}

internal fun Message.toNimMessage(): NimMessage {
    return NimMessage(role = role, content = content)
}