package com.pocketide.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pocketide.app.viewmodel.EditorTab
import com.pocketide.app.viewmodel.EditorViewModel
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import org.eclipse.tm4e.core.registry.IThemeSource

private val LANGUAGE_GRAMMAR = mapOf(
    "js" to "javascript", "ts" to "typescript", "tsx" to "typescriptreact", "jsx" to "javascriptreact",
    "kt" to "kotlin", "kts" to "kotlin", "java" to "java",
    "py" to "python", "rb" to "ruby", "go" to "go",
    "rs" to "rust", "cpp" to "cpp", "cc" to "cpp", "cxx" to "cpp", "c" to "c", "cs" to "csharp",
    "swift" to "swift", "php" to "php", "dart" to "dart",
    "lua" to "lua", "r" to "r", "scala" to "scala",
    "groovy" to "groovy", "pl" to "perl", "sh" to "shell",
    "bash" to "shell", "ps1" to "powershell",
    "html" to "html", "htm" to "html",
    "css" to "css", "scss" to "scss",
    "xml" to "xml", "json" to "json", "yaml" to "yaml",
    "yml" to "yaml", "toml" to "toml", "md" to "markdown",
    "sql" to "sql", "graphql" to "graphql", "gql" to "graphql",
    "dockerfile" to "dockerfile", "mk" to "makefile"
)

private var registryInitialized = false

fun ensureTextMateRegistry(resolver: AssetsFileResolver) {
    if (registryInitialized) return
    registryInitialized = true
    runCatching {
        FileProviderRegistry.getInstance().addFileProvider(resolver)
        GrammarRegistry.getInstance().loadGrammars("textmate/languages.json")
    }.onFailure {
        android.util.Log.w("PocketIDE", "Failed to load textmate grammars", it)
    }
    runCatching {
        val inputStream = FileProviderRegistry.getInstance().tryGetInputStream("textmate/darcula.json")
        if (inputStream != null) {
            val themeModel = ThemeModel(
                IThemeSource.fromInputStream(
                    inputStream,
                    "darcula.json",
                    null
                ),
                "darcula"
            )
            ThemeRegistry.getInstance().loadTheme(themeModel)
            ThemeRegistry.getInstance().setTheme("darcula")
        }
    }.onFailure {
        android.util.Log.w("PocketIDE", "Failed to load textmate theme", it)
    }
}

@Composable
fun SoraEditorView(
    tab: EditorTab,
    tabIndex: Int,
    fontSize: Float,
    softWrap: Boolean,
    viewModel: EditorViewModel,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            CodeEditor(ctx).apply {
                setTextSize(fontSize)
                isWordwrap = softWrap
                getComponent(EditorAutoCompletion::class.java).isEnabled = true
                ensureTextMateRegistry(AssetsFileResolver(ctx.assets))
                applyThemeScheme()
                var isSettingInitialText = true
                subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                    val isProgrammatic = (tag as? Boolean) == true
                    if (!isSettingInitialText && !isProgrammatic) {
                        viewModel.onTextChanged(tabIndex, text.toString())
                    }
                }
                subscribeEvent(SelectionChangeEvent::class.java) { e, _ ->
                    viewModel.onCursorChanged(tabIndex, e.left.line + 1, e.left.column + 1)
                }
                setText(tab.text)
                isSettingInitialText = false
                applyLanguageForFile(tab.name)
            }
        },
        update = { editor ->
            val sd = editor.context.resources.displayMetrics.scaledDensity
            if (kotlin.math.abs(editor.textSizePx - fontSize * sd) > 0.5f) {
                editor.setTextSize(fontSize)
            }
            if (editor.isWordwrap != softWrap) editor.isWordwrap = softWrap
            if (editor.text.toString() != tab.text) {
                editor.tag = true
                editor.setText(tab.text)
                editor.tag = false
            }
        },
        modifier = modifier
    )
}

private fun CodeEditor.applyThemeScheme() {
    runCatching {
        colorScheme = TextMateColorScheme.create(ThemeRegistry.getInstance())
    }
}

