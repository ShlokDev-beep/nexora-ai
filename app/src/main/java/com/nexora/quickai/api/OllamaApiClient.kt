package com.nexora.quickai.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class OllamaMessage(val role: String, val content: String)

/** Native Ollama API, restricted to the phone's loopback interface. */
class OllamaApiClient {
    companion object {
        private const val BASE_URL = "http://127.0.0.1:11434"
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .build()
        private val modelClient = client.newBuilder()
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
        private fun isLocalName(name: String): Boolean =
            name.isNotBlank() && !name.lowercase().contains("cloud")

        private fun transportError(e: Exception): IOException {
            val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            return IOException("Local Ollama: " + detail + ". Check that Ollama is running on the phone.", e)
        }
    }

    suspend fun fetchModels(): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(BASE_URL + "/api/tags").get().build()
            modelClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP " + response.code)
                val models = JSONObject(response.body?.string() ?: error("Empty response"))
                    .getJSONArray("models")
                val names = (0 until models.length()).mapNotNull { index ->
                    val entry = models.optJSONObject(index) ?: return@mapNotNull null
                    val name = entry.optString("name", entry.optString("model")).trim()
                    name.takeIf { isLocalName(it) && (entry.isNull("remote_host") || entry.optString("remote_host").isBlank()) &&
                        (entry.isNull("remote_model") || entry.optString("remote_model").isBlank()) }
                }.distinct().sorted()
                Result.success(names)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(transportError(e))
        }
    }

    fun streamChat(model: String, messages: List<OllamaMessage>): Flow<String> =
        callbackFlow<String> {
            // Re-check that the chosen model is installed before every request. Never pull
            // or route to a cloud model from this application.
            require(isLocalName(model)) { "Choose an installed local model" }
            val installed = fetchModels().getOrThrow()
            require(model in installed) { "Model not installed. In Termux, run ollama pull " + model }
            val body = JSONObject().apply {
                put("model", model)
                put("stream", true)
                put("think", false)
                put("keep_alive", "2m")
                put("messages", JSONArray(messages.map { message ->
                    JSONObject().put("role", message.role).put("content", message.content)
                }))
                put("options", JSONObject()
                    .put("num_ctx", 2048)
                    .put("num_predict", 256)
                    .put("temperature", 0.4))
            }
            val request = Request.Builder()
                .url(BASE_URL + "/api/chat")
                .header("Accept", "application/x-ndjson")
                .post(body.toString().toRequestBody(JSON))
                .build()
            val call = client.newCall(request)
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    close(transportError(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            if (!it.isSuccessful) {
                                val detail = it.body?.string()?.let { raw ->
                                    runCatching { JSONObject(raw).optString("error") }.getOrNull()
                                }.orEmpty().take(300)
                                throw IOException("Ollama HTTP " + it.code + ": " + detail)
                            }
                            val source = it.body?.source() ?: throw IOException("Empty response")
                            val output = StringBuilder()
                            var done = false
                            while (!done && !call.isCanceled()) {
                                val line = source.readUtf8Line() ?: break
                                if (line.isBlank()) continue
                                val chunk = JSONObject(line)
                                val error = chunk.optString("error")
                                if (error.isNotBlank()) throw IOException(error.take(300))
                                val content = chunk.optJSONObject("message")?.optString("content").orEmpty()
                                if (content.isNotEmpty()) {
                                    output.append(content)
                                    trySend(output.toString())
                                }
                                done = chunk.optBoolean("done")
                            }
                            if (!done) throw IOException("Connection ended before the reply finished")
                            if (output.isBlank()) throw IOException("The model returned no text")
                            close()
                        }
                    } catch (e: Exception) {
                        close(transportError(e))
                    }
                }
            })
            awaitClose { call.cancel() }
        }.buffer(Channel.CONFLATED).flowOn(Dispatchers.IO)
}
