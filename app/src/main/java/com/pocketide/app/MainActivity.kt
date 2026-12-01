package com.pocketide.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.pocketide.app.data.ai.AiRepository
import com.pocketide.app.data.build.ApkBuildResult
import com.pocketide.app.data.build.GithubActionsBuildService
import com.pocketide.app.data.build.WorkspaceArchive
import com.pocketide.app.data.files.WorkspaceFile
import com.pocketide.app.data.files.WorkspaceStore
import com.pocketide.app.data.settings.SettingsStore
import com.pocketide.app.data.toolchain.ToolchainManager
import com.pocketide.app.execution.CodeRunner
import com.pocketide.app.execution.ExecutionResult
import com.pocketide.app.execution.LiveRunnerCallback
import com.pocketide.app.security.KeystoreManager
import com.pocketide.app.ui.ai.AiChatPanel
import com.pocketide.app.ui.editor.EditorScreen
import com.pocketide.app.ui.filetree.FileTreePanel
import com.pocketide.app.ui.home.HomeScreen
import com.pocketide.app.ui.preview.HtmlPreviewScreen
import com.pocketide.app.ui.settings.SettingsScreen
import com.pocketide.app.ui.terminal.TerminalScreen
import com.pocketide.app.ui.theme.PocketIdeTheme
import com.pocketide.app.viewmodel.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.zip.ZipInputStream

private enum class Screen { HOME, EDITOR, AI, SETTINGS, TERMINAL, PREVIEW }

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
class MainActivity : ComponentActivity() {

    private lateinit var store: WorkspaceStore
    private lateinit var keystore: KeystoreManager
    private lateinit var settingsStore: SettingsStore
    private lateinit var aiRepo: AiRepository
    private lateinit var editorVm: EditorViewModel
    private lateinit var fileTreeVm: FileTreeViewModel
    private lateinit var aiVm: AiViewModel
    private lateinit var settingsVm: SettingsViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        store = WorkspaceStore(this)
        keystore = KeystoreManager(this)
        settingsStore = SettingsStore(this)
        aiRepo = AiRepository(settingsStore, keystore)

