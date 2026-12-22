
package com.nexora.quickai.api

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.nexora.quickai.db.Message
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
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
import java.io.IOException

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
    apiKey: String,
    private val baseUrl: String =
        "https://integrate.api.nvidia.com/v1"
) {

    private val apiKey = apiKey.trim()
    private val gson = GsonBuilder().create()

    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType =
        "application/json; charset=utf-8".toMediaType()

    private fun authHeader(): String {
        require(apiKey.isNotBlank()) {
            "API key is empty"
        }

        require(apiKey.none {
            it.isWhitespace() || it.isISOControl()
        }) {
            "API key contains invalid whitespace"
        }

        return "Bearer $apiKey"
    }

    private fun readableError(e: Throwable): String {
        var message = e.message
        // Handle null, empty, or "NULL" message values
        if (message == null || message.isBlank() || message == "NULL") {
            message = "No error details"
        }
        // Redact API key from message if present
        if (apiKey.isNotBlank()) {
            message = message.replace(apiKey, "[REDACTED]")
        }

        return "${e.javaClass.simpleName}: $message"
    }

    // Fetch available NVIDIA models

    suspend fun fetchModels(): Result<List<String>> =
        withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/models")
                    .addHeader(
                        "Authorization",
                        authHeader()
                    )
                    .addHeader(
                        "Accept",
                        "application/json"
                    )
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->

                    check(response.isSuccessful) {
                        "NVIDIA HTTP ${response.code}"
                    }

                    val body = response.body?.string()
                        ?: error("Empty response from NVIDIA")

                    val json = JsonParser
                        .parseString(body)
                        .asJsonObject

                    val data = json.get("data")
                        ?.takeIf { it.isJsonArray }
                        ?.asJsonArray
                        ?: error("Missing model list")

                    val models = data.mapNotNull { item ->

                        if (!item.isJsonObject) {
                            null
                        } else {
                            item.asJsonObject
                                .get("id")
                                ?.takeIf {
                                    it.isJsonPrimitive &&
                                    it.asJsonPrimitive.isString
                                }
                                ?.asString
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                        }

                    }.distinct().sorted()

                    check(models.isNotEmpty()) {
                        "NVIDIA returned no model IDs"
                    }

                    Result.success(models)
                }

            } catch (e: CancellationException) {
                throw e

            } catch (e: Exception) {
                Result.failure(
                    IOException(readableError(e))
                )
            }
        }

    // Streaming chat

    fun streamChat(
        model: String,
        messages: List<NimMessage>
    ): Flow<String> = callbackFlow<String> {

        val requestBody = NimChatRequest(
            model = model,
            messages = messages,
            stream = true
        )

        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .addHeader(
                "Authorization",
                authHeader()
            )
            .addHeader(
                "Accept",
                "text/event-stream"
            )
            .post(
                gson.toJson(requestBody)
                    .toRequestBody(jsonMediaType)
            )
            .build()

        val listener = object : EventSourceListener() {

            private val output = StringBuilder()
            private var finished = false

            private fun complete() {
                if (finished) return

                finished = true

                if (output.isEmpty()) {
                    close(
                        IOException(
                            "The model returned no text"
                        )
                    )
                } else {
                    close()
                }
            }

            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {

                if (finished) return

                if (data.trim() == "[DONE]") {
                    complete()
                    return
                }

                try {
                    val json = JsonParser
                        .parseString(data)
                        .asJsonObject

                    if (json.has("error")) {
                        throw IOException(
                            "NVIDIA returned a streaming error"
                        )
                    }

                    val response = gson.fromJson(
                        json,
                        NimChatResponse::class.java
                    )

                    val choice =
                        response.choices?.firstOrNull()

                    val delta =
                        choice?.delta?.content
                            ?: choice?.message?.content

                    if (!delta.isNullOrEmpty()) {
                        output.append(delta)
                        trySend(output.toString())
                    }

                    if (choice?.finish_reason != null) {
                        complete()
                    }

                } catch (e: Exception) {
                    finished = true
                    close(
                        IOException(readableError(e))
                    )
                }
            }

            override fun onClosed(
                eventSource: EventSource
            ) {
                complete()
            }

            override fun onFailure(
                eventSource: EventSource,
                t: Throwable?,
                response: Response?
            ) {

                if (finished) return

                finished = true

                val message = response?.let {
                    "NVIDIA HTTP ${it.code}"
                } ?: t?.let {
                    readableError(it)
                } ?: "Unknown streaming error"

                close(IOException(message))
            }
        }

        val source = EventSources
            .createFactory(client)
            .newEventSource(request, listener)

        awaitClose {
            source.cancel()
        }

    }.buffer(Channel.CONFLATED)

    // Non-streaming chat and memory requests

    suspend fun sendChatNonStream(
        model: String,
        messages: List<NimMessage>
    ): Result<NimChatResponse> =
        withContext(Dispatchers.IO) {

            try {
                val requestBody = NimChatRequest(
                    model = model,
                    messages = messages,
                    stream = false
                )

                val request = Request.Builder()
                    .url("$baseUrl/chat/completions")
                    .addHeader(
                        "Authorization",
                        authHeader()
                    )
                    .addHeader(
                        "Accept",
                        "application/json"
                    )
                    .post(
                        gson.toJson(requestBody)
                            .toRequestBody(jsonMediaType)
                    )
                    .build()

                client.newCall(request).execute().use { response ->

                    check(response.isSuccessful) {
                        "NVIDIA HTTP ${response.code}"
                    }

                    val body = response.body?.string()
                        ?: error("Empty NVIDIA response")

                    val json = JsonParser
                        .parseString(body)
                        .asJsonObject

                    check(!json.has("error")) {
                        "NVIDIA returned an API error"
                    }

                    val result = gson.fromJson(
                        json,
                        NimChatResponse::class.java
                    )

                    check(result != null) {
                        "Could not parse response"
                    }

                    Result.success(result)
                }

            } catch (e: CancellationException) {
                throw e

            } catch (e: Exception) {
                Result.failure(
                    IOException(readableError(e))
                )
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

        fun messagesFromDb(
            messages: List<Message>
        ): List<NimMessage> {
            return messages.map {
                it.toNimMessage()
            }
        }
    }
}

internal fun Message.toNimMessage(): NimMessage {
    return NimMessage(
        role = role,
        content = content
    )
}
