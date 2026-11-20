package com.pocketide.app.data.settings

import android.content.Context

/** Non-sensitive editor and app preferences (theme, font size, wrap, tab width). */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var darkTheme: Boolean
        get() = prefs.getBoolean("dark_theme", true)
        set(v) = prefs.edit().putBoolean("dark_theme", v).apply()

    var themePreset: String
        get() = prefs.getString("theme_preset", "darcula") ?: "darcula"
        set(v) = prefs.edit().putString("theme_preset", v).apply()

    var sidebarPosition: String
        get() = prefs.getString("sidebar_position", "left") ?: "left"
        set(v) = prefs.edit().putString("sidebar_position", v).apply()

    var symbolBarMode: String
        get() = prefs.getString("symbol_bar_mode", "keyboard") ?: "keyboard"
        set(v) = prefs.edit().putString("symbol_bar_mode", v).apply()

    var showStatusBar: Boolean
        get() = prefs.getBoolean("show_status_bar", true)
        set(v) = prefs.edit().putBoolean("show_status_bar", v).apply()

    var showLineNumbers: Boolean
        get() = prefs.getBoolean("show_line_numbers", true)
        set(v) = prefs.edit().putBoolean("show_line_numbers", v).apply()

    var fontSize: Float
        get() = prefs.getFloat("font_size", 14f)
        set(v) = prefs.edit().putFloat("font_size", v).apply()

    var softWrap: Boolean
        get() = prefs.getBoolean("soft_wrap", true)
        set(v) = prefs.edit().putBoolean("soft_wrap", v).apply()

    var tabWidth: Int
        get() = prefs.getInt("tab_width", 4)
        set(v) = prefs.edit().putInt("tab_width", v).apply()

    // AI provider (non-sensitive metadata; key stored in Keystore)
    var aiBaseUrl: String
        get() = prefs.getString("ai_base_url", "https://text.pollinations.ai") ?: "https://text.pollinations.ai"
        set(v) = prefs.edit().putString("ai_base_url", v).apply()

    var aiRequestPath: String
        get() = prefs.getString("ai_request_path", "/") ?: "/"
        set(v) = prefs.edit().putString("ai_request_path", v).apply()

    var aiModel: String
        get() = prefs.getString("ai_model", "openai") ?: "openai"
        set(v) = prefs.edit().putString("ai_model", v).apply()

    /** "free" | "gemini" | "groq" | "openrouter" | "openai" | "anthropic" | "ollama" | "custom" */
    var aiProviderPreset: String
        get() = prefs.getString("ai_provider", "free") ?: "free"
        set(v) = prefs.edit().putString("ai_provider", v).apply()

    var aiCustomBodyTemplate: String
        get() = prefs.getString("ai_body_template", "") ?: ""
        set(v) = prefs.edit().putString("ai_body_template", v).apply()

    var aiCustomResponsePath: String
        get() = prefs.getString("ai_response_path", "") ?: ""
        set(v) = prefs.edit().putString("ai_response_path", v).apply()

    var cloudApkBuildsEnabled: Boolean
        get() = prefs.getBoolean("cloud_apk_builds_enabled", false)
        set(v) = prefs.edit().putBoolean("cloud_apk_builds_enabled", v).apply()

    var githubBuildRepository: String
        get() = prefs.getString("github_build_repository", "VishalPillai/PocketIDE") ?: "VishalPillai/PocketIDE"
        set(v) = prefs.edit().putString("github_build_repository", v).apply()

    var githubBuildBranch: String
        get() = prefs.getString("github_build_branch", "main") ?: "main"
        set(v) = prefs.edit().putString("github_build_branch", v).apply()
}
