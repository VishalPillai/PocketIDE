package com.pocketide.app.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
    themePreset: String = "darcula",
    viewModel: EditorViewModel,
    onEditorReady: (CodeEditor) -> Unit = {},
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            CodeEditor(ctx).apply {
                onEditorReady(this)
                setTextSize(fontSize)
                isWordwrap = softWrap
                props.autoCompletionOnComposing = true
                val completion = getComponent(EditorAutoCompletion::class.java).apply {
                    isEnabled = true
                }
                ensureTextMateRegistry(AssetsFileResolver(ctx.assets))
                applyThemeScheme(themePreset)
                var isSettingInitialText = true
                subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                    val isProgrammatic = (tag as? Boolean) == true
                    if (!isSettingInitialText && !isProgrammatic) {
                        viewModel.onTextChanged(tabIndex, text.toString())
                        post {
                            runCatching { completion.requireCompletion() }
                        }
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
            onEditorReady(editor)
            editor.applyThemeScheme(themePreset)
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

private fun CodeEditor.applyThemeScheme(themePreset: String = "darcula") {
    runCatching {
        when (themePreset) {
            "github", "light" -> colorScheme = io.github.rosemoe.sora.widget.schemes.SchemeGitHub()
            "eclipse" -> colorScheme = io.github.rosemoe.sora.widget.schemes.SchemeEclipse()
            "vs2019" -> colorScheme = io.github.rosemoe.sora.widget.schemes.SchemeVS2019()
            "notepadxx" -> colorScheme = io.github.rosemoe.sora.widget.schemes.SchemeNotepadXX()
            else -> colorScheme = TextMateColorScheme.create(ThemeRegistry.getInstance())
        }
    }
}

private fun CodeEditor.applyLanguageForFile(fileName: String) {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val langName = LANGUAGE_GRAMMAR[ext]
    if (langName != null) {
        runCatching {
            val language = TextMateLanguage.create(langName, true).apply {
                isAutoCompleteEnabled = true
                val keywords = getLanguageKeywords(ext)
                if (keywords.isNotEmpty()) {
                    setCompleterKeywords(keywords.toTypedArray())
                    runCatching { autoCompleter?.setKeywords(keywords.toTypedArray(), true) }
                }
            }
            setEditorLanguage(language)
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
    onQuickOpen: () -> Unit = {},
    onOpenAi: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMenu: () -> Unit = {},
    onRun: () -> Unit = {},
    onAiPromptPush: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tabs = viewModel.tabs
    val activeIndex = viewModel.activeIndex
    val activeTab = viewModel.activeTab
    val context = androidx.compose.ui.platform.LocalContext.current
    var activeEditor by remember { mutableStateOf<CodeEditor?>(null) }
    var showFindReplace by remember { mutableStateOf(false) }
    var showAiPromptDialog by remember { mutableStateOf(false) }

    fun formatActiveDocument() {
        val tab = activeTab ?: return
        val ext = tab.name.substringAfterLast('.', "").lowercase()
        if (ext == "json") {
            try {
                val formatted = if (tab.text.trim().startsWith("[")) org.json.JSONArray(tab.text).toString(2)
                else org.json.JSONObject(tab.text).toString(2)
                viewModel.replaceActiveText(formatted)
                android.widget.Toast.makeText(context, "✓ Formatted JSON", android.widget.Toast.LENGTH_SHORT).show()
                return
            } catch (_: Exception) {}
        }
        if (activeEditor?.formatCodeAsync() == true) {
            android.widget.Toast.makeText(context, "✓ Formatted code", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val formatted = autoIndentCode(tab.text, ext)
        viewModel.replaceActiveText(formatted)
        android.widget.Toast.makeText(context, "✓ Formatted code", android.widget.Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1E1E1E))
            .imePadding()
    ) {
        // Slim Unified Editor Header (Only 40dp total!)
        Surface(
            color = Color(0xFF252526),
            modifier = Modifier.fillMaxWidth().height(40.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Sidebar Toggle Menu Button (☰)
                IconButton(
                    onClick = onOpenExplorer,
                    modifier = Modifier.size(36.dp).padding(start = 2.dp)
                ) {
                    Icon(
                        Icons.Default.Menu,
                        contentDescription = "Explorer sidebar",
                        tint = Color(0xFF4CAF50),
                        modifier = Modifier.size(20.dp)
                    )
                }

                // 2. Scrollable Tabs (taking majority width)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (tabs.isEmpty()) {
                        Text(
                            "No files open",
                            color = Color.Gray,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    } else {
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

                // 3. Action Buttons on Right
                IconButton(
                    onClick = onRun,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "Run",
                        tint = Color(0xFF4CAF50),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onQuickOpen,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Find File",
                        tint = Color(0xFF81D4FA),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { showAiPromptDialog = true },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.SmartToy,
                        contentDescription = "AI Assistant",
                        tint = Color(0xFFA5D6A7),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onOpenMenu,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "More",
                        tint = Color.LightGray,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = Color(0xFF1E1E1E))

        // Main Code Editor Area (Full width, maximum vertical space!)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (activeTab != null) {
                key(activeTab.uri) {
                    SoraEditorView(
                        tab = activeTab,
                        tabIndex = activeIndex,
                        fontSize = fontSize,
                        softWrap = softWrap,
                        viewModel = viewModel,
                        onEditorReady = { activeEditor = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Code, null,
                            tint = Color(0xFF555555),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("No file open", color = Color(0xFF555555), fontSize = 15.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("Tap ☰ on the top left to open your files", color = Color(0xFF444444), fontSize = 12.sp)
                    }
                }
            }
        }

            // Mobile Coding Quick Symbol Bar (language-specific)
            if (activeTab != null) {
                val symbols = remember(activeTab.name) { getLanguageSymbols(activeTab.name) }
                Surface(
                    color = Color(0xFF252526),
                    modifier = Modifier.fillMaxWidth().height(36.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0xFF1B3B1E),
                            modifier = Modifier
                                .height(28.dp)
                                .clickable {
                                    activeEditor?.getComponent(EditorAutoCompletion::class.java)?.requireCompletion()
                                }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "💡 Suggest",
                                    color = Color(0xFFA5D6A7),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        symbols.forEach { (label, insertVal) ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF333333),
                                modifier = Modifier
                                    .height(28.dp)
                                    .clickable {
                                        val offset = when (insertVal) {
                                            "{}", "()", "[]", "\"\"", "''", "f\"\"", "``", "<!--  -->", "\${}" -> insertVal.length / 2
                                            else -> insertVal.length
                                        }
                                        if (activeEditor != null) {
                                            activeEditor?.insertText(insertVal, offset)
                                        } else {
                                            viewModel.insertAtActiveCursor(insertVal)
                                        }
                                    }
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = if (label == "Tab" || label == "->" || label == "=>" || label == ":=") FontWeight.Bold else FontWeight.Normal,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFF1E1E1E))
            }

            EditorStatusBar(
                tab = activeTab,
                onRun = onRun,
                onOpenAi = { showAiPromptDialog = true },
                onFormat = ::formatActiveDocument,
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
    onFormat: () -> Unit,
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
                IconButton(onClick = onFormat, modifier = Modifier.size(22.dp)) {
                    Icon(
                        Icons.Default.AutoFixHigh, "Format code",
                        tint = Color(0xFFE1F5FE),
                        modifier = Modifier.size(15.dp)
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

private fun autoIndentCode(source: String, ext: String): String {
    val lines = source.lines()
    val result = StringBuilder()
    var indentLevel = 0
    val indentStr = "    "

    for (rawLine in lines) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) {
            result.appendLine()
            continue
        }

        var closeBraces = 0
        for (ch in trimmed) {
            if (ch == '}' || ch == ']' || ch == ')') closeBraces++
            else break
        }
        val currentIndent = (indentLevel - closeBraces).coerceAtLeast(0)

        result.append(indentStr.repeat(currentIndent))
        result.appendLine(trimmed)

        val opens = trimmed.count { it == '{' || it == '[' }
        val closes = trimmed.count { it == '}' || it == ']' }
        val colonIndent = if (ext == "py" && trimmed.endsWith(':')) 1 else 0
        val dedentColon = if (ext == "py" && (trimmed.startsWith("return") || trimmed.startsWith("pass") || trimmed.startsWith("break") || trimmed.startsWith("continue"))) -1 else 0

        indentLevel = (indentLevel + opens - closes + colonIndent + dedentColon).coerceAtLeast(0)
    }
    return result.toString().trimEnd()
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

private fun getLanguageSymbols(fileName: String): List<Pair<String, String>> {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "py" -> listOf(
            "Tab" to "    ",
            ":" to ":",
            "(" to "()",
            ")" to ")",
            "[" to "[]",
            "]" to "]",
            "{" to "{}",
            "}" to "}",
            "=" to "=",
            "==" to " == ",
            "!=" to " != ",
            "\"" to "\"\"",
            "'" to "''",
            "_" to "_",
            "->" to " -> ",
            "," to ", ",
            "." to ".",
            "+" to " + ",
            "-" to " - ",
            "*" to " * ",
            "/" to " / ",
            "%" to " % ",
            "#" to "# ",
            "f\"\"" to "f\"\"",
            "in" to " in ",
            "and" to " and ",
            "or" to " or ",
            "not" to " not "
        )

        "c", "cpp", "cc", "cxx" -> listOf(
            "Tab" to "    ",
            ";" to ";",
            "{" to "{}",
            "}" to "}",
            "(" to "()",
            ")" to ")",
            "[" to "[]",
            "]" to "]",
            "->" to "->",
            "::" to "::",
            "*" to "*",
            "&" to "&",
            "#" to "#",
            "<" to "<",
            ">" to ">",
            "=" to "=",
            "==" to " == ",
            "!=" to " != ",
            "<=" to " <= ",
            ">=" to " >= ",
            "&&" to " && ",
            "||" to " || ",
            "!" to "!",
            "+" to "+",
            "-" to "-",
            "/" to "/",
            "\"" to "\"\"",
            "'" to "''",
            "." to ".",
            "," to ", ",
            "\\n" to "\\n"
        )

        "java" -> listOf(
            "Tab" to "    ",
            ";" to ";",
            "{" to "{}",
            "}" to "}",
            "(" to "()",
            ")" to ")",
            "[" to "[]",
            "]" to "]",
            "." to ".",
            "=" to "=",
            "==" to " == ",
            "!=" to " != ",
            "\"" to "\"\"",
            "'" to "''",
            "@" to "@",
            "&&" to " && ",
            "||" to " || ",
            "!" to "!",
            "?" to "?",
            ":" to ":",
            "+" to "+",
            "-" to "-",
            "*" to "*",
            "/" to "/",
            "," to ", ",
            "<" to "<",
            ">" to ">"
        )

        "kt", "kts" -> listOf(
            "Tab" to "    ",
            "." to ".",
            "?" to "?",
            "?:" to " ?: ",
            "!!" to "!!",
            "->" to " -> ",
            "(" to "()",
            ")" to ")",
            "{" to "{}",
            "}" to "}",
            "[" to "[]",
            "]" to "]",
            ":" to ": ",
            "=" to "=",
            "==" to " == ",
            "!=" to " != ",
            "\"" to "\"\"",
            "\"\"\"" to "\"\"\"\"\"\"",
            "$" to "$",
            "," to ", ",
            "&&" to " && ",
            "||" to " || "
        )

        "html", "htm", "xml" -> listOf(
            "Tab" to "    ",
            "<" to "<",
            ">" to ">",
            "</" to "</",
            "/>" to " />",
            "=" to "=",
            "\"" to "\"\"",
            "'" to "''",
            "/" to "/",
            "!" to "!",
            "-" to "-",
            "_" to "_",
            ":" to ":",
            ";" to ";",
            "&" to "&",
            "<!--" to "<!--  -->"
        )

        "css", "scss" -> listOf(
            "Tab" to "    ",
            "{" to "{}",
            "}" to "}",
            ":" to ": ",
            ";" to ";",
            "#" to "#",
            "." to ".",
            "-" to "-",
            "(" to "()",
            ")" to ")",
            "%" to "%",
            "px" to "px",
            "rem" to "rem",
            "\"" to "\"\"",
            "'" to "''",
            "," to ", ",
            "@" to "@"
        )

        "js", "mjs", "ts", "tsx", "jsx" -> listOf(
            "Tab" to "    ",
            ";" to ";",
            "=>" to " => ",
            "(" to "()",
            ")" to ")",
            "{" to "{}",
            "}" to "}",
            "[" to "[]",
            "]" to "]",
            "." to ".",
            "?" to "?",
            "?." to "?.",
            "??" to " ?? ",
            "=" to "=",
            "===" to " === ",
            "!==" to " !== ",
            "\"" to "\"\"",
            "'" to "''",
            "`" to "``",
            "$" to "$",
            ":" to ": ",
            "," to ", ",
            "&&" to " && ",
            "||" to " || ",
            "!" to "!"
        )

        "rs" -> listOf(
            "Tab" to "    ",
            ";" to ";",
            "->" to " -> ",
            "=>" to " => ",
            "::" to "::",
            "&" to "&",
            "&mut " to "&mut ",
            "*" to "*",
            "(" to "()",
            ")" to ")",
            "{" to "{}",
            "}" to "}",
            "[" to "[]",
            "]" to "]",
            ":" to ": ",
            "=" to "=",
            "==" to " == ",
            "!=" to " != ",
            "!" to "!",
            "?" to "?",
            "\"" to "\"\"",
            "'" to "''",
            "." to ".",
            "," to ", "
        )

        "go" -> listOf(
            "Tab" to "    ",
            ":=" to " := ",
            ";" to ";",
            "(" to "()",
            ")" to ")",
            "{" to "{}",
            "}" to "}",
            "[" to "[]",
            "]" to "]",
            "." to ".",
            "*" to "*",
            "&" to "&",
            "<-" to " <- ",
            "=" to "=",
            "==" to " == ",
            "!=" to " != ",
            "\"" to "\"\"",
            "`" to "``",
            "," to ", ",
            "_" to "_"
        )

        "sql" -> listOf(
            "Tab" to "    ",
            ";" to ";",
            "*" to "*",
            "," to ", ",
            "(" to "()",
            ")" to ")",
            "=" to "=",
            "<>" to " <> ",
            "<" to "<",
            ">" to ">",
            "<=" to " <= ",
            ">=" to " >= ",
            "'" to "''",
            "\"" to "\"\"",
            "_" to "_",
            "%" to "%",
            "." to "."
        )

        "sh", "bash" -> listOf(
            "Tab" to "    ",
            "$" to "$",
            "\${}" to "\${}",
            "\"" to "\"\"",
            "'" to "''",
            "|" to " | ",
            ">" to " > ",
            "<" to " < ",
            ">>" to " >> ",
            "&" to "&",
            "&&" to " && ",
            "||" to " || ",
            ";" to ";",
            "\\" to "\\",
            "=" to "=",
            "==" to " == ",
            "[" to "[ ",
            "]" to " ]",
            "#" to "# ",
            "*" to "*",
            "/" to "/"
        )

        else -> listOf(
            "Tab" to "    ",
            "{" to "{}",
            "}" to "}",
            "(" to "()",
            ")" to ")",
            "[" to "[]",
            "]" to "]",
            ":" to ":",
            ";" to ";",
            "=" to "=",
            "\"" to "\"\"",
            "'" to "''",
            "<" to "<",
            ">" to ">",
            "_" to "_",
            "->" to "->",
            "+" to "+",
            "-" to "-",
            "*" to "*",
            "/" to "/",
            "\\" to "\\",
            "|" to "|",
            "&" to "&",
            "!" to "!",
            "?" to "?"
        )
    }
}

private fun getLanguageKeywords(ext: String): List<String> {
    return when (ext) {
        "py" -> listOf(
            "def", "class", "import", "from", "return", "if", "elif", "else", "for", "while",
            "break", "continue", "try", "except", "finally", "with", "as", "lambda", "yield",
            "global", "nonlocal", "assert", "pass", "raise", "print", "input", "len", "range",
            "enumerate", "zip", "isinstance", "str", "int", "float", "bool", "list", "dict",
            "set", "tuple", "open", "True", "False", "None", "self"
        )
        "java" -> listOf(
            "public", "private", "protected", "static", "final", "class", "interface", "extends",
            "implements", "void", "int", "long", "float", "double", "boolean", "char", "String",
            "return", "if", "else", "for", "while", "do", "switch", "case", "break", "continue",
            "try", "catch", "finally", "throw", "throws", "new", "this", "super", "null", "true",
            "false", "package", "import", "System", "out", "println", "print", "main"
        )
        "c", "cpp", "cc", "cxx" -> listOf(
            "int", "char", "float", "double", "void", "long", "short", "unsigned", "signed",
            "const", "static", "sizeof", "struct", "union", "enum", "typedef", "return", "if",
            "else", "for", "while", "do", "switch", "case", "break", "continue", "goto", "auto",
            "extern", "inline", "printf", "scanf", "main", "class", "public", "private",
            "protected", "virtual", "template", "namespace", "using", "std", "cout", "cin",
            "endl", "vector", "string", "nullptr", "true", "false", "new", "delete"
        )
        "rs" -> listOf(
            "fn", "let", "mut", "pub", "struct", "enum", "impl", "trait", "for", "in", "while",
            "loop", "if", "else", "match", "return", "break", "continue", "as", "const", "static",
            "type", "use", "mod", "crate", "self", "Self", "super", "where", "ref", "move",
            "true", "false", "println", "print", "vec", "Option", "Some", "None", "Result",
            "Ok", "Err", "String", "i32", "i64", "u32", "u64", "f32", "f64", "bool", "char"
        )
        "js", "mjs", "ts", "tsx", "jsx" -> listOf(
            "function", "const", "let", "var", "return", "if", "else", "for", "while", "do",
            "switch", "case", "break", "continue", "try", "catch", "finally", "throw", "new",
            "this", "class", "extends", "super", "import", "export", "from", "default", "async",
            "await", "yield", "typeof", "instanceof", "null", "undefined", "true", "false",
            "console", "log", "error", "warn", "document", "window", "Promise"
        )
        "kt", "kts" -> listOf(
            "fun", "val", "var", "class", "interface", "object", "package", "import", "return",
            "if", "else", "when", "for", "while", "do", "break", "continue", "try", "catch",
            "finally", "throw", "this", "super", "null", "true", "false", "is", "as", "in",
            "out", "override", "open", "private", "public", "protected", "internal", "data",
            "sealed", "suspend", "println", "print", "listOf", "mapOf", "setOf"
        )
        "go" -> listOf(
            "func", "var", "const", "type", "struct", "interface", "package", "import", "return",
            "if", "else", "for", "range", "switch", "case", "default", "break", "continue",
            "goto", "defer", "go", "select", "chan", "map", "make", "new", "len", "cap",
            "append", "copy", "close", "panic", "recover", "true", "false", "nil", "int",
            "string", "bool", "error", "fmt", "Println", "Printf"
        )
        "html", "htm", "xml" -> listOf(
            "div", "span", "p", "h1", "h2", "h3", "h4", "a", "img", "ul", "ol", "li", "table",
            "tr", "td", "th", "form", "input", "button", "select", "option", "textarea", "script",
            "style", "link", "meta", "head", "body", "html", "title", "header", "footer", "nav",
            "class", "id", "src", "href", "rel", "type", "name", "value"
        )
        "css", "scss" -> listOf(
            "color", "background", "margin", "padding", "border", "border-radius", "width",
            "height", "font-size", "font-family", "font-weight", "display", "flex", "grid",
            "justify-content", "align-items", "text-align", "position", "top", "bottom", "left",
            "right", "z-index", "overflow", "opacity", "cursor", "none", "block", "auto", "center"
        )
        "sh", "bash" -> listOf(
            "echo", "read", "exit", "if", "then", "else", "elif", "fi", "for", "in", "do", "done",
            "while", "until", "case", "esac", "function", "return", "local", "export", "set",
            "source", "alias", "cd", "ls", "mkdir", "rm", "cp", "mv", "cat", "grep", "chmod"
        )
        "sql" -> listOf(
            "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
            "CREATE", "TABLE", "DROP", "ALTER", "ADD", "PRIMARY", "KEY", "FOREIGN", "REFERENCES",
            "JOIN", "INNER", "LEFT", "RIGHT", "ON", "GROUP", "BY", "ORDER", "ASC", "DESC",
            "HAVING", "LIMIT", "DISTINCT", "AS", "AND", "OR", "NOT", "IN", "IS", "NULL", "LIKE"
        )
        else -> emptyList()
    }
}
