package com.pocketide.app.data.ai

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CustomAiEndpointTest {
    @Test
    fun fullEndpointIsPreservedWhenRequestPathIsRoot() {
        assertEquals(
            "https://example.com/v1/chat/completions",
            CustomAiEndpoint.buildUrl("https://example.com/v1/chat/completions", "/")
        )
    }

    @Test
    fun requestPathJoinsBaseUrlWithoutDuplicatingSlashes() {
        assertEquals(
            "https://example.com/v1/chat/completions",
            CustomAiEndpoint.buildUrl("https://example.com/v1/", "/chat/completions")
        )
    }

    @Test
    fun defaultBodyUsesModelAndMessages() {
        val messages = JSONArray()
            .put(JSONObject().put("role", "user").put("content", "hello"))

        val body = JSONObject(
            CustomAiEndpoint.renderBody("", "model-x", "", "hello", messages)
        )

        assertEquals("model-x", body.getString("model"))
        assertEquals("hello", body.getJSONArray("messages").getJSONObject(0).getString("content"))
        assertEquals(false, body.getBoolean("stream"))
    }

    @Test
    fun templateEscapesUserTextAndExtractsNestedResponse() {
        val prompt = "line one\n\"quoted\"\\"
        val body = JSONObject(
            CustomAiEndpoint.renderBody(
                """{"prompt":"{{PROMPT}}","model":"{{MODEL}}"}""",
                "model-x",
                "",
                prompt,
                JSONArray()
            )
        )
        val response = CustomAiEndpoint.extractResponse(
            """{"choices":[{"message":{"content":"ok"}}]}""",
            CustomAiEndpoint.DEFAULT_RESPONSE_PATH
        )

        assertEquals(prompt, body.getString("prompt"))
        assertEquals("ok", response)
    }

    @Test
    fun invalidEndpointIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            CustomAiEndpoint.buildUrl("not a URL", "/v1/chat/completions")
        }
    }
}
