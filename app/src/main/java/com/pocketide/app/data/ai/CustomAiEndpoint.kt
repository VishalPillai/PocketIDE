package com.pocketide.app.data.ai

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal object CustomAiEndpoint {
    const val DEFAULT_RESPONSE_PATH = "choices.0.message.content"
    private const val DEFAULT_BODY_TEMPLATE =
        """{"model":"{{MODEL}}","messages":{{MESSAGES}},"stream":false}"""

    fun buildUrl(baseUrl: String, requestPath: String): String {
        val base = baseUrl.trim().trimEnd('/')
        require(base.isNotEmpty()) { "Enter a custom endpoint URL." }

        val path = requestPath.trim()
        val combined = when {
            path.isEmpty() || path == "/" -> base
            path.startsWith("?") -> "$base$path"
            else -> "$base/${path.trimStart('/')}"
        }
        return combined.toHttpUrlOrNull()?.toString()
            ?: throw IllegalArgumentException("Enter a valid HTTP or HTTPS custom endpoint URL.")
    }

    @Throws(JSONException::class)
    fun renderBody(
        template: String,
        model: String,
        system: String,
        prompt: String,
        messages: JSONArray
    ): String {
        val bodyTemplate = template.ifBlank { DEFAULT_BODY_TEMPLATE }
        val rendered = bodyTemplate
            .replace("{{MESSAGES}}", messages.toString())
            .replace("{{MODEL}}", jsonStringContents(model))
            .replace("{{SYSTEM}}", jsonStringContents(system))
            .replace("{{PROMPT}}", jsonStringContents(prompt))
        JSONTokener(rendered).nextValue()
        return rendered
    }

    @Throws(JSONException::class)
    fun extractResponse(json: String, responsePath: String): String {
        val path = responsePath.trim()
        require(path.isNotEmpty()) { "Enter the response field path for this custom endpoint." }

        var node: Any = JSONTokener(json).nextValue()
        for (segment in path.split('.')) {
            node = when (node) {
                is JSONObject -> node.opt(segment)
                    ?: throw IllegalArgumentException("Response field '$segment' was not found.")
                is JSONArray -> {
                    val index = segment.toIntOrNull()
                        ?: throw IllegalArgumentException("Expected an array index in response path, got '$segment'.")
                    node.opt(index)
                        ?: throw IllegalArgumentException("Response array index $index was not found.")
                }
                else -> throw IllegalArgumentException("Response path '$path' does not match the endpoint response.")
            }
            require(node != JSONObject.NULL) { "Response path '$path' resolved to null." }
        }
        return node.toString()
    }

    private fun jsonStringContents(value: String): String {
        val quoted = JSONObject.quote(value)
        return quoted.substring(1, quoted.length - 1)
    }
}
