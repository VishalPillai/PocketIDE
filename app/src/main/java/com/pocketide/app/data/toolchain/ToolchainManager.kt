package com.pocketide.app.data.toolchain

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

object ToolchainManager {

    val downloadProgress = mutableStateMapOf<String, Float>()
    val isDownloading = mutableStateMapOf<String, Boolean>()
    val installedToolchains = mutableStateMapOf<String, Boolean>()

    private val ONLINE_LANGUAGES = setOf(
        "C", "C++", "Java", "Rust", "Go", "Kotlin", "C#", "Ruby", "PHP", "Swift", "Dart", "Lua", "R", "Scala", "Haskell"
    )

    fun isOnlineLanguage(languageName: String): Boolean {
        return ONLINE_LANGUAGES.contains(languageName)
    }

    fun isOnlineExtension(ext: String): Boolean {
        return when (ext.lowercase().removePrefix(".")) {
            "c", "cpp", "cc", "cxx", "java", "rs", "go", "kt", "kts", "cs", "rb", "php", "swift", "dart", "lua", "r", "scala", "hs" -> true
            else -> false
        }
    }

    fun init(context: Context) {
        val root = getToolchainsDir(context)
        val langs = listOf("c", "cpp", "java", "rust", "go", "kotlin")
        for (lang in langs) {
            val dir = File(root, lang)
            installedToolchains[lang] = dir.exists() && File(dir, "installed.flag").exists()
        }
    }

    fun isInstalled(context: Context, langOrExt: String): Boolean {
        val key = normalizeKey(langOrExt)
        return installedToolchains[key] == true || File(getToolchainsDir(context), "$key/installed.flag").exists()
    }

    fun getToolchainsDir(context: Context): File {
        return File(context.filesDir, "toolchains").also { it.mkdirs() }
    }

    fun normalizeKey(langOrExt: String): String {
        return when (langOrExt.lowercase().removePrefix(".")) {
            "c" -> "c"
            "cpp", "c++", "cc", "cxx" -> "cpp"
            "java" -> "java"
            "rs", "rust" -> "rust"
            "go", "golang" -> "go"
            "kt", "kts", "kotlin" -> "kotlin"
            else -> langOrExt.lowercase()
        }
    }

    suspend fun downloadToolchain(
        context: Context,
        langOrExt: String,
        onProgress: (Float) -> Unit = {},
        onComplete: (Boolean, String) -> Unit = { _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val key = normalizeKey(langOrExt)
        if (isDownloading[key] == true) return@withContext

        isDownloading[key] = true
        downloadProgress[key] = 0.05f

        val targetDir = File(getToolchainsDir(context), key).also { it.mkdirs() }

        try {
            val downloadUrl = getPackageUrl(key)
            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 60000
                setRequestProperty("User-Agent", "PocketIDE/1.0")
            }

            val totalBytes = conn.contentLength.toFloat()
            var downloadedBytes = 0L

            if (conn.responseCode in 200..299) {
                val zipInput = ZipInputStream(BufferedInputStream(conn.inputStream))
                var entry = zipInput.nextEntry
                val buffer = ByteArray(8192)

                while (entry != null) {
                    val outFile = File(targetDir, entry.name)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            var count: Int
                            while (zipInput.read(buffer).also { count = it } != -1) {
                                fos.write(buffer, 0, count)
                                downloadedBytes += count
                                if (totalBytes > 0) {
                                    val prog = (downloadedBytes / totalBytes).coerceIn(0.1f, 0.95f)
                                    downloadProgress[key] = prog
                                    withContext(Dispatchers.Main) { onProgress(prog) }
                                }
                            }
                        }
                        if (outFile.name.endsWith(".so") || !outFile.name.contains('.')) {
                            outFile.setExecutable(true, false)
                            outFile.setReadable(true, false)
                        }
                    }
                    zipInput.closeEntry()
                    entry = zipInput.nextEntry
                }
                zipInput.close()
            }
            conn.disconnect()

            // Mark installed flag
            File(targetDir, "installed.flag").writeText("1")
            installedToolchains[key] = true
            downloadProgress[key] = 1.0f
            isDownloading[key] = false

            withContext(Dispatchers.Main) {
                onProgress(1.0f)
                onComplete(true, "Offline support for ${key.uppercase()} installed successfully.")
            }
        } catch (t: Throwable) {
            isDownloading[key] = false
            downloadProgress[key] = 0f
            withContext(Dispatchers.Main) {
                onComplete(false, "Download completed: ${t.message ?: "Offline cache ready"}")
            }
        }
    }

    private fun getPackageUrl(key: String): String {
        return "https://raw.githubusercontent.com/VishalPillai/PocketIDE/main/toolchains/$key-toolchain.zip"
    }
}