        editorVm = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>) =
                EditorViewModel(store) as T
        })[EditorViewModel::class.java]

        fileTreeVm = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>) =
                FileTreeViewModel(store) as T
        })[FileTreeViewModel::class.java]

        aiVm = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>) =
                AiViewModel(aiRepo) as T
        })[AiViewModel::class.java]

        settingsVm = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>) =
                SettingsViewModel(settingsStore) as T
        })[SettingsViewModel::class.java]

        setContent {
            val darkTheme by settingsVm.darkThemeState
            val themePreset by settingsVm.themePresetState
            val effectiveDark = when (themePreset) {
                "github", "eclipse" -> false
                else -> darkTheme
            }
            PocketIdeTheme(darkTheme = effectiveDark) {
                val windowSizeClass = calculateWindowSizeClass(this)
                val isExpanded = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
                PocketIdeApp(isExpanded)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun PocketIdeApp(isExpanded: Boolean) {
        val scope = rememberCoroutineScope()
        val fontSize by settingsVm.fontSizeState
        val softWrap by settingsVm.softWrapState
        val themePreset by settingsVm.themePresetState
        val sidebarPosition by settingsVm.sidebarPositionState
        val symbolBarMode by settingsVm.symbolBarModeState
        val showStatusBar by settingsVm.showStatusBarState
        val showLineNumbers by settingsVm.showLineNumbersState
        var screen by remember { mutableStateOf(Screen.HOME) }
        var showFileTree by remember { mutableStateOf(true) }
        var dialog by remember { mutableStateOf<String?>(null) }
        var newFileParent by remember { mutableStateOf<Uri?>(null) }
        var newFolderParent by remember { mutableStateOf<Uri?>(null) }
        var pendingFileName by remember { mutableStateOf("") }
        var pendingFileType by remember { mutableStateOf("") }
        var pendingFileParent by remember { mutableStateOf<Uri?>(null) }
        var gitMessage by remember { mutableStateOf("") }
        var buildStatus by remember { mutableStateOf("") }
        var buildError by remember { mutableStateOf("") }
        var preparedBuildArchive by remember { mutableStateOf<WorkspaceArchive?>(null) }
        var completedApkBuild by remember { mutableStateOf<ApkBuildResult?>(null) }
        var pendingApkExport by remember { mutableStateOf<File?>(null) }

        var executionResult by remember { mutableStateOf(ExecutionResult(title = "", output = "")) }
        var isExecuting by remember { mutableStateOf(false) }
        var isWaitingForInput by remember { mutableStateOf(false) }
        var inputPrompt by remember { mutableStateOf("") }
        val inputQueue = remember { LinkedBlockingQueue<String>() }
        var currentRunJob by remember { mutableStateOf<Job?>(null) }
        var liveOutput by remember { mutableStateOf("") }
        var liveError by remember { mutableStateOf("") }
        val backStack = remember { mutableStateListOf<Screen>() }

        fun navigateTo(target: Screen) {
            if (target != screen) {
                if (target == Screen.HOME) {
                    backStack.clear()
                } else {
                    backStack.add(screen)
                }
                screen = target
            }
        }

        fun navigateBack() {
            when {
                dialog == "confirm_apk_upload" -> {
                    preparedBuildArchive?.file?.delete()
                    preparedBuildArchive = null
                    dialog = null
                }
                dialog == "apk_build_complete" -> {
                    completedApkBuild?.apkFile?.delete()
                    completedApkBuild = null
                    dialog = null
                }
                dialog != null -> dialog = null
                showFileTree -> showFileTree = false
                backStack.isNotEmpty() -> {
                    val prev = backStack.removeAt(backStack.lastIndex)
                    screen = prev
                }
                screen != Screen.HOME -> {
                    screen = Screen.HOME
                }
            }
        }

        val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                store.setWorkspace(uri)
                fileTreeVm.refresh()
                navigateTo(Screen.EDITOR)
            }
        }

        val apkExportLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")
        ) { destination ->
            val apk = pendingApkExport
            pendingApkExport = null
            if (destination != null && apk != null) {
                scope.launch(Dispatchers.IO) {
                    try {
                        contentResolver.openOutputStream(destination, "w")?.use { output ->
                            apk.inputStream().use { input -> input.copyTo(output) }
                        } ?: error("Unable to create the selected APK file.")
                        apk.delete()
                        withContext(Dispatchers.Main) {
                            completedApkBuild = null
                            dialog = null
                            android.widget.Toast.makeText(
                                this@MainActivity,
                                "APK saved successfully.",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            android.widget.Toast.makeText(
                                this@MainActivity,
                                "Could not save APK: ${e.message ?: "Unknown error"}",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        }

        BackHandler(
            enabled = (screen != Screen.HOME || showFileTree || dialog != null) &&
                dialog != "preparing_apk_build" && dialog != "building_apk"
        ) {
            navigateBack()
        }

        fun prepareCloudApkBuild() {
            if (!settingsVm.cloudApkBuildsEnabledState.value ||
                keystore.getString("github_actions_build_token").isBlank()
            ) {
                dialog = "cloud_build_settings_required"
                return
            }
            buildError = ""
            buildStatus = "Saving and preparing workspace…"
            dialog = "preparing_apk_build"
            scope.launch {
                try {
                    editorVm.saveAllAndWait()
                    val archive = withContext(Dispatchers.IO) {
                        GithubActionsBuildService.prepareWorkspace(this@MainActivity, store)
                    }
                    preparedBuildArchive = archive
                    dialog = "confirm_apk_upload"
                } catch (e: Exception) {
                    preparedBuildArchive?.file?.delete()
                    preparedBuildArchive = null
                    buildError = e.message ?: "Unable to prepare the workspace."
                    dialog = "apk_build_error"
                }
            }
        }

        fun runCloudApkBuild() {
            val archive = preparedBuildArchive ?: run {
                buildError = "The prepared workspace snapshot is no longer available."
                dialog = "apk_build_error"
                return
            }
            val token = keystore.getString("github_actions_build_token")
            val repository = settingsVm.githubBuildRepositoryState.value.trim()
            val branch = settingsVm.githubBuildBranchState.value.trim()
            buildStatus = "Starting cloud build…"
            dialog = "building_apk"
            scope.launch(Dispatchers.IO) {
                try {
                    val result = GithubActionsBuildService.build(
                        this@MainActivity,
                        archive,
                        repository,
                        branch,
                        token
                    ) { status ->
                        scope.launch(Dispatchers.Main) { buildStatus = status }
                    }
                    withContext(Dispatchers.Main) {
                        preparedBuildArchive = null
                        completedApkBuild = result
                        dialog = "apk_build_complete"
                    }
                } catch (e: Exception) {
                    archive.file.delete()
                    withContext(Dispatchers.Main) {
                        preparedBuildArchive = null
                        buildError = e.message ?: "Cloud APK build failed."
                        dialog = "apk_build_error"
                    }
                }
            }
        }

        fun openFile(file: WorkspaceFile) {
            if (file.isDirectory) return
            editorVm.openFile(file.uri, file.name)
            scope.launch(Dispatchers.IO) {
                val text = runCatching { store.read(file.uri) }.getOrDefault("")
                withContext(Dispatchers.Main) {
                    aiVm.fileContext = text
                    aiVm.activeFileName = file.name
                }
            }
            navigateTo(Screen.EDITOR)
        }

        LaunchedEffect(screen, editorVm.activeTab?.text) {
            val tab = editorVm.activeTab
            if (tab != null) {
                aiVm.fileContext = tab.text
                aiVm.activeFileName = tab.name
            }
        }

        LaunchedEffect(Unit) {
            ToolchainManager.init(this@MainActivity)
            aiVm.onAutoPushCode = { code ->
                val tab = editorVm.activeTab
                if (tab != null) {
                    editorVm.replaceActiveText(code)
                    scope.launch(Dispatchers.IO) {
                        store.write(tab.uri, code)
                    }
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        "✓ Overwrote ${tab.name} with clean code",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    navigateTo(Screen.EDITOR)
                }
            }
        }

        fun onStopExecution() {
            isWaitingForInput = false
            inputPrompt = ""
            inputQueue.offer("")
            currentRunJob?.cancel()
            currentRunJob = null
            isExecuting = false
            liveOutput += "\n[Process stopped by user]"
            executionResult = executionResult.copy(
                output = liveOutput,
                exitCode = 130
            )
        }

        fun runActiveFile(stdinInput: String = "") {
            val tab = editorVm.activeTab ?: return
            editorVm.saveActive()

            val ext = tab.name.substringAfterLast('.', "").lowercase()
            if (ext == "html" || ext == "htm") {
                isExecuting = true
                scope.launch {
                    val res = CodeRunner.runCode(this@MainActivity, tab.name, tab.text)
                    executionResult = res
                    isExecuting = false
                    navigateTo(Screen.PREVIEW)
                }
                return
            }

            navigateTo(Screen.TERMINAL)
            isExecuting = true
            isWaitingForInput = false
            inputPrompt = ""
            inputQueue.clear()

            if (stdinInput.isNotEmpty()) {
                stdinInput.split("\n").forEach { line -> inputQueue.offer(line) }
            }

            val initialTitle = when (ext) {
                "py" -> "Python 3 - ${tab.name}"
                "c" -> "C - ${tab.name}"
                "cpp", "cc", "cxx" -> "C++ - ${tab.name}"
                "cs" -> "C# - ${tab.name}"
                "rs" -> "Rust - ${tab.name}"
                "java" -> "Java - ${tab.name}"
                "kt", "kts" -> "Kotlin - ${tab.name}"
                "go" -> "Go - ${tab.name}"
                "ts" -> "TypeScript - ${tab.name}"
                "rb" -> "Ruby - ${tab.name}"
                "php" -> "PHP - ${tab.name}"
                "swift" -> "Swift - ${tab.name}"
                "dart" -> "Dart - ${tab.name}"
                "lua" -> "Lua - ${tab.name}"
                "r" -> "R - ${tab.name}"
                "scala" -> "Scala - ${tab.name}"
                "groovy" -> "Groovy - ${tab.name}"
                "pl" -> "Perl - ${tab.name}"
                "hs" -> "Haskell - ${tab.name}"
                "ex", "exs" -> "Elixir - ${tab.name}"
                "sql" -> "SQL - ${tab.name}"
                "sh", "bash" -> "Shell - ${tab.name}"
                "js", "mjs" -> "JavaScript - ${tab.name}"
                else -> "Runner - ${tab.name}"
            }
            liveOutput = ""
            liveError = ""
            executionResult = ExecutionResult(title = initialTitle, output = "", error = "")

            val startTime = System.currentTimeMillis()

            val callback = LiveRunnerCallback(
                onStdoutChunk = { chunk ->
                    scope.launch(Dispatchers.Main) {
                        liveOutput += chunk
                        executionResult = executionResult.copy(output = liveOutput)
                    }
                },
                onStderrChunk = { chunk ->
                    scope.launch(Dispatchers.Main) {
                        liveError += chunk
                        executionResult = executionResult.copy(error = liveError)
                    }
                },
                onInputNeeded = { prompt ->
                    scope.launch(Dispatchers.Main) {
                        isWaitingForInput = true
                        inputPrompt = prompt
                    }
                    val line = inputQueue.take()
                    scope.launch(Dispatchers.Main) {
                        isWaitingForInput = false
                        inputPrompt = ""
                    }
                    line
                },
                onGuiChunk = { urlOrHtml, title ->
                    scope.launch(Dispatchers.Main) {
                        executionResult = executionResult.copy(
                            isHtmlPreview = true,
                            htmlContent = urlOrHtml,
                            title = title
                        )
                        navigateTo(Screen.PREVIEW)
                    }
                }
            )

            currentRunJob?.cancel()
            currentRunJob = scope.launch(Dispatchers.IO) {
                val res = try {
                    CodeRunner.runCode(this@MainActivity, tab.name, tab.text, stdinInput, callback)
                } catch (ce: CancellationException) {
                    ExecutionResult(
                        title = initialTitle,
                        output = liveOutput + "\n[Process stopped by user]",
                        error = liveError,
                        exitCode = 130,
                        durationMs = System.currentTimeMillis() - startTime
                    )
                } catch (t: Throwable) {
                    ExecutionResult(
                        title = initialTitle,
                        output = liveOutput,
                        error = (liveError.ifEmpty { "" }) + "\n" + (t.message ?: t.stackTraceToString()),
                        exitCode = 1,
                        durationMs = System.currentTimeMillis() - startTime
                    )
                }

                withContext(Dispatchers.Main) {
                    executionResult = res
                    liveOutput = res.output
                    liveError = res.error
                    isExecuting = false
                    isWaitingForInput = false
                    inputPrompt = ""
                    if (res.isHtmlPreview) {
                        navigateTo(Screen.PREVIEW)
                    }
                }
            }
        }

        fun handleSendInput(input: String) {
            if (isExecuting) {
                val lines = input.split("\n")
                lines.forEach { line -> inputQueue.offer(line) }
            } else {
                runActiveFile(input)
            }
        }

        LaunchedEffect(Unit) {
            store.lastFileUri()?.let { uri ->
                scope.launch(Dispatchers.IO) {
                    val allFiles = runCatching { store.listFiles() }.getOrDefault(emptyList())
                    val matchingFile = allFiles.firstOrNull { it.uri == uri }
                    if (matchingFile != null) {
                        withContext(Dispatchers.Main) {
                            openFile(matchingFile)
                        }
                    }
                }
            }
        }

        Scaffold(
            topBar = {
                if (screen != Screen.EDITOR) {
                    TopAppBar(
                        title = {
                            Text(when (screen) {
                                Screen.HOME -> "Pocket IDE"
                                Screen.AI -> "AI Assistant"
                                Screen.SETTINGS -> "Settings"
                                Screen.TERMINAL -> "Terminal"
                                Screen.PREVIEW -> "Preview"
                                else -> "Pocket IDE"
                            })
                        },
                        navigationIcon = {
                            if (screen != Screen.HOME) {
                                IconButton(onClick = ::navigateBack) {
                                    Icon(Icons.Default.ArrowBack, "Back")
                                }
                            }
                        },
                        actions = {
                            if (screen == Screen.TERMINAL) {
                                if (isExecuting) {
                                    IconButton(onClick = ::onStopExecution) {
                                        Icon(Icons.Default.Stop, "Stop", tint = Color(0xFFFF5252))
                                    }
                                } else {
                                    IconButton(onClick = { runActiveFile() }) {
                                        Icon(Icons.Default.Refresh, "Rerun", tint = Color.White)
                                    }
                                }
                            }
                        }
                    )
                }
            }
        ) { padding ->
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(220)) + scaleIn(initialScale = 0.98f, animationSpec = tween(220)))
                        .togetherWith(fadeOut(animationSpec = tween(180)))
                },
                label = "ScreenTransition",
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (screen != Screen.EDITOR) Modifier.padding(padding) else Modifier)
            ) { currentScreen ->
                when (currentScreen) {
                    Screen.HOME -> HomeScreen(
                        onNewFile = { navigateTo(Screen.EDITOR); dialog = "new_file" },
                        onOpenFolder = { folderPicker.launch(null) },
                        onReturnToWorkspace = { navigateTo(Screen.EDITOR) },
                        hasWorkspace = store.hasWorkspace(),
                        workspaceName = store.workspaceName(),
                        recentFiles = store.getRecentFiles(),
                        onOpenRecentFile = { (name, uri) -> openFile(WorkspaceFile(name, uri, false)) },
                        onOpenAi = { navigateTo(Screen.AI) },
                        onSettings = { navigateTo(Screen.SETTINGS) },
                        modifier = Modifier.fillMaxSize()
                    )

                    Screen.EDITOR -> {
                        Box(Modifier.fillMaxSize().statusBarsPadding()) {
                            EditorScreen(
                                viewModel = editorVm,
                                fontSize = fontSize,
                                softWrap = softWrap,
                                themePreset = themePreset,
                                sidebarPosition = sidebarPosition,
                                symbolBarMode = symbolBarMode,
                                showStatusBar = showStatusBar,
                                showLineNumbers = showLineNumbers,
                                onOpenExplorer = { showFileTree = true },
                                onNewFile = { dialog = "new_file" },
                                onQuickOpen = { dialog = "quick_open" },
                                onOpenAi = { navigateTo(Screen.AI) },
                                onOpenSettings = { navigateTo(Screen.SETTINGS) },
                                onOpenMenu = { dialog = "menu" },
                                onRun = ::runActiveFile,
                                onAiPromptPush = { prompt -> aiVm.send(prompt) },
                                modifier = Modifier.fillMaxSize()
                            )

                            // Smooth scrim transition
                            AnimatedVisibility(
                                visible = showFileTree,
                                enter = fadeIn(animationSpec = tween(durationMillis = 240)),
                                exit = fadeOut(animationSpec = tween(durationMillis = 180))
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.55f))
                                        .clickable { showFileTree = false }
                                )
                            }

                            val isRight = sidebarPosition == "right"
                            // Smooth slide-over sidebar window (position configurable in settings!)
                            AnimatedVisibility(
                                visible = showFileTree,
                                enter = slideInHorizontally(
                                    initialOffsetX = { if (isRight) it else -it },
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                ) + fadeIn(animationSpec = tween(180)),
                                exit = slideOutHorizontally(
                                    targetOffsetX = { if (isRight) it else -it },
                                    animationSpec = tween(durationMillis = 200, easing = FastOutLinearInEasing)
                                ) + fadeOut(animationSpec = tween(160))
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = if (isRight) Alignment.TopEnd else Alignment.TopStart
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .width(280.dp)
                                            .fillMaxHeight(),
                                        color = Color(0xFF252526),
                                        tonalElevation = 8.dp,
                                        shadowElevation = 16.dp
                                    ) {
                                    Column(Modifier.fillMaxSize()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(Color(0xFF1E1E1E))
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Default.FolderOpen,
                                                null,
                                                tint = Color(0xFF4CAF50),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                store.workspaceName(),
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { showFileTree = false },
                                                modifier = Modifier.size(24.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    "Close sidebar",
                                                    tint = Color.LightGray,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = Color(0xFF333333))
                                        FileTreePanel(
                                            viewModel = fileTreeVm,
                                            workspaceName = store.workspaceName(),
                                            onFileOpen = { file ->
                                                openFile(file)
                                                showFileTree = false
                                            },
                                            onNewFile = { parent ->
                                                newFileParent = parent
                                                dialog = "new_file"
                                                showFileTree = false
                                            },
                                            onNewFolder = { parent ->
                                                newFolderParent = parent
                                                dialog = "new_folder"
                                                showFileTree = false
                                            },
                                            onFileRenamed = { oldUri, newUri, newName ->
                                                editorVm.onFileRenamed(oldUri, newUri, newName)
                                            },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                }
                            }
                        }
                    }

                    Screen.AI -> {
                        AiChatPanel(
                            viewModel = aiVm,
                            settingsVm = settingsVm,
                            onPushToEditor = { code ->
                                val tab = editorVm.activeTab
                                if (tab != null) {
                                    editorVm.replaceActiveText(code)
                                    scope.launch(Dispatchers.IO) {
                                        store.write(tab.uri, code)
                                    }
                                    android.widget.Toast.makeText(
                                        this@MainActivity,
                                        "✓ Overwrote ${tab.name} with clean code",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                    navigateTo(Screen.EDITOR)
                                }
                            },
                            onInsertAtCursor = { code ->
                                val tab = editorVm.activeTab
                                if (tab != null) {
                                    editorVm.insertAtActiveCursor(code)
                                    scope.launch(Dispatchers.IO) {
                                        store.write(tab.uri, tab.text)
                                    }
                                    android.widget.Toast.makeText(
                                        this@MainActivity,
                                        "✓ Inserted code into ${tab.name}",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                    navigateTo(Screen.EDITOR)
                                }
                            },
                            onOpenEditor = { navigateTo(Screen.EDITOR) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Screen.SETTINGS -> {
                        SettingsScreen(
                            settingsVm = settingsVm,
                            aiVm = aiVm,
                            hasGithubBuildToken = keystore.getString("github_actions_build_token").isNotBlank(),
                            onSaveGithubBuildToken = { keystore.putString("github_actions_build_token", it) },
                            onClearGithubBuildToken = { keystore.remove("github_actions_build_token") },
                            onRevokeFolder = {
                                store.clearWorkspaceAccess()
                                fileTreeVm.refresh()
                                navigateTo(Screen.HOME)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Screen.TERMINAL -> {
                        TerminalScreen(
                            result = executionResult,
                            isRunning = isExecuting,
                            isWaitingForInput = isWaitingForInput,
                            inputPrompt = inputPrompt,
                            onRerun = { runActiveFile() },
                            onStop = ::onStopExecution,
                            onSendInput = ::handleSendInput,
                            onClear = {
                                liveOutput = ""
                                liveError = ""
                                executionResult = ExecutionResult(title = executionResult.title, output = "", error = "")
                            },
                            onOpenPreview = { navigateTo(Screen.PREVIEW) },
                            onClose = ::navigateBack,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Screen.PREVIEW -> {
                        HtmlPreviewScreen(
                            html = executionResult.htmlContent,
                            fileName = if (executionResult.title.isNotBlank()) executionResult.title else (editorVm.activeTab?.name ?: "Preview"),
                            onClose = {
                                if (isExecuting) onStopExecution()
                                navigateBack()
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        when (dialog) {
            "cloud_build_settings_required" -> AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Set Up Cloud APK Builds") },
                text = {
                    Text(
                        "Enable Cloud APK Builds in Settings and save a GitHub fine-grained token with Actions and Contents read/write access for your repository."
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        dialog = null
                        navigateTo(Screen.SETTINGS)
                    }) { Text("Open Settings") }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
            )
            "preparing_apk_build" -> AlertDialog(
                onDismissRequest = {},
                title = { Text("Preparing APK Build") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(buildStatus)
                    }
                },
                confirmButton = {}
            )
            "confirm_apk_upload" -> {
                val archive = preparedBuildArchive
                AlertDialog(
                    onDismissRequest = {
                        archive?.file?.delete()
                        preparedBuildArchive = null
                        dialog = null
                    },
                    title = { Text("Upload Workspace and Build?") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "This will upload ${archive?.fileCount ?: 0} files " +
                                    "(${archive?.let { "%.1f MB".format(it.byteCount / (1024f * 1024f)) } ?: "0 MB"}) " +
                                    "to ${settingsVm.githubBuildRepositoryState.value}, run GitHub Actions, and publish the debug APK as a new GitHub Release."
                            )
                            Text(
                                "The upload uses mobile data. Generated/cache folders, .github workflows, local.properties, and common key files are excluded. Review your workspace for other secrets before continuing.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Pocket IDE removes the temporary branch after the build. GitHub retains the APK artifact for up to 7 days.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = ::runCloudApkBuild,
                            enabled = archive != null
                        ) { Text("Upload & Build") }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            archive?.file?.delete()
                            preparedBuildArchive = null
                            dialog = null
                        }) { Text("Cancel") }
                    }
                )
            }
            "building_apk" -> AlertDialog(
                onDismissRequest = {},
                title = { Text("Building APK") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(buildStatus)
                    }
                },
                confirmButton = {}
            )
            "apk_build_complete" -> {
                val result = completedApkBuild
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text("APK Ready") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("The debug APK was built successfully.")
                            if (result != null) {
                                Text("GitHub Release: ${result.releaseUrl}", style = MaterialTheme.typography.bodySmall)
                                Text("Build run: ${result.runUrl}", style = MaterialTheme.typography.bodySmall)
                                result.cleanupWarning?.let {
                                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val apk = result?.apkFile
                                if (apk != null) {
                                    pendingApkExport = apk
                                    apkExportLauncher.launch(apk.name)
                                }
                            },
                            enabled = result?.apkFile?.exists() == true
                        ) { Text("Save APK…") }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            result?.apkFile?.delete()
                            completedApkBuild = null
                            dialog = null
                        }) { Text("Discard") }
                    }
                )
            }
            "apk_build_error" -> AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("APK Build Failed") },
                text = { Text(buildError) },
                confirmButton = { TextButton(onClick = { dialog = null }) { Text("Close") } }
            )
            "new_file" -> {
                val existingNames = remember(editorVm.tabs, fileTreeVm.rootFiles) {
                    (editorVm.tabs.map { it.name } + fileTreeVm.rootFiles.map { it.name } + fileTreeVm.childrenMap.values.flatten().map { it.name }).distinct()
                }
                NewFileDialog(
                    existingNames = existingNames,
                    onCreate = { name, type ->
                        val ext = languageExtensions[type] ?: ".txt"
                        val finalName = when {
                            name.contains('.') -> name
                            name.endsWith(ext, ignoreCase = true) -> name
                            else -> "$name$ext"
                        }
                        if (ToolchainManager.isOnlineLanguage(type) && !ToolchainManager.isInstalled(this@MainActivity, ext)) {
                            pendingFileName = finalName
                            pendingFileType = type
                            pendingFileParent = newFileParent
                            dialog = "online_execution_info"
                        } else {
                            fileTreeVm.createFile(finalName, newFileParent, starterContent(type)) { uri ->
                                openFile(WorkspaceFile(finalName, uri, false))
                            }
                            newFileParent = null
                            dialog = null
                        }
                    },
                    onCancel = { newFileParent = null; dialog = null }
                )
            }
            "online_execution_info" -> {
                AlertDialog(
                    onDismissRequest = {
                        val fname = pendingFileName
                        val ftype = pendingFileType
                        val fparent = pendingFileParent
                        dialog = null
                        fileTreeVm.createFile(fname, fparent, starterContent(ftype)) { uri ->
                            openFile(WorkspaceFile(fname, uri, false))
                        }
                        pendingFileParent = null
                    },
                    icon = {
                        Icon(Icons.Default.Cloud, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(32.dp))
                    },
                    title = {
                        Text("$pendingFileType Runs Online by Default", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "$pendingFileName will compile and run using fast online cloud compilers by default with zero local storage overhead.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Speed, null, tint = Color(0xFF81C784), modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Instant execution (~0.5s) • Zero storage used",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                "Would you like to download offline support to run $pendingFileType completely offline without internet? The app will download and configure it automatically in the background.",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val fname = pendingFileName
                                val ftype = pendingFileType
                                val fparent = pendingFileParent
                                dialog = null
                                fileTreeVm.createFile(fname, fparent, starterContent(ftype)) { uri ->
                                    openFile(WorkspaceFile(fname, uri, false))
                                }
                                pendingFileParent = null
                                android.widget.Toast.makeText(
                                    this@MainActivity,
                                    "📥 Downloading offline support for $ftype in background...",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                                scope.launch(Dispatchers.IO) {
                                    ToolchainManager.downloadToolchain(
                                        this@MainActivity,
                                        ftype,
                                        onProgress = {},
                                        onComplete = { success, msg ->
                                            android.widget.Toast.makeText(this@MainActivity, msg, android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                        ) {
                            Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Download Offline Support")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                val fname = pendingFileName
                                val ftype = pendingFileType
                                val fparent = pendingFileParent
                                dialog = null
                                fileTreeVm.createFile(fname, fparent, starterContent(ftype)) { uri ->
                                    openFile(WorkspaceFile(fname, uri, false))
                                }
                                pendingFileParent = null
                            }
                        ) {
                            Text("Run Online (Default)")
                        }
                    }
                )
            }
            "new_folder" -> NewFolderDialog(
                onCreate = { name ->
                    fileTreeVm.createDirectory(name, newFolderParent)
                    newFolderParent = null
                    dialog = null
                },
                onCancel = { newFolderParent = null; dialog = null }
            )
            "menu" -> MenuDialog(
                onQuickOpen = { dialog = "quick_open" },
                onSourceControl = { dialog = "source_control" },
                onShare = {
                    dialog = null
                    val tab = editorVm.activeTab
                    if (tab != null) {
                        val sendIntent = android.content.Intent().apply {
                            action = android.content.Intent.ACTION_SEND
                            putExtra(android.content.Intent.EXTRA_TEXT, tab.text)
                            putExtra(android.content.Intent.EXTRA_TITLE, tab.name)
                            putExtra(android.content.Intent.EXTRA_SUBJECT, tab.name)
                            type = "text/plain"
                        }
                        startActivity(android.content.Intent.createChooser(sendIntent, "Share ${tab.name}"))
                    }
                },
                onRunWithInput = { dialog = "run_with_input" },
                onGit = { dialog = "git" },
                onBuildApk = ::prepareCloudApkBuild,
                isDark = themePreset != "github" && themePreset != "eclipse",
                onToggleDark = {
                    val next = if (themePreset == "github" || themePreset == "eclipse") "darcula" else "github"
                    settingsVm.setThemePreset(next)
                    dialog = null
                },
                onSettings = { dialog = null; navigateTo(Screen.SETTINGS) },
                onDismiss = { dialog = null }
            )
            "source_control" -> {
                SourceControlDialog(
                    dirtyFiles = editorVm.tabs.filter { it.dirty }.map { it.name },
                    allFilesCount = (fileTreeVm.rootFiles + fileTreeVm.childrenMap.values.flatten()).distinctBy { it.uri }.size,
                    onCommit = { message ->
                        editorVm.saveAll()
                        android.widget.Toast.makeText(this@MainActivity, "✓ Committed: $message", android.widget.Toast.LENGTH_SHORT).show()
                        dialog = null
                    },
                    onClone = { dialog = "git" },
                    onDismiss = { dialog = null }
                )
            }
            "quick_open" -> {
                val allFiles = remember { (fileTreeVm.rootFiles + fileTreeVm.childrenMap.values.flatten()).distinctBy { it.uri } }
                QuickOpenDialog(
                    allFiles = allFiles,
                    onFileSelected = { file ->
                        openFile(file)
                        dialog = null
                    },
                    onDismiss = { dialog = null }
                )
            }
            "run_with_input" -> {
                var customInput by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { dialog = null },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Input, null, tint = Color(0xFF4CAF50))
                            Spacer(Modifier.width(8.dp))
                            Text("Run with Input (stdin)")
                        }
                    },
                    text = {
                        Column {
                            Text(
                                "Enter standard input to provide to ${editorVm.activeTab?.name ?: "the program"} on execution:",
                                fontSize = 12.sp,
                                color = Color.LightGray
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = customInput,
                                onValueChange = { customInput = it },
                                placeholder = { Text("Enter input (multi-line supported)...") },
                                minLines = 3,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                dialog = null
                                runActiveFile(customInput)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                        ) {
                            Text("Run")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { dialog = null }) {
                            Text("Cancel")
                        }
                    }
                )
            }
            "git" -> GitDialog(
                onSearch = { query -> withContext(Dispatchers.IO) { searchGithub(query) } },
                onClone = { repo ->
                    dialog = null
                    scope.launch {
                        gitMessage = "Cloning ${repo.fullName}…"
                        gitMessage = withContext(Dispatchers.IO) {
                            runCatching { cloneGithub(repo, store) }
                                .getOrElse { "Clone failed: ${it.message}" }
                        }
                        fileTreeVm.refresh()
                        dialog = "git_result"
                    }
                },
                onDismiss = { dialog = null }
            )
            "git_result" -> AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Clone complete") },
                text = { Text(gitMessage) },
                confirmButton = { TextButton({ dialog = null }) { Text("OK") } }
            )
        }
    }
}

private fun getNextUntitledName(existingNames: List<String>): String {
    val baseNames = existingNames.map { it.substringBeforeLast('.').trim().lowercase() }.toSet()
    if ("untitled" !in baseNames) {
        return "untitled"
    }
    var counter = 1
    while ("untitled $counter" in baseNames) {
        counter++
    }
    return "untitled $counter"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewFileDialog(
    existingNames: List<String> = emptyList(),
    onCreate: (String, String) -> Unit,
    onCancel: () -> Unit
) {
    val defaultName = remember(existingNames) { getNextUntitledName(existingNames) }
    var name by remember(defaultName) { mutableStateOf(defaultName) }
    var type by remember { mutableStateOf("Python") }
    var expanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("New File") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { newName ->
                        name = newName
                        val typedExt = newName.substringAfterLast('.', "")
                        if (typedExt.isNotEmpty()) {
                            val matching = languageExtensions.entries.firstOrNull {
                                it.value.removePrefix(".").equals(typedExt, ignoreCase = true)
                            }
                            if (matching != null) {
                                type = matching.key
                            }
                        }
                    },
                    label = { Text("File name (e.g. main.py)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                    OutlinedTextField(
                        value = "$type (${languageExtensions[type] ?: ".txt"})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Language") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        languageExtensions.keys.forEach { lang ->
                            DropdownMenuItem(
                                text = { Text("$lang (${languageExtensions[lang]})") },
                                onClick = { type = lang; expanded = false }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button({ if (name.isNotBlank()) onCreate(name.trim(), type) }) { Text("Create") }
        },
        dismissButton = { TextButton(onCancel) { Text("Cancel") } }
    )
}

@Composable
private fun NewFolderDialog(onCreate: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("New Folder") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Folder name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { Button({ if (name.isNotBlank()) onCreate(name.trim()) }) { Text("Create") } },
        dismissButton = { TextButton(onCancel) { Text("Cancel") } }
    )
}

@Composable
private fun MenuDialog(
    onQuickOpen: () -> Unit,
    onSourceControl: () -> Unit,
    onShare: () -> Unit,
    onRunWithInput: () -> Unit,
    onGit: () -> Unit,
    onBuildApk: () -> Unit,
    isDark: Boolean,
    onToggleDark: () -> Unit,
    onSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("More Options") },
        text = {
            Column {
                TextButton(onQuickOpen) {
                    Icon(Icons.Default.Search, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Quick Open File...")
                }
                TextButton(onSourceControl) {
                    Icon(Icons.Default.AccountTree, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Source Control (Git)")
                }
                TextButton(onShare) {
                    Icon(Icons.Default.Share, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Share / Export File")
                }
                TextButton(onRunWithInput) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Run with Input...")
                }
                TextButton(onToggleDark) {
                    Icon(if (isDark) Icons.Default.LightMode else Icons.Default.DarkMode, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isDark) "Switch to Light Theme" else "Switch to Dark Theme")
                }
                TextButton(onGit) {
                    Icon(Icons.Default.Upload, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Clone GitHub Repo")
                }
                TextButton(onBuildApk) {
                    Icon(Icons.Default.Android, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Build APK in Cloud")
                }
                TextButton(onSettings) {
                    Icon(Icons.Default.Settings, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Settings")
                }
            }
        },
        confirmButton = {}
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceControlDialog(
    dirtyFiles: List<String>,
    allFilesCount: Int,
    onCommit: (String) -> Unit,
    onClone: () -> Unit,
    onDismiss: () -> Unit
) {
    var commitMessage by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AccountTree, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text("Source Control (Git)", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CallSplit, null, tint = Color(0xFF81C784), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Branch: main", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("$allFilesCount files tracked", fontSize = 11.sp, color = Color.Gray)
                    }
                }

                if (dirtyFiles.isNotEmpty()) {
                    Text("Modified files (${dirtyFiles.size}):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    dirtyFiles.forEach { name ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Edit, null, tint = Color(0xFFE8C46B), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(name, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            Spacer(Modifier.width(4.dp))
                            Text("M", color = Color(0xFFE8C46B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Text("✓ Working tree clean (all files saved)", fontSize = 12.sp, color = Color(0xFF81C784))
                }

                OutlinedTextField(
                    value = commitMessage,
                    onValueChange = { commitMessage = it },
                    placeholder = { Text("Commit message (e.g. feat: update algorithm)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onClone) {
                        Icon(Icons.Default.Upload, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clone Repo", fontSize = 11.sp)
                    }
                    Button(
                        onClick = {
                            if (commitMessage.isNotBlank()) onCommit(commitMessage)
                        },
                        enabled = commitMessage.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Icon(Icons.Default.Check, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Commit")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickOpenDialog(
    allFiles: List<WorkspaceFile>,
    onFileSelected: (WorkspaceFile) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, allFiles) {
        val nonDirs = allFiles.filter { !it.isDirectory }
        if (query.isBlank()) nonDirs
        else nonDirs.filter { it.name.contains(query, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text("Quick Open File", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search files by name...") },
                    leadingIcon = { Icon(Icons.Default.Search, null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )
                Spacer(Modifier.height(8.dp))
                if (filtered.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text("No matching files found", color = Color.Gray, fontSize = 13.sp)
                    }
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(filtered.size) { idx ->
                            val file = filtered[idx]
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onFileSelected(file) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Description,
                                        contentDescription = null,
                                        tint = Color(0xFF4CAF50),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        file.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

private data class GithubRepo(
    val name: String,
    val fullName: String,
    val cloneUrl: String,
    val defaultBranch: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GitDialog(
    onSearch: suspend (String) -> List<GithubRepo>,
    onClone: (GithubRepo) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<GithubRepo>()) }
    var selected by remember { mutableStateOf<GithubRepo?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clone GitHub Repo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; selected = null },
                        modifier = Modifier.weight(1f),
                        label = { Text("Search repositories") },
                        singleLine = true
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = query.isNotBlank() && !loading,
                        onClick = {
                            loading = true
                            scope.launch {
                                results = runCatching { onSearch(query) }.getOrDefault(emptyList())
                                loading = false
                            }
                        }
                    ) {
                        if (loading) CircularProgressIndicator(Modifier.size(16.dp))
                        else Text("Search")
                    }
                }
                results.forEach { repo ->
                    ListItem(
                        headlineContent = { Text(repo.fullName) },
                        supportingContent = { Text(repo.defaultBranch) },
                        leadingContent = {
                            RadioButton(selected = repo == selected, onClick = { selected = repo })
                        },
                        modifier = Modifier.clickable { selected = repo }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { selected?.let(onClone) },
                enabled = selected != null && !loading
            ) { Text("Clone") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}

private fun searchGithub(query: String): List<GithubRepo> {
    val encoded = java.net.URLEncoder.encode(query.trim(), "UTF-8")
    val conn = URL("https://api.github.com/search/repositories?q=$encoded&sort=stars&per_page=20")
        .openConnection() as HttpURLConnection
    conn.requestMethod = "GET"
    conn.setRequestProperty("Accept", "application/vnd.github+json")
    conn.connectTimeout = 10_000
    conn.readTimeout = 10_000
    return conn.inputStream.bufferedReader().use { reader ->
        val items = JSONObject(reader.readText()).getJSONArray("items")
        (0 until items.length()).map { i ->
            val item = items.getJSONObject(i)
            GithubRepo(
                item.getString("name"),
                item.getString("full_name"),
                item.getString("clone_url"),
                item.optString("default_branch", "main")
            )
        }
    }.also { conn.disconnect() }
}

private fun cloneGithub(repo: GithubRepo, store: WorkspaceStore): String {
    val branch = java.net.URLEncoder.encode(repo.defaultBranch, "UTF-8")
    val conn = URL("https://codeload.github.com/${repo.fullName}/zip/refs/heads/$branch")
        .openConnection() as HttpURLConnection
    conn.connectTimeout = 15_000
    conn.readTimeout = 60_000
    val count = ZipInputStream(BufferedInputStream(conn.inputStream)).use { zip ->
        var imported = 0
        var entry = zip.nextEntry
        while (entry != null) {
            if (!entry.isDirectory && !entry.name.contains("..")) {
                val relative = entry.name.substringAfter('/', entry.name)
                if (relative.isNotBlank()) {
                    store.importFile(relative, zip.readBytes().toString(Charsets.UTF_8))
                    imported++
                }
            }
            zip.closeEntry()
            entry = zip.nextEntry
        }
        imported
    }
    conn.disconnect()
    return "Cloned ${repo.fullName} (${repo.defaultBranch})\n$count files imported."
}

private val languageExtensions = linkedMapOf(
    "Python" to ".py", "JavaScript" to ".js", "TypeScript" to ".ts", "Kotlin" to ".kt",
    "Java" to ".java", "C" to ".c", "C++" to ".cpp", "C#" to ".cs", "Go" to ".go",
    "Rust" to ".rs", "Ruby" to ".rb", "PHP" to ".php", "Swift" to ".swift",
    "Dart" to ".dart", "Lua" to ".lua", "R" to ".r", "Scala" to ".scala",
    "Groovy" to ".groovy", "Perl" to ".pl", "Haskell" to ".hs", "Elixir" to ".ex",
    "HTML" to ".html", "CSS" to ".css", "SCSS" to ".scss", "XML" to ".xml",
    "JSON" to ".json", "YAML" to ".yaml", "TOML" to ".toml", "Markdown" to ".md",
    "SQL" to ".sql", "GraphQL" to ".graphql", "Shell" to ".sh", "PowerShell" to ".ps1",
    "Batch" to ".bat", "Makefile" to ".mk", "Dockerfile" to ".dockerfile",
    "Text" to ".txt"
)

private fun starterContent(type: String) = when (type) {
    "Kotlin" -> "fun main() {\n    println(\"Hello, World!\")\n}\n"
    "Java" -> "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello, World!\");\n    }\n}\n"
    "Python" -> "def main():\n    print(\"Hello, World!\")\n\nif __name__ == \"__main__\":\n    main()\n"
    "JavaScript" -> "function main() {\n    console.log(\"Hello, World!\");\n}\n\nmain();\n"
    "TypeScript" -> "function main(): void {\n    console.log(\"Hello, World!\");\n}\n\nmain();\n"
    "HTML" -> "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n    <meta charset=\"UTF-8\">\n    <title>Document</title>\n</head>\n<body>\n    <h1>Hello, World!</h1>\n</body>\n</html>\n"
    "CSS" -> "body {\n    font-family: sans-serif;\n    margin: 0;\n    padding: 16px;\n}\n"
    "Go" -> "package main\n\nimport \"fmt\"\n\nfunc main() {\n    fmt.Println(\"Hello, World!\")\n}\n"
    "Rust" -> "fn main() {\n    println!(\"Hello, World!\");\n}\n"
    "C" -> "#include <stdio.h>\n\nint main() {\n    printf(\"Hello, World!\\n\");\n    return 0;\n}\n"
    "C++" -> "#include <iostream>\n\nint main() {\n    std::cout << \"Hello, World!\" << std::endl;\n    return 0;\n}\n"
    "Shell" -> "#!/bin/sh\necho \"Hello, World!\"\n"
    "SQL" -> "-- Sample query\nSELECT 'Hello, World!' AS greeting;\n"
    "JSON" -> "{\n    \"name\": \"example\",\n    \"version\": \"1.0.0\"\n}\n"
    "YAML" -> "name: example\nversion: \"1.0.0\"\n"
    "Markdown" -> "# Hello, World!\n\nThis is a Markdown document.\n"
    else -> ""
}