private fun CodeEditor.applyLanguageForFile(fileName: String) {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val langName = LANGUAGE_GRAMMAR[ext]
    if (langName != null) {
        runCatching {
            setEditorLanguage(TextMateLanguage.create(langName, true))
        }.onFailure { setEditorLanguage(EmptyLanguage()) }
    } else {
        setEditorLanguage(EmptyLanguage())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    fontSize: Float,
    softWrap: Boolean,
    onOpenExplorer: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenSettings: () -> Unit,
    onRun: () -> Unit = {},
    onAiPromptPush: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tabs = viewModel.tabs
    val activeIndex = viewModel.activeIndex
    val activeTab = viewModel.activeTab
    var showFindReplace by remember { mutableStateOf(false) }
    var showAiPromptDialog by remember { mutableStateOf(false) }

    Column(modifier.background(Color(0xFF1E1E1E))) {
        if (tabs.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(Color(0xFF252526))
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { i, tab ->
                    EditorTabItem(
                        name = tab.name,
                        dirty = tab.dirty,
                        selected = i == activeIndex,
                        onClick = { viewModel.selectTab(i) },
                        onClose = { viewModel.closeTab(i) }
                    )
                }
            }
        }

        if (activeTab != null) {
            Box(Modifier.weight(1f)) {
                key(activeTab.uri) {
                    SoraEditorView(
                        tab = activeTab,
                        tabIndex = activeIndex,
                        fontSize = fontSize,
                        softWrap = softWrap,
                        viewModel = viewModel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else {
            Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.Code, null,
                        tint = Color(0xFF555555),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("No file open", color = Color(0xFF555555), fontSize = 16.sp)
                    Text("Open a file from the Explorer", color = Color(0xFF444444), fontSize = 13.sp)
                }
            }
        }

        EditorStatusBar(
            tab = activeTab,
            onRun = onRun,
            onOpenAi = { showAiPromptDialog = true },
            onFindReplace = { showFindReplace = true }
        )
    }

    if (showFindReplace && activeTab != null) {
        FindReplaceDialog(
            initialText = activeTab.text,
            onDismiss = { showFindReplace = false }
        )
    }

    if (showAiPromptDialog && activeTab != null) {
        var promptText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAiPromptDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SmartToy, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("AI Direct Code Overwrite", fontSize = 16.sp)
                }
            },
            text = {
                Column {
                    Text(
                        "Tell AI how to overwrite/update ${activeTab.name}. Only the clean code will be written into this file:",
                        fontSize = 12.sp,
                        color = Color.LightGray
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        placeholder = { Text("e.g. Add comments & docstrings, fix bugs, optimize...") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SuggestionChip(
                            onClick = { promptText = "Add comments and docstrings" },
                            label = { Text("Add comments", fontSize = 11.sp) }
                        )
                        SuggestionChip(
                            onClick = { promptText = "Optimize this code" },
                            label = { Text("Optimize", fontSize = 11.sp) }
                        )
                        SuggestionChip(
                            onClick = { promptText = "Fix bugs and errors" },
                            label = { Text("Fix bugs", fontSize = 11.sp) }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (promptText.isNotBlank()) {
                            onAiPromptPush("${promptText.trim()}\nOutput ONLY the complete updated code inside a markdown code block to overwrite ${activeTab.name} without any chat text or explanations.")
                            showAiPromptDialog = false
                        }
                    },
                    enabled = promptText.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                ) {
                    Icon(Icons.Default.Upload, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("⚡ Overwrite File")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showAiPromptDialog = false
                        onOpenAi()
                    }) {
                        Text("Chat →")
                    }
                    TextButton(onClick = { showAiPromptDialog = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
private fun EditorTabItem(
    name: String,
    dirty: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    val bg = if (selected) Color(0xFF1E1E1E) else Color(0xFF2D2D2D)
    val fg = if (selected) Color.White else Color(0xFF9D9D9D)
    Row(
        Modifier
            .background(bg)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dirty) {
            Box(
                Modifier
                    .size(6.dp)
                    .background(Color(0xFFE8C46B), shape = androidx.compose.foundation.shape.CircleShape)
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(name, color = fg, fontSize = 12.sp, modifier = Modifier.padding(vertical = 10.dp))
        Spacer(Modifier.width(6.dp))
        IconButton(onClick = onClose, modifier = Modifier.size(20.dp)) {
            Icon(
                Icons.Default.Close, "Close tab",
                tint = Color(0xFF9D9D9D),
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

@Composable
private fun EditorStatusBar(
    tab: EditorTab?,
    onRun: () -> Unit,
    onOpenAi: () -> Unit,
    onFindReplace: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(Color(0xFF007ACC))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (tab != null) {
                IconButton(onClick = onRun, modifier = Modifier.size(22.dp)) {
                    Icon(
                        Icons.Default.PlayArrow, "Run",
                        tint = Color(0xFFC8E6C9),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(2.dp))
                IconButton(onClick = onOpenAi, modifier = Modifier.size(22.dp)) {
                    Icon(
                        Icons.Default.SmartToy, "AI Assistant",
                        tint = Color(0xFFA5D6A7),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            Text(tab?.name ?: "", color = Color.White, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        if (tab != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    "Ln ${tab.cursorLine}, Col ${tab.cursorCol}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.clickable(onClick = onFindReplace)
                )
                Text("UTF-8", color = Color.White, fontSize = 11.sp)
                Text(languageLabel(tab.name), color = Color.White, fontSize = 11.sp)
            }
        }
    }
}

private fun languageLabel(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "kt", "kts" -> "Kotlin"
        "java" -> "Java"
        "py" -> "Python"
        "js" -> "JavaScript"
        "ts" -> "TypeScript"
        "jsx" -> "JSX"
        "tsx" -> "TSX"
        "html", "htm" -> "HTML"
        "css" -> "CSS"
        "scss" -> "SCSS"
        "json" -> "JSON"
        "xml" -> "XML"
        "yaml", "yml" -> "YAML"
        "toml" -> "TOML"
        "md" -> "Markdown"
        "sh", "bash" -> "Shell"
        "ps1" -> "PowerShell"
        "cpp", "cc", "cxx" -> "C++"
        "c" -> "C"
        "cs" -> "C#"
        "go" -> "Go"
        "rs" -> "Rust"
        "rb" -> "Ruby"
        "php" -> "PHP"
        "swift" -> "Swift"
        "dart" -> "Dart"
        "sql" -> "SQL"
        "r" -> "R"
        "lua" -> "Lua"
        "scala" -> "Scala"
        "groovy" -> "Groovy"
        "pl" -> "Perl"
        "graphql", "gql" -> "GraphQL"
        "dockerfile" -> "Dockerfile"
        "mk" -> "Makefile"
        else -> ext.ifBlank { "Plain Text" }.replaceFirstChar { it.uppercase() }
    }
}

@Composable
private fun FindReplaceDialog(initialText: String, onDismiss: () -> Unit) {
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var matchCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(findText, useRegex) {
        matchCount = if (findText.isBlank()) 0
        else runCatching {
            if (useRegex) Regex(findText).findAll(initialText).count()
            else {
                var count = 0; var start = 0
                while (true) {
                    val idx = initialText.indexOf(findText, start)
                    if (idx < 0) break
                    count++; start = idx + findText.length
                }
                count
            }
        }.getOrDefault(0)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find & Replace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = findText,
                    onValueChange = { findText = it },
                    label = { Text("Find") },
                    trailingIcon = {
                        if (findText.isNotBlank())
                            Text("$matchCount", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = replaceText,
                    onValueChange = { replaceText = it },
                    label = { Text("Replace with") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useRegex, onCheckedChange = { useRegex = it })
                    Text("Regular expression", fontSize = 13.sp)
                }
            }
        },
        confirmButton = { Button(onDismiss) { Text("Replace All") } },
        dismissButton = { TextButton(onDismiss) { Text("Close") } }
    )
}
