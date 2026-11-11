package com.pocketide.app.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketide.app.data.ai.AiRepository
import com.pocketide.app.data.ai.AiStreamEvent
import com.pocketide.app.data.ai.ChatMessage
import kotlinx.coroutines.launch

class AiViewModel(private val repo: AiRepository) : ViewModel() {

    var messages by mutableStateOf(listOf<ChatMessage>())
        private set
    var streamingResponse by mutableStateOf("")
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Text of the currently open file for context injection (truncated to ~8k chars). */
    var fileContext by mutableStateOf<String?>(null)
    var activeFileName by mutableStateOf<String?>(null)

    val apiKey: String get() = repo.apiKey

    var autoPushToEditor by mutableStateOf(true)
    var lastPushedCode by mutableStateOf<String?>(null)
        private set

    var onAutoPushCode: ((String) -> Unit)? = null

    companion object {
        fun extractCodeBlock(text: String): String? {
            // Match standard markdown code blocks: ```lang\n ... \n```
            val codeBlockRegex = Regex("```(?:[a-zA-Z0-9_+-]+)?[\\s\\r\\n]*([\\s\\S]*?)```")
            val matches = codeBlockRegex.findAll(text)
                .map { match ->
                    val block = match.groupValues[1].trim()
                    val firstLine = block.substringBefore('\n', "").trim()
                    if (firstLine.isNotEmpty() && firstLine.all { it.isLetterOrDigit() || it == '+' || it == '#' || it == '-' } && firstLine.length <= 15) {
                        block.substringAfter('\n').trim()
                    } else {
                        block
                    }
                }
                .filter { it.isNotBlank() }
                .toList()

            if (matches.isNotEmpty()) {
                // Return the main code block (the largest code block in the response)
                return matches.maxByOrNull { it.length }
            }

            // Strictly return null if no code block exists to prevent pushing chat messages into the file
            return null
        }
    }

    fun setApiKey(key: String) = repo.setApiKey(key)

    fun clearHistory() { messages = emptyList(); streamingResponse = ""; lastPushedCode = null }

    fun send(prompt: String) {
        if (prompt.isBlank() || isLoading) return
        error = null
        val userMsg = ChatMessage("user", prompt)
        messages = messages + userMsg
        val contextSnapshot = fileContext?.take(8000)
        val fileNameSnapshot = activeFileName

        isLoading = true
        streamingResponse = ""
        viewModelScope.launch {
            repo.chat(messages, contextSnapshot, fileNameSnapshot).collect { event ->
                when (event) {
                    is AiStreamEvent.Token -> streamingResponse += event.text
                    is AiStreamEvent.Error -> {
                        error = event.message
                        isLoading = false
                    }
                    is AiStreamEvent.Done -> {
                        if (streamingResponse.isNotEmpty()) {
                            val completed = streamingResponse
                            messages = messages + ChatMessage("assistant", completed)
                            if (autoPushToEditor) {
                                val code = extractCodeBlock(completed)
                                if (!code.isNullOrBlank()) {
                                    lastPushedCode = code
                                    onAutoPushCode?.invoke(code)
                                }
                            }
                        }
                        streamingResponse = ""
                        isLoading = false
                    }
                }
            }
        }
    }
}
