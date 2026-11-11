package com.pocketide.app.data.ai

import com.pocketide.app.data.settings.SettingsStore
import com.pocketide.app.security.KeystoreManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ChatMessage(val role: String, val content: String)

sealed class AiStreamEvent {
    data class Token(val text: String) : AiStreamEvent()
    data class Error(val message: String) : AiStreamEvent()
    object Done : AiStreamEvent()
}

class AiRepository(
    private val settings: SettingsStore,
    private val keystore: KeystoreManager
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    val apiKey: String get() = keystore.getString("api_key")

    fun setApiKey(key: String) = keystore.putString("api_key", key)
    fun clearApiKey() = keystore.remove("api_key")

    fun chat(history: List<ChatMessage>, fileContext: String?, fileName: String? = null): Flow<AiStreamEvent> {
        val preset = settings.aiProviderPreset
        return when (preset) {
            "free" -> streamFreeAi(history, fileContext, fileName)
            "groq", "gemini", "openrouter", "github" -> streamOpenAi(history, fileContext, fileName)
            "openai" -> if (apiKey.isBlank()) streamFreeAi(history, fileContext, fileName) else streamOpenAi(history, fileContext, fileName)
            "anthropic" -> streamAnthropic(history, fileContext, fileName)
            "ollama" -> streamOllama(history, fileContext, fileName)
            "custom" -> streamCustom(history, fileContext, fileName)
            else -> streamFreeAi(history, fileContext, fileName)
        }
    }

    private fun streamFreeAi(history: List<ChatMessage>, fileContext: String?, fileName: String? = null): Flow<AiStreamEvent> =
        callbackFlow {
            val messages = buildOpenAiMessages(history, fileContext, fileName)
            val modelName = if (settings.aiModel.isBlank() || settings.aiModel == "openai-fast") "openai" else settings.aiModel
            val body = JSONObject().apply {
                put("model", modelName)
                put("stream", true)
                put("messages", messages)
            }.toString().toRequestBody("application/json".toMediaType())

            val baseUrl = settings.aiBaseUrl.ifBlank { "https://text.pollinations.ai" }.trimEnd('/')
            val rawPath = settings.aiRequestPath.ifBlank { "/" }
            val path = if (rawPath.startsWith('/')) rawPath else "/$rawPath"
            val url = if (path == "/") "$baseUrl/" else "$baseUrl$path"

            val reqBuilder = Request.Builder()
                .url(url)
                .addHeader("Content-Type", "application/json")
                .addHeader("User-Agent", "PocketIDE/1.0")
                .post(body)

            if (apiKey.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $apiKey")
            }

            val request = reqBuilder.build()

            val listener = object : EventSourceListener() {
                override fun onEvent(source: EventSource, id: String?, type: String?, data: String) {
                    if (data == "[DONE]") {
                        trySend(AiStreamEvent.Done)
                        return
                    }
                    runCatching {
                        val deltaObj = JSONObject(data)
                            .optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("delta")
                        val content = deltaObj?.optString("content", "") ?: ""
                        val reasoning = deltaObj?.optString("reasoning", "") ?: ""
                        val text = if (content.isNotEmpty()) content else reasoning
                        if (text.isNotEmpty()) trySend(AiStreamEvent.Token(text))
                    }
                }
                override fun onFailure(source: EventSource, t: Throwable?, response: Response?) {
                    val msg = response?.let { "HTTP ${it.code}: ${it.message}" } ?: (t?.message ?: "Network error")
                    trySend(AiStreamEvent.Error(msg))
                    close()
                }
                override fun onClosed(source: EventSource) {
                    close()
                }
            }

            val source = EventSources.createFactory(client).newEventSource(request, listener)
            awaitClose { source.cancel() }
        }

    private fun streamOpenAi(history: List<ChatMessage>, fileContext: String?, fileName: String? = null): Flow<AiStreamEvent> =
        callbackFlow {
            val messages = buildOpenAiMessages(history, fileContext, fileName)
            val body = JSONObject().apply {
                put("model", settings.aiModel)
                put("stream", true)
                put("messages", messages)
            }.toString().toRequestBody("application/json".toMediaType())

            val url = settings.aiBaseUrl.trimEnd('/') + settings.aiRequestPath
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer ${apiKey}")
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()

            val listener = object : EventSourceListener() {
                override fun onEvent(source: EventSource, id: String?, type: String?, data: String) {
                    if (data == "[DONE]") { trySend(AiStreamEvent.Done); return }
                    runCatching {
                        val delta = JSONObject(data)
                            .optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("delta")
                            ?.optString("content", "") ?: ""
                        if (delta.isNotEmpty()) trySend(AiStreamEvent.Token(delta))
                    }
                }
                override fun onFailure(source: EventSource, t: Throwable?, response: Response?) {
                    val msg = response?.let { "HTTP ${it.code}: ${it.message}" } ?: (t?.message ?: "Unknown error")
                    trySend(AiStreamEvent.Error(msg))
                    close()
                }
                override fun onClosed(source: EventSource) { close() }
            }

            val source = EventSources.createFactory(client).newEventSource(request, listener)
            awaitClose { source.cancel() }
        }

    private fun streamAnthropic(history: List<ChatMessage>, fileContext: String?, fileName: String? = null): Flow<AiStreamEvent> =
        callbackFlow {
            val fileDesc = if (!fileName.isNullOrBlank()) "file `$fileName`" else "open file"
            val systemMsg = fileContext?.takeIf { it.isNotBlank() }?.let { "You are PocketIDE AI coding assistant with direct editor access. The user has $fileDesc open:\n\n```\n$it\n```\nFormat all code in markdown code blocks." } ?: ""

            val messages = JSONArray().apply {
                history.forEach { put(JSONObject().put("role", it.role).put("content", it.content)) }
            }
            val bodyObj = JSONObject().apply {
                put("model", settings.aiModel)
                put("max_tokens", 4096)
                if (systemMsg.isNotBlank()) put("system", systemMsg)
                put("messages", messages)
                put("stream", true)
            }
            val body = bodyObj.toString().toRequestBody("application/json".toMediaType())
            val url = settings.aiBaseUrl.trimEnd('/') + settings.aiRequestPath

            val request = Request.Builder()
                .url(url)
                .addHeader("x-api-key", apiKey)
                .addHeader("anthropic-version", "2023-06-01")
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()

            val listener = object : EventSourceListener() {
                override fun onEvent(source: EventSource, id: String?, type: String?, data: String) {
                    if (type == "content_block_delta") {
                        runCatching {
                            val delta = JSONObject(data).optJSONObject("delta")?.optString("text", "") ?: ""
                            if (delta.isNotEmpty()) trySend(AiStreamEvent.Token(delta))
                        }
                    } else if (type == "message_stop") {
                        trySend(AiStreamEvent.Done)
                    }
                }
                override fun onFailure(source: EventSource, t: Throwable?, response: Response?) {
                    val msg = response?.let { "HTTP ${it.code}: ${it.message}" } ?: (t?.message ?: "Unknown error")
                    trySend(AiStreamEvent.Error(msg))
                    close()
                }
                override fun onClosed(source: EventSource) { close() }
            }

            val source = EventSources.createFactory(client).newEventSource(request, listener)
            awaitClose { source.cancel() }
        }

    private fun streamOllama(history: List<ChatMessage>, fileContext: String?, fileName: String? = null): Flow<AiStreamEvent> =
        callbackFlow {
            val messages = buildOpenAiMessages(history, fileContext, fileName)
            val body = JSONObject().apply {
                put("model", settings.aiModel)
                put("messages", messages)
                put("stream", true)
            }.toString().toRequestBody("application/json".toMediaType())

            val url = settings.aiBaseUrl.trimEnd('/') + settings.aiRequestPath

            val request = Request.Builder().url(url).post(body).build()

            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    trySend(AiStreamEvent.Error(e.message ?: "Network error"))
                    close()
                }
                override fun onResponse(call: Call, response: Response) {
                    if (!response.isSuccessful) {
                        trySend(AiStreamEvent.Error("HTTP ${response.code}: ${response.message}"))
                        close()
                        return
                    }
                    response.body?.source()?.use { source ->
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (line.isBlank()) continue
                            runCatching {
                                val obj = JSONObject(line)
                                val text = obj.optJSONObject("message")?.optString("content", "") ?: ""
                                if (text.isNotEmpty()) trySend(AiStreamEvent.Token(text))
                                if (obj.optBoolean("done", false)) trySend(AiStreamEvent.Done)
                            }
                        }
                    }
                    close()
                }
            })
            awaitClose {}
        }

    private fun streamCustom(history: List<ChatMessage>, fileContext: String?, fileName: String? = null): Flow<AiStreamEvent> =
        callbackFlow {
            val systemMsg = fileContext?.takeIf { it.isNotBlank() }
                ?.let { "File context:\n```\n$it\n```" } ?: ""
            val userPrompt = history.lastOrNull { it.role == "user" }?.content ?: ""
            var template = settings.aiCustomBodyTemplate
            template = template.replace("{{MODEL}}", settings.aiModel)
            template = template.replace("{{SYSTEM}}", systemMsg)
            template = template.replace("{{PROMPT}}", userPrompt)

            val body = template.toRequestBody("application/json".toMediaType())
            val url = settings.aiBaseUrl.trimEnd('/') + settings.aiRequestPath

            val reqBuilder = Request.Builder().url(url).post(body)
            if (apiKey.isNotBlank()) reqBuilder.addHeader("Authorization", "Bearer $apiKey")
            val request = reqBuilder.build()

            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    trySend(AiStreamEvent.Error(e.message ?: "Network error"))
                    close()
                }
                override fun onResponse(call: Call, response: Response) {
                    if (!response.isSuccessful) {
                        trySend(AiStreamEvent.Error("HTTP ${response.code}: ${response.message}"))
                        close()
                        return
                    }
                    val text = runCatching {
                        val json = JSONObject(response.body?.string() ?: "{}")
                        val path = settings.aiCustomResponsePath.split('.')
                        var node: Any = json
                        for (key in path) {
                            node = when (node) {
                                is JSONObject -> node.get(key)
                                is JSONArray -> node.get(key.toInt())
                                else -> ""
                            }
                        }
                        node.toString()
                    }.getOrElse { "Could not parse response: ${it.message}" }
                    trySend(AiStreamEvent.Token(text))
                    trySend(AiStreamEvent.Done)
                    close()
                }
            })
            awaitClose {}
        }

    private fun buildOpenAiMessages(history: List<ChatMessage>, fileContext: String?, fileName: String? = null): JSONArray {
        val arr = JSONArray()
        if (!fileContext.isNullOrBlank()) {
            val fileLabel = if (!fileName.isNullOrBlank()) "file `$fileName`" else "open file"
            val promptText = "You are PocketIDE AI, an expert programming assistant with DIRECT WRITE PERMISSIONS to the user's active code editor window.\n" +
                "The user currently has $fileLabel open in the editor with this code:\n\n" +
                "```\n" + fileContext + "\n```\n\n" +
                "CRITICAL INSTRUCTIONS FOR DIRECT CODE PUSH:\n" +
                "1. You have direct authorization to push code into the editor window.\n" +
                "2. When writing, modifying, fixing, or generating code, output the code inside a standard markdown code block (```<lang> ... ```).\n" +
                "3. The code block contents will be automatically extracted and pushed directly into the user's editor window without any of your conversational chat text.\n" +
                "4. Do NOT put chat, explanations, or notes inside the code block. Put all explanations outside the code block. The code block must contain ONLY valid, runnable code for $fileLabel."
            arr.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", promptText)
            )
        }
        history.forEach { msg ->
            arr.put(JSONObject().put("role", msg.role).put("content", msg.content))
        }
        return arr
    }
}
