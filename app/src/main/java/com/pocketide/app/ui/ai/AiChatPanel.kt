package com.pocketide.app.ui.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketide.app.data.ai.ChatMessage
import com.pocketide.app.viewmodel.AiViewModel

@Composable
fun AiChatPanel(
    viewModel: AiViewModel,
    onPushToEditor: (String) -> Unit,
    onInsertAtCursor: (String) -> Unit,
    onOpenEditor: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val messages = viewModel.messages
    val streaming = viewModel.streamingResponse
    val isLoading = viewModel.isLoading
    val error = viewModel.error
    var prompt by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, streaming) {
        val count = messages.size + (if (streaming.isNotEmpty()) 1 else 0)
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Column(modifier.background(MaterialTheme.colorScheme.background)) {
        // Chat header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.SmartToy, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("AI Assistant", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Surface(
                color = Color(0xFF1B5E20),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.padding(end = 4.dp)
            ) {
                Text(
                    "Free Tier",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 4.dp)
            ) {
                Text(
                    "Auto-Push",
                    fontSize = 11.sp,
                    color = if (viewModel.autoPushToEditor) Color(0xFF81C784) else Color.Gray,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(2.dp))
                Switch(
                    checked = viewModel.autoPushToEditor,
                    onCheckedChange = { viewModel.autoPushToEditor = it },
                    modifier = Modifier.scale(0.7f)
                )
            }
            IconButton(onClick = { viewModel.clearHistory() }) {
                Icon(Icons.Default.DeleteSweep, "Clear history")
            }
        }
        HorizontalDivider()

        // Context banner showing active editor file
        if (!viewModel.activeFileName.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF252526))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Code,
                    contentDescription = null,
                    tint = Color(0xFF4CAF50),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                val lineCount = viewModel.fileContext?.lines()?.size ?: 0
                Text(
                    "Editor Context: ${viewModel.activeFileName} ($lineCount lines)",
                    color = Color(0xFFB0BEC5),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onOpenEditor,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("Editor →", fontSize = 11.sp, color = Color(0xFF81C784))
                }
            }
            HorizontalDivider(color = Color(0xFF333333))
        }

        if (viewModel.lastPushedCode != null && !viewModel.activeFileName.isNullOrBlank()) {
            Surface(
                color = Color(0xFF1B3B1E),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        null,
                        tint = Color(0xFF81C784),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Code directly pushed to ${viewModel.activeFileName}!",
                        color = Color(0xFFA5D6A7),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = onOpenEditor,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text("View in Editor →", fontSize = 11.sp, color = Color.White)
                    }
                }
            }
        }

        // Messages
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            if (messages.isEmpty() && streaming.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.SmartToy, null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                modifier = Modifier.size(48.dp))
                            Spacer(Modifier.height(12.dp))
                            Text("Ask anything about your code", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (!viewModel.activeFileName.isNullOrBlank())
                                    "The AI has direct access to ${viewModel.activeFileName}"
                                else
                                    "Open files are automatically fed as context to the AI",
                                color = MaterialTheme.colorScheme.onSurface.copy(0.6f),
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = Color(0xFF1B3B1E),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Bolt, null, tint = Color(0xFF81C784), modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Preloaded Free Tier AI Ready", color = Color(0xFFA5D6A7), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
            items(messages) { msg ->
                ChatBubble(
                    message = msg,
                    onPush = onPushToEditor,
                    onInsert = onInsertAtCursor
                )
            }
            if (streaming.isNotEmpty()) {
                item {
                    ChatBubble(
                        message = ChatMessage("assistant", streaming),
                        onPush = onPushToEditor,
                        onInsert = onInsertAtCursor,
                        isStreaming = true
                    )
                }
            }
            if (isLoading && streaming.isEmpty()) {
                item {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Thinking…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                    }
                }
            }
        }

        error?.let { err ->
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text(err, fontSize = 13.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }

        HorizontalDivider()

        // Input
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (!viewModel.activeFileName.isNullOrBlank())
                            "Ask AI about ${viewModel.activeFileName}…"
                        else
                            "Ask a question…"
                    )
                },
                maxLines = 5,
                shape = RoundedCornerShape(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = { viewModel.send(prompt); prompt = "" },
                enabled = prompt.isNotBlank() && !isLoading
            ) {
                Icon(Icons.Default.Send, "Send")
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessage,
    onPush: (String) -> Unit,
    onInsert: (String) -> Unit,
    isStreaming: Boolean = false
) {
    val context = LocalContext.current
    val isUser = message.role == "user"
    val bgColor = if (isUser)
        MaterialTheme.colorScheme.primaryContainer
    else
        MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (isUser)
        MaterialTheme.colorScheme.onPrimaryContainer
    else
        MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = if (isUser) 16.dp else 4.dp,
                topEnd = if (isUser) 4.dp else 16.dp,
                bottomStart = 16.dp,
                bottomEnd = 16.dp
            ),
            color = bgColor,
            modifier = Modifier.widthIn(max = 340.dp)
        ) {
            Column(Modifier.padding(12.dp)) {
                SelectionContainer {
                    val codeBlockRegex = Regex("```[\\s\\S]*?```")
                    val parts = codeBlockRegex.split(message.content)
                    val codeBlocks = codeBlockRegex.findAll(message.content).map { it.value }.toList()
                    parts.forEachIndexed { i, part ->
                        if (part.isNotBlank()) {
                            Text(part.trim(), color = textColor, fontSize = 14.sp)
                        }
                        codeBlocks.getOrNull(i)?.let { block ->
                            val rawCode = block.trimStart('`').trimEnd('`').trim()
                            val firstLine = rawCode.substringBefore('\n', "").trim()
                            val isLangTag = firstLine.isNotEmpty() && firstLine.all { it.isLetterOrDigit() || it == '+' || it == '#' || it == '-' } && firstLine.length <= 15
                            val lang = if (isLangTag) firstLine else ""
                            val code = (if (isLangTag) rawCode.substringAfter('\n') else rawCode).trim()
                            Surface(
                                color = Color(0xFF1E1E1E),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                            ) {
                                Column(Modifier.padding(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (lang.isNotEmpty()) {
                                            Text(
                                                lang.uppercase(),
                                                color = Color(0xFF81C784),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace
                                            )
                                        } else {
                                            Spacer(Modifier.width(1.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Code", code))
                                                Toast.makeText(context, "Copied code", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.ContentCopy,
                                                contentDescription = "Copy code",
                                                tint = Color.LightGray,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        code,
                                        color = Color(0xFFD4D4D4),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 16.sp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { onInsert(code) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Icon(Icons.Default.Add, null, modifier = Modifier.size(13.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Insert at Cursor", fontSize = 11.sp)
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Button(
                                            onClick = { onPush(code) },
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Icon(Icons.Default.Upload, null, modifier = Modifier.size(13.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("⚡ Overwrite File", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (isStreaming) {
                    Text("▍", color = textColor, fontSize = 14.sp)
                }
            }
        }
    }
}

