package com.pocketide.app.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketide.app.viewmodel.AiViewModel
import com.pocketide.app.viewmodel.SettingsViewModel

private val PROVIDER_PRESETS = listOf(
    "free" to "Free AI (Preloaded)",
    "github" to "GitHub Copilot (GitHub Models)",
    "gemini" to "Google Gemini (Free Tier)",
    "groq" to "Groq (Free Tier)",
    "openrouter" to "OpenRouter (Free Models)",
    "openai" to "OpenAI",
    "anthropic" to "Anthropic",
    "ollama" to "Ollama (Local)",
    "custom" to "Custom"
)

private val THEME_PRESETS = listOf(
    "darcula" to "VS Code Dark (Darcula)",
    "github" to "VS Code Light (GitHub)",
    "vs2019" to "Visual Studio 2019 Dark",
    "eclipse" to "Eclipse Light",
    "notepadxx" to "Notepad++ Classic"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settingsVm: SettingsViewModel,
    aiVm: AiViewModel,
    hasGithubBuildToken: Boolean,
    onSaveGithubBuildToken: (String) -> Unit,
    onClearGithubBuildToken: () -> Unit,
    onRevokeFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val darkTheme by settingsVm.darkThemeState
    val themePreset by settingsVm.themePresetState
    val sidebarPosition by settingsVm.sidebarPositionState
    val symbolBarMode by settingsVm.symbolBarModeState
    val showStatusBar by settingsVm.showStatusBarState
    val showLineNumbers by settingsVm.showLineNumbersState
    val fontSize by settingsVm.fontSizeState
    val softWrap by settingsVm.softWrapState
    val tabWidth by settingsVm.tabWidthState
    val aiBaseUrl by settingsVm.aiBaseUrlState
    val aiRequestPath by settingsVm.aiRequestPathState
    val aiModel by settingsVm.aiModelState
    val aiProviderPreset by settingsVm.aiProviderPresetState
    val aiCustomBodyTemplate by settingsVm.aiCustomBodyTemplateState
    val aiCustomResponsePath by settingsVm.aiCustomResponsePathState
    val cloudApkBuildsEnabled by settingsVm.cloudApkBuildsEnabledState
    val githubBuildRepository by settingsVm.githubBuildRepositoryState
    val githubBuildBranch by settingsVm.githubBuildBranchState

    var apiKeyInput by remember { mutableStateOf(aiVm.apiKey) }
    var githubBuildTokenInput by remember { mutableStateOf("") }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var apiKeySaved by remember { mutableStateOf(false) }
    var githubBuildTokenVisible by remember { mutableStateOf(false) }
    var githubBuildTokenSaved by remember { mutableStateOf(false) }
    var presetExpanded by remember { mutableStateOf(false) }
    var themeExpanded by remember { mutableStateOf(false) }

    LazyColumn(
        modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(vertical = 16.dp)
    ) {
        item { Text("Theme & Appearance", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp)) }

        item {
            val currentThemeLabel = THEME_PRESETS.firstOrNull { it.first == themePreset }?.second ?: themePreset
            ExposedDropdownMenuBox(expanded = themeExpanded, onExpandedChange = { themeExpanded = !themeExpanded }) {
                OutlinedTextField(
                    value = currentThemeLabel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Color Theme") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(themeExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )
                ExposedDropdownMenu(expanded = themeExpanded, onDismissRequest = { themeExpanded = false }) {
                    THEME_PRESETS.forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = { settingsVm.setThemePreset(key); themeExpanded = false }
                        )
                    }
                }
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Layout & Interface", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp))
        }

        item {
            SettingRow("Sidebar position") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = sidebarPosition == "left",
                        onClick = { settingsVm.setSidebarPosition("left") },
                        label = { Text("Left") }
                    )
                    FilterChip(
                        selected = sidebarPosition == "right",
                        onClick = { settingsVm.setSidebarPosition("right") },
                        label = { Text("Right") }
                    )
                }
            }
        }

        item {
            SettingRow("Status bar") {
                Switch(checked = showStatusBar, onCheckedChange = { settingsVm.setShowStatusBar(it) })
            }
        }

        item {
            SettingRow("Line numbers") {
                Switch(checked = showLineNumbers, onCheckedChange = { settingsVm.setShowLineNumbers(it) })
            }
        }

        item {
            SettingRow("Symbol bar") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = symbolBarMode == "keyboard",
                        onClick = { settingsVm.setSymbolBarMode("keyboard") },
                        label = { Text("When typing", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = symbolBarMode == "always",
                        onClick = { settingsVm.setSymbolBarMode("always") },
                        label = { Text("Always", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = symbolBarMode == "hidden",
                        onClick = { settingsVm.setSymbolBarMode("hidden") },
                        label = { Text("Off", fontSize = 11.sp) }
                    )
                }
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Editor", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp))
        }

        item {
            Column {
                Text("Font size: ${fontSize.toInt()}sp")
                Slider(
                    value = fontSize,
                    onValueChange = { settingsVm.setFontSize(it) },
                    valueRange = 10f..28f,
                    steps = 17
                )
            }
        }

        item {
            SettingRow("Soft wrap") {
                Switch(checked = softWrap, onCheckedChange = { settingsVm.setSoftWrap(it) })
            }
        }

        item {
            Column {
                Text("Tab width: $tabWidth spaces")
                Slider(
                    value = tabWidth.toFloat(),
                    onValueChange = { settingsVm.setTabWidth(it.toInt()) },
                    valueRange = 2f..8f,
                    steps = 5
                )
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("AI Provider", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp))
        }

        item {
            val presetLabel = PROVIDER_PRESETS.firstOrNull { it.first == aiProviderPreset }?.second
                ?: aiProviderPreset.replaceFirstChar { it.uppercase() }
            ExposedDropdownMenuBox(expanded = presetExpanded, onExpandedChange = { presetExpanded = !presetExpanded }) {
                OutlinedTextField(
                    value = presetLabel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Provider preset") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(presetExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = presetExpanded, onDismissRequest = { presetExpanded = false }) {
                    PROVIDER_PRESETS.forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = { settingsVm.setAiProviderPreset(key); presetExpanded = false }
                        )
                    }
                }
            }
        }

        if (aiProviderPreset == "free") {
            item {
                Surface(
                    color = Color(0xFF1B3B1E),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF81C784), modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Preloaded Free AI is active. No API key or account required.",
                            color = Color(0xFFA5D6A7),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else if (aiProviderPreset == "github") {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "GitHub Copilot Models: Uses GitHub Models API (gpt-4o-mini). Enter your GitHub Personal Access Token (PAT) below as API Key. Free for all GitHub users.",
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else if (aiProviderPreset == "gemini") {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Free tier API key available from Google AI Studio (aistudio.google.com)",
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else if (aiProviderPreset == "groq") {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Ultra-fast free tier API key available from Groq (console.groq.com)",
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else if (aiProviderPreset == "openrouter") {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Free models (Llama 3.2, Gemini Flash Lite) available with key from openrouter.ai",
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = aiBaseUrl,
                onValueChange = { settingsVm.setAiBaseUrl(it) },
                label = { Text(if (aiProviderPreset == "custom") "Base URL or full endpoint URL" else "Base URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            OutlinedTextField(
                value = aiRequestPath,
                onValueChange = { settingsVm.setAiRequestPath(it) },
                label = { Text("Request path") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            OutlinedTextField(
                value = aiModel,
                onValueChange = { settingsVm.setAiModel(it) },
                label = { Text("Model name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it; apiKeySaved = false },
                label = { Text("API Key (encrypted on-device)") },
                singleLine = true,
                visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                        Icon(if (apiKeyVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { aiVm.setApiKey(apiKeyInput); apiKeySaved = true }) {
                    Icon(Icons.Default.Save, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save key")
                }
                if (apiKeySaved) {
                    Text(
                        "✓ Saved",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
            }
        }

        if (aiProviderPreset == "custom") {
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Custom provider", style = MaterialTheme.typography.labelLarge)
            }
            item {
                OutlinedTextField(
                    value = aiCustomBodyTemplate,
                    onValueChange = { settingsVm.setAiCustomBodyTemplate(it) },
                    label = { Text("Request body template (JSON)") },
                    placeholder = { Text("{\"model\":\"{{MODEL}}\",\"messages\":{{MESSAGES}},\"stream\":false}") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Leave the body blank for an OpenAI-compatible request. In a custom template, quote {{MODEL}}, {{SYSTEM}}, and {{PROMPT}} as JSON strings; {{MESSAGES}} inserts the full messages array.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            item {
                OutlinedTextField(
                    value = aiCustomResponsePath,
                    onValueChange = { settingsVm.setAiCustomResponsePath(it) },
                    label = { Text("Response text path (dot-notation)") },
                    placeholder = { Text("choices.0.message.content") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Cloud APK Builds", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp))
        }

        item {
            SettingRow("Enable cloud APK builds") {
                Switch(
                    checked = cloudApkBuildsEnabled,
                    onCheckedChange = { settingsVm.setCloudApkBuildsEnabled(it) }
                )
            }
        }

        item {
            Text(
                "Off by default. Builds run on GitHub Actions, so no Android SDK is downloaded to this device. When you build, Pocket IDE uploads a filtered workspace snapshot, publishes the APK as a new GitHub Release, and downloads a copy for you. This uses mobile data and GitHub Actions minutes; turn this off or remove the saved token to opt out.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        if (cloudApkBuildsEnabled) {
            item {
                OutlinedTextField(
                    value = githubBuildRepository,
                    onValueChange = { settingsVm.setGithubBuildRepository(it) },
                    label = { Text("GitHub repository (owner/repo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                OutlinedTextField(
                    value = githubBuildBranch,
                    onValueChange = { settingsVm.setGithubBuildBranch(it) },
                    label = { Text("Base branch") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                OutlinedTextField(
                    value = githubBuildTokenInput,
                    onValueChange = { githubBuildTokenInput = it; githubBuildTokenSaved = false },
                    label = { Text(if (hasGithubBuildToken) "GitHub token (saved encrypted)" else "GitHub fine-grained token") },
                    singleLine = true,
                    visualTransformation = if (githubBuildTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { githubBuildTokenVisible = !githubBuildTokenVisible }) {
                            Icon(if (githubBuildTokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Grant Actions: read/write and Contents: read/write for this repository only. The default branch must contain .github/workflows/build-apk.yml. The token stays on this device and is never included in the uploaded source archive.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (githubBuildTokenInput.isNotBlank()) {
                                onSaveGithubBuildToken(githubBuildTokenInput.trim())
                                githubBuildTokenInput = ""
                                githubBuildTokenSaved = true
                            }
                        },
                        enabled = githubBuildTokenInput.isNotBlank()
                    ) {
                        Icon(Icons.Default.Save, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save token")
                    }
                    if (hasGithubBuildToken) {
                        TextButton(onClick = {
                            onClearGithubBuildToken()
                            githubBuildTokenSaved = false
                        }) {
                            Text("Remove saved token")
                        }
                    }
                    if (githubBuildTokenSaved) {
                        Text(
                            "Saved",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                }
            }
        }

        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Data Controls", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp))
        }

        item {
            OutlinedButton(onClick = { aiVm.clearHistory() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.DeleteSweep, null)
                Spacer(Modifier.width(8.dp))
                Text("Clear chat history")
            }
        }

        item {
            OutlinedButton(onClick = onRevokeFolder, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.FolderOff, null)
                Spacer(Modifier.width(8.dp))
                Text("Revoke folder access")
            }
        }
    }
}

@Composable
private fun SettingRow(label: String, content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        content()
    }
}
