package com.pocketide.app.viewmodel

import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.pocketide.app.data.settings.SettingsStore

class SettingsViewModel(private val store: SettingsStore) : ViewModel() {

    val darkThemeState: MutableState<Boolean> = mutableStateOf(store.darkTheme)
    val themePresetState: MutableState<String> = mutableStateOf(store.themePreset)
    val sidebarPositionState: MutableState<String> = mutableStateOf(store.sidebarPosition)
    val symbolBarModeState: MutableState<String> = mutableStateOf(store.symbolBarMode)
    val showStatusBarState: MutableState<Boolean> = mutableStateOf(store.showStatusBar)
    val showLineNumbersState: MutableState<Boolean> = mutableStateOf(store.showLineNumbers)
    val fontSizeState: MutableFloatState = mutableFloatStateOf(store.fontSize)
    val softWrapState: MutableState<Boolean> = mutableStateOf(store.softWrap)
    val tabWidthState: MutableIntState = mutableIntStateOf(store.tabWidth)
    val aiBaseUrlState: MutableState<String> = mutableStateOf(store.aiBaseUrl)
    val aiRequestPathState: MutableState<String> = mutableStateOf(store.aiRequestPath)
    val aiModelState: MutableState<String> = mutableStateOf(store.aiModel)
    val aiProviderPresetState: MutableState<String> = mutableStateOf(store.aiProviderPreset)
    val aiCustomBodyTemplateState: MutableState<String> = mutableStateOf(store.aiCustomBodyTemplate)
    val aiCustomResponsePathState: MutableState<String> = mutableStateOf(store.aiCustomResponsePath)
    val cloudApkBuildsEnabledState: MutableState<Boolean> = mutableStateOf(store.cloudApkBuildsEnabled)
    val githubBuildRepositoryState: MutableState<String> = mutableStateOf(store.githubBuildRepository)
    val githubBuildBranchState: MutableState<String> = mutableStateOf(store.githubBuildBranch)

    fun setDarkTheme(v: Boolean) { darkThemeState.value = v; store.darkTheme = v }
    fun setThemePreset(v: String) {
        themePresetState.value = v
        store.themePreset = v
        val isDark = when (v) {
            "github", "eclipse" -> false
            else -> true
        }
        setDarkTheme(isDark)
    }
    fun setSidebarPosition(v: String) { sidebarPositionState.value = v; store.sidebarPosition = v }
    fun setSymbolBarMode(v: String) { symbolBarModeState.value = v; store.symbolBarMode = v }
    fun setShowStatusBar(v: Boolean) { showStatusBarState.value = v; store.showStatusBar = v }
    fun setShowLineNumbers(v: Boolean) { showLineNumbersState.value = v; store.showLineNumbers = v }
    fun setFontSize(v: Float) { fontSizeState.floatValue = v; store.fontSize = v }
    fun setSoftWrap(v: Boolean) { softWrapState.value = v; store.softWrap = v }
    fun setTabWidth(v: Int) { tabWidthState.intValue = v; store.tabWidth = v }
    fun setAiBaseUrl(v: String) { aiBaseUrlState.value = v; store.aiBaseUrl = v }
    fun setAiRequestPath(v: String) { aiRequestPathState.value = v; store.aiRequestPath = v }
    fun setAiModel(v: String) { aiModelState.value = v; store.aiModel = v }

    fun setAiProviderPreset(v: String) {
        aiProviderPresetState.value = v
        store.aiProviderPreset = v
        when (v) {
            "free" -> {
                setAiBaseUrl("https://text.pollinations.ai")
                setAiRequestPath("/")
                setAiModel("openai")
            }
            "github" -> {
                setAiBaseUrl("https://models.inference.ai.azure.com")
                setAiRequestPath("/chat/completions")
                setAiModel("gpt-4o-mini")
            }
            "groq" -> {
                setAiBaseUrl("https://api.groq.com/openai")
                setAiRequestPath("/v1/chat/completions")
                setAiModel("llama-3.3-70b-versatile")
            }
            "gemini" -> {
                setAiBaseUrl("https://generativelanguage.googleapis.com/v1beta/openai")
                setAiRequestPath("/chat/completions")
                setAiModel("gemini-1.5-flash")
            }
            "openrouter" -> {
                setAiBaseUrl("https://openrouter.ai/api")
                setAiRequestPath("/v1/chat/completions")
                setAiModel("meta-llama/llama-3.2-3b-instruct:free")
            }
            "openai" -> {
                setAiBaseUrl("https://api.openai.com")
                setAiRequestPath("/v1/chat/completions")
                setAiModel("gpt-4o-mini")
            }
            "anthropic" -> {
                setAiBaseUrl("https://api.anthropic.com")
                setAiRequestPath("/v1/messages")
                setAiModel("claude-3-5-sonnet-20241022")
            }
            "ollama" -> {
                setAiBaseUrl("http://10.0.2.2:11434")
                setAiRequestPath("/api/chat")
                setAiModel("llama3")
            }
        }
    }

    fun setAiCustomBodyTemplate(v: String) { aiCustomBodyTemplateState.value = v; store.aiCustomBodyTemplate = v }
    fun setAiCustomResponsePath(v: String) { aiCustomResponsePathState.value = v; store.aiCustomResponsePath = v }
    fun setCloudApkBuildsEnabled(v: Boolean) { cloudApkBuildsEnabledState.value = v; store.cloudApkBuildsEnabled = v }
    fun setGithubBuildRepository(v: String) { githubBuildRepositoryState.value = v; store.githubBuildRepository = v }
    fun setGithubBuildBranch(v: String) { githubBuildBranchState.value = v; store.githubBuildBranch = v }
}
