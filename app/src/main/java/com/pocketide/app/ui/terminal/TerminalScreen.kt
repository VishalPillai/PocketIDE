package com.pocketide.app.ui.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketide.app.execution.ExecutionResult

@Composable
fun TerminalScreen(
    result: ExecutionResult,
    isRunning: Boolean,
    isWaitingForInput: Boolean = false,
    inputPrompt: String = "",
    onRerun: () -> Unit,
    onStop: () -> Unit = {},
    onSendInput: (String) -> Unit = {},
    onClear: () -> Unit = {},
    onOpenPreview: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var showInputDialog by remember { mutableStateOf(false) }
    var showSearchFilter by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()

    LaunchedEffect(isWaitingForInput) {
        if (isWaitingForInput) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    LaunchedEffect(result.output, result.error, isWaitingForInput) {
        if (result.output.isNotEmpty() || result.error.isNotEmpty()) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF141414))
    ) {
        // Terminal toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E1E1E))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Terminal,
                contentDescription = null,
                tint = Color(0xFF4CAF50),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                result.title.ifBlank { "Terminal" },
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )

            // Running or Waiting for input badge
            if (isRunning) {
                Surface(
                    color = if (isWaitingForInput) Color(0xFFF57F17) else Color(0xFF1B5E20),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(10.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (isWaitingForInput) "Input Needed" else "Running",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Stop button
                IconButton(
                    onClick = onStop,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Stop,
                        contentDescription = "Stop",
                        tint = Color(0xFFFF5252),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
            } else {
                // Duration badge
                if (result.durationMs > 0) {
                    Text(
                        "${result.durationMs}ms",
                        color = Color.Gray,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }

                // Exit code badge
                if (result.output.isNotBlank() || result.error.isNotBlank()) {
                    Surface(
                        color = if (result.exitCode == 0) Color(0xFF1B5E20) else Color(0xFFB71C1C),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Text(
                            "Exit: ${result.exitCode}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Rerun button
                IconButton(
                    onClick = onRerun,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Rerun",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
            }

            // Input option button (opens dialog for multi-line or pre-set stdin)
            IconButton(
                onClick = { showInputDialog = true },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.Keyboard,
                    contentDescription = "Take Input",
                    tint = if (isWaitingForInput) Color(0xFF4CAF50) else Color(0xFFCCCCCC),
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(4.dp))

            // Clear output button
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.ClearAll,
                    contentDescription = "Clear Terminal",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(4.dp))

            // Search / Filter output button
            IconButton(
                onClick = { showSearchFilter = !showSearchFilter },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = "Filter Output",
                    tint = if (showSearchFilter || searchQuery.isNotEmpty()) Color(0xFF4CAF50) else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(4.dp))

            // Copy button
            IconButton(
                onClick = {
                    val fullText = buildString {
                        if (result.output.isNotBlank()) append(result.output)
                        if (result.error.isNotBlank()) {
                            if (isNotEmpty()) appendLine()
                            append("STDERR:\n").append(result.error)
                        }
                    }
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Terminal Output", fullText))
                    Toast.makeText(context, "Output copied to clipboard", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = "Copy",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(4.dp))

            if (result.isHtmlPreview) {
                IconButton(
                    onClick = onOpenPreview,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Default.Palette,
                        contentDescription = "View Graphics",
                        tint = Color(0xFF81C784),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
            }

            // Close button
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        HorizontalDivider(color = Color(0xFF2D2D2D))

        // Search Filter Bar
        AnimatedVisibility(
            visible = showSearchFilter,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF252526))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, tint = Color.Gray, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter terminal lines...", fontSize = 12.sp, color = Color.Gray) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF4CAF50),
                        unfocusedBorderColor = Color(0xFF444444)
                    ),
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(6.dp)
                )
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, "Clear search", tint = Color.LightGray, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }

        if (showSearchFilter) {
            HorizontalDivider(color = Color(0xFF333333))
        }

        // Content area (ALWAYS displayed, never hidden behind a blocking spinner)
        SelectionContainer(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp)
            ) {
                if (result.isHtmlPreview) {
                    Surface(
                        color = Color(0xFF1B3B1E),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .clickable(onClick = onOpenPreview)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Palette, null, tint = Color(0xFF81C784), modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("🐢 Graphics / Canvas Ready", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("Tap here to view interactive canvas window", color = Color(0xFFA5D6A7), fontSize = 11.sp)
                            }
                            Icon(Icons.Default.ArrowForward, null, tint = Color(0xFF81C784), modifier = Modifier.size(18.dp))
                        }
                    }
                }

                val displayOutput = if (searchQuery.isBlank()) {
                    result.output
                } else {
                    result.output.lines().filter { it.contains(searchQuery, ignoreCase = true) }.joinToString("\n")
                }
                val displayError = if (searchQuery.isBlank()) {
                    result.error
                } else {
                    result.error.lines().filter { it.contains(searchQuery, ignoreCase = true) }.joinToString("\n")
                }

                if (displayOutput.isBlank() && displayError.isBlank()) {
                    if (isRunning) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                color = Color(0xFF4CAF50),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Running process...",
                                color = Color.Gray,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    } else {
                        Text(
                            "Program produced no output.",
                            color = Color.Gray,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                if (displayOutput.isNotBlank()) {
                    Text(
                        displayOutput,
                        color = Color(0xFFE0E0E0),
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 18.sp
                    )
                }

                if (displayError.isNotBlank()) {
                    if (displayOutput.isNotBlank()) Spacer(Modifier.height(12.dp))
                    Text(
                        "Errors / STDERR:",
                        color = Color(0xFFFF5252),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        displayError,
                        color = Color(0xFFFF8A80),
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Waiting for input banner
        AnimatedVisibility(
            visible = isWaitingForInput,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1B3B1E))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Keyboard,
                    contentDescription = null,
                    tint = Color(0xFF81C784),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (inputPrompt.isNotBlank()) "Program is waiting for input: $inputPrompt" else "Program is waiting for input...",
                    color = Color(0xFFA5D6A7),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        HorizontalDivider(color = if (isWaitingForInput) Color(0xFF4CAF50) else Color(0xFF2D2D2D))

        // Stdin input bar for interactive programs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E1E1E))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        if (isWaitingForInput) {
                            if (inputPrompt.isNotBlank()) "Enter input for: $inputPrompt" else "Enter input and press Send..."
                        } else {
                            "Send input to program (stdin)..."
                        },
                        fontSize = 12.sp,
                        color = if (isWaitingForInput) Color(0xFFA5D6A7) else Color.Gray
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (inputText.isNotEmpty()) {
                            onSendInput(inputText)
                            inputText = ""
                        }
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = if (isWaitingForInput) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = if (isWaitingForInput) Color(0xFF2E7D32) else Color(0xFF333333)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .focusRequester(focusRequester),
                shape = RoundedCornerShape(8.dp)
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = {
                    if (inputText.isNotEmpty()) {
                        onSendInput(inputText)
                        inputText = ""
                    }
                },
                enabled = inputText.isNotEmpty()
            ) {
                Icon(
                    Icons.Default.Send,
                    contentDescription = "Send",
                    tint = if (inputText.isNotEmpty()) Color(0xFF4CAF50) else Color.Gray
                )
            }
        }
    }

    if (showInputDialog) {
        var dialogInputText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showInputDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Keyboard, null, tint = Color(0xFF4CAF50))
                    Spacer(Modifier.width(8.dp))
                    Text("Terminal Input (stdin)", fontSize = 16.sp)
                }
            },
            text = {
                Column {
                    Text(
                        if (isRunning) "Send input to the running program. If you enter multiple lines, each line will be fed to input() calls in order."
                        else "Enter input (stdin) for the program to use when running:",
                        fontSize = 12.sp,
                        color = Color.LightGray
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = dialogInputText,
                        onValueChange = { dialogInputText = it },
                        placeholder = { Text("Enter input here...\n(Multiple lines supported)", fontSize = 12.sp, color = Color.Gray) },
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (dialogInputText.isNotEmpty()) {
                            onSendInput(dialogInputText)
                            showInputDialog = false
                        }
                    },
                    enabled = dialogInputText.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                ) {
                    Text(if (isRunning) "Send Input" else "Run with Input")
                }
            },
            dismissButton = {
                TextButton(onClick = { showInputDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

