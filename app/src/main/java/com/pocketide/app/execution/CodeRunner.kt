package com.pocketide.app.execution

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.system.measureTimeMillis

data class ExecutionResult(
    val title: String,
    val output: String,
    val error: String = "",
    val exitCode: Int = 0,
    val durationMs: Long = 0,
    val isHtmlPreview: Boolean = false,
    val htmlContent: String = ""
)

open class LiveRunnerCallback(
    val onStdoutChunk: (String) -> Unit = {},
    val onStderrChunk: (String) -> Unit = {},
    val onInputNeeded: (String) -> String = { "" },
    val onGuiChunk: (String, String) -> Unit = { _, _ -> }
) {
    open fun onStdout(text: String) {
        onStdoutChunk(text)
    }

    open fun onStderr(text: String) {
        onStderrChunk(text)
    }

    open fun onInputRequest(prompt: String): String {
        return onInputNeeded(prompt)
    }

    open fun onGui(urlOrHtml: String, title: String) {
        onGuiChunk(urlOrHtml, title)
    }
}

object CodeRunner {

    suspend fun runCode(
        context: Context,
        fileName: String,
        source: String,
        stdinInput: String = "",
        callback: LiveRunnerCallback? = null
    ): ExecutionResult = withContext(Dispatchers.IO) {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val startTime = System.currentTimeMillis()

        when (ext) {
            "html", "htm" -> {
                ExecutionResult(
                    title = "Web Preview - $fileName",
                    output = "HTML preview ready",
                    isHtmlPreview = true,
                    htmlContent = source,
                    durationMs = System.currentTimeMillis() - startTime
                )
            }

            "py" -> runPython(source, fileName, stdinInput, callback)

            "sh", "bash" -> runShell(context, source, fileName, stdinInput, callback)

            "js", "mjs" -> runJavaScript(context, source, fileName, callback)

            "c" -> runOneCompiler(fileName, source, stdinInput, "c", "main.c", "C (GCC)", callback) {
                runRemoteCompiler(fileName, source, stdinInput, "cg142", "C (GCC 14.2)", callback, userArgs = "-O2")
            }

            "cpp", "cc", "cxx" -> runOneCompiler(fileName, source, stdinInput, "cpp", "main.cpp", "C++ (G++)", callback) {
                runRemoteCompiler(fileName, source, stdinInput, "g142", "C++ (G++ 14.2)", callback, userArgs = "-O2")
            }

            "cs" -> runOneCompiler(fileName, source, stdinInput, "csharp", "Program.cs", "C# (.NET)", callback)

            "kt", "kts" -> runOneCompiler(fileName, source, stdinInput, "kotlin", "Main.kt", "Kotlin", callback)

            "rs" -> runOneCompiler(fileName, source, stdinInput, "rust", "main.rs", "Rust (rustc)", callback) {
                runRemoteCompiler(fileName, source, stdinInput, "r1800", "Rust (rustc 1.80)", callback, userArgs = "-O")
            }

            "java" -> runOneCompiler(fileName, source, stdinInput, "java", "Main.java", "Java (OpenJDK)", callback) {
                val processedSource = source.replaceFirst(Regex("\\bpublic\\s+class\\b"), "class")
                runRemoteCompiler(fileName, processedSource, stdinInput, "java2100", "Java (OpenJDK 21)", callback, userArgs = "")
            }

            "go" -> runOneCompiler(fileName, source, stdinInput, "go", "main.go", "Go", callback)

            "ts" -> runOneCompiler(fileName, source, stdinInput, "typescript", "main.ts", "TypeScript", callback)

            "rb" -> runOneCompiler(fileName, source, stdinInput, "ruby", "main.rb", "Ruby", callback)

            "php" -> runOneCompiler(fileName, source, stdinInput, "php", "main.php", "PHP", callback)

            "swift" -> runOneCompiler(fileName, source, stdinInput, "swift", "main.swift", "Swift", callback)

            "dart" -> runOneCompiler(fileName, source, stdinInput, "dart", "main.dart", "Dart", callback)

            "lua" -> runOneCompiler(fileName, source, stdinInput, "lua", "main.lua", "Lua", callback)

            "r" -> runOneCompiler(fileName, source, stdinInput, "r", "main.r", "R", callback)

            "scala" -> runOneCompiler(fileName, source, stdinInput, "scala", "Main.scala", "Scala", callback)

            "groovy" -> runOneCompiler(fileName, source, stdinInput, "groovy", "main.groovy", "Groovy", callback)

            "pl" -> runOneCompiler(fileName, source, stdinInput, "perl", "main.pl", "Perl", callback)

            "hs" -> runOneCompiler(fileName, source, stdinInput, "haskell", "main.hs", "Haskell", callback)

            "ex", "exs" -> runOneCompiler(fileName, source, stdinInput, "elixir", "main.exs", "Elixir", callback)

            "sql" -> runOneCompiler(fileName, source, stdinInput, "sqlite", "main.sql", "SQL (SQLite)", callback)

            "md" -> {
                ExecutionResult(
                    title = "Markdown Preview - $fileName",
                    output = "Markdown preview ready",
                    isHtmlPreview = true,
                    htmlContent = """
                        <!DOCTYPE html>
                        <html>
                        <head>
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <style>
                        body { font-family: -apple-system, sans-serif; padding: 16px; background: #1e1e1e; color: #d4d4d4; line-height: 1.6; }
                        pre { background: #252526; padding: 12px; border-radius: 6px; overflow-x: auto; }
                        code { font-family: monospace; color: #4CAF50; }
                        h1, h2, h3 { color: #ffffff; border-bottom: 1px solid #333333; padding-bottom: 6px; }
                        </style>
                        <script src="https://cdn.jsdelivr.net/npm/marked/marked.min.js"></script>
                        </head>
                        <body>
                        <div id="content"></div>
                        <script>
                        const raw = ${JSONObject.quote(source)};
                        if (window.marked) {
                            document.getElementById('content').innerHTML = marked.parse(raw);
                        } else {
                            document.getElementById('content').innerHTML = '<pre>' + raw + '</pre>';
                        }
                        </script>
                        </body>
                        </html>
                    """.trimIndent(),
                    durationMs = System.currentTimeMillis() - startTime
                )
            }

            "json" -> {
                try {
                    val formatted = if (source.trim().startsWith("[")) {
                        JSONArray(source).toString(2)
                    } else {
                        JSONObject(source).toString(2)
                    }
                    ExecutionResult(
                        title = "JSON Validator - $fileName",
                        output = "✓ Valid JSON format:\n\n$formatted",
                        exitCode = 0,
                        durationMs = System.currentTimeMillis() - startTime
                    )
                } catch (e: Exception) {
                    ExecutionResult(
                        title = "JSON Validator - $fileName",
                        output = "",
                        error = "JSON Syntax Error: ${e.message}",
                        exitCode = 1,
                        durationMs = System.currentTimeMillis() - startTime
                    )
                }
            }

            else -> {
                // For other files, try running as shell or return file info
                if (source.startsWith("#!")) {
                    runShell(context, source, fileName, stdinInput, callback)
                } else {
                    val info = "Source file ($fileName) - ${source.lines().size} lines, ${source.length} chars.\nNo standalone interpreter or compiler configured on device for .$ext files."
                    callback?.onStdout(info)
                    ExecutionResult(
                        title = "Runner - $fileName",
                        output = info,
                        exitCode = 0,
                        durationMs = System.currentTimeMillis() - startTime
                    )
                }
            }
        }
    }

    private fun runOneCompiler(
        fileName: String,
        source: String,
        stdinInput: String,
        language: String,
        defaultFileName: String,
        title: String,
        callback: LiveRunnerCallback?,
        fallback: (() -> ExecutionResult)? = null
    ): ExecutionResult {
        val startTime = System.currentTimeMillis()
        callback?.onStdout("Compiling and running $fileName ($title)...\n\n")

        return try {
            val url = URL("https://onecompiler.com/api/code/exec")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 25000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("User-Agent", "Mozilla/5.0")
                doOutput = true
            }

            val payload = JSONObject().apply {
                put("name", language.replaceFirstChar { it.uppercase() })
                put("title", "$title Program")
                put("version", "latest")
                put("mode", language)
                put("description", JSONObject.NULL)
                put("extension", fileName.substringAfterLast('.', "txt"))
                put("language", language)
                put("properties", JSONObject().apply {
                    put("language", language)
                    put("stdin", stdinInput)
                    put("files", JSONArray().apply {
                        put(JSONObject().apply {
                            put("name", defaultFileName)
                            put("content", source)
                        })
                    })
                })
            }

            conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }

            val status = conn.responseCode
            val responseText = if (status in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            }
            conn.disconnect()

            if (status !in 200..299 || responseText.isBlank()) {
                if (fallback != null) {
                    return fallback()
                }
                val err = "Execution service returned HTTP $status. Please check your internet connection."
                callback?.onStderr(err)
                return ExecutionResult(
                    title = "$title - $fileName",
                    output = "",
                    error = err,
                    exitCode = 1,
                    durationMs = System.currentTimeMillis() - startTime
                )
            }

            val json = JSONObject(responseText)
            val stdout = json.optString("stdout", "")
            val stderr = json.optString("stderr", "")
            val exception = json.optString("exception", "")

            if (stdout.isNotEmpty() && stdout != "null") {
                callback?.onStdout(stdout)
            }

            val errBuilder = StringBuilder()
            if (stderr.isNotEmpty() && stderr != "null") errBuilder.append(stderr)
            if (exception.isNotEmpty() && exception != "null") {
                if (errBuilder.isNotEmpty()) errBuilder.appendLine()
                errBuilder.append(exception)
            }

            if (errBuilder.isNotEmpty()) {
                callback?.onStderr(errBuilder.toString())
            }

            val exitCode = if (errBuilder.isNotBlank() && (stdout.isBlank() || stdout == "null")) 1 else 0

            ExecutionResult(
                title = "$title - $fileName",
                output = if (stdout == "null") "" else stdout.trimEnd(),
                error = errBuilder.toString().trimEnd(),
                exitCode = exitCode,
                durationMs = System.currentTimeMillis() - startTime
            )
        } catch (t: Throwable) {
            if (fallback != null) {
                return fallback()
            }
            val err = "Execution error: ${t.message ?: t.toString()}\n(Note: $title execution requires an active internet connection)"
            callback?.onStderr(err)
            ExecutionResult(
                title = "$title - $fileName",
                output = "",
                error = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - startTime
            )
        }
    }

    private fun runRemoteCompiler(
        fileName: String,
        source: String,
        stdinInput: String,
        compilerId: String,
        compilerTitle: String,
        callback: LiveRunnerCallback?,
        userArgs: String = ""
    ): ExecutionResult {
        val startTime = System.currentTimeMillis()
        callback?.onStdout("Compiling and running $fileName ($compilerTitle)...\n\n")

        return try {
            val url = URL("https://godbolt.org/api/compiler/$compilerId/compile")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15000
                readTimeout = 25000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "PocketIDE/1.0")
                doOutput = true
            }

            val payload = JSONObject().apply {
                put("source", source)
                put("options", JSONObject().apply {
                    put("userArguments", userArgs)
                    put("executeParameters", JSONObject().apply {
                        put("args", JSONArray())
                        put("stdin", stdinInput)
                    })
                    put("compilerOptions", JSONObject().apply {
                        put("executorRequest", true)
                    })
                    put("filters", JSONObject().apply {
                        put("execute", true)
                    })
                })
            }

            conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }

            val status = conn.responseCode
            val responseText = if (status in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            }
            conn.disconnect()

            if (status !in 200..299 || responseText.isBlank()) {
                val err = "Compiler returned HTTP $status. Please check your internet connection."
                callback?.onStderr(err)
                return ExecutionResult(
                    title = "$compilerTitle - $fileName",
                    output = "",
                    error = err,
                    exitCode = 1,
                    durationMs = System.currentTimeMillis() - startTime
                )
            }

            val json = JSONObject(responseText)
            val buildResult = json.optJSONObject("buildResult")
            val buildCode = buildResult?.optInt("code", 0) ?: 0
            val buildStderr = buildResult?.optJSONArray("stderr")

            val compilerErrors = StringBuilder()
            if (buildStderr != null) {
                for (i in 0 until buildStderr.length()) {
                    val line = buildStderr.optJSONObject(i)?.optString("text", "") ?: ""
                    if (line.isNotEmpty()) compilerErrors.appendLine(line)
                }
            }

            if (buildCode != 0) {
                val errText = compilerErrors.toString().ifBlank { "Compilation error (exit code $buildCode)" }
                callback?.onStderr(errText)
                return ExecutionResult(
                    title = "$compilerTitle - $fileName",
                    output = "",
                    error = errText,
                    exitCode = buildCode,
                    durationMs = System.currentTimeMillis() - startTime
                )
            }

            val execResult = json.optJSONObject("execResult") ?: buildResult?.optJSONObject("execResult")
            val execCode = execResult?.optInt("code", 0) ?: json.optInt("code", 0)
            val execStdout = execResult?.optJSONArray("stdout") ?: json.optJSONArray("stdout")
            val execStderr = execResult?.optJSONArray("stderr") ?: json.optJSONArray("stderr")

            val stdoutBuilder = StringBuilder()
            if (execStdout != null) {
                for (i in 0 until execStdout.length()) {
                    val line = execStdout.optJSONObject(i)?.optString("text", "") ?: ""
                    stdoutBuilder.appendLine(line)
                    callback?.onStdout(line + "\n")
                }
            }

            val stderrBuilder = StringBuilder()
            if (compilerErrors.isNotEmpty()) stderrBuilder.append(compilerErrors)
            if (execStderr != null) {
                for (i in 0 until execStderr.length()) {
                    val line = execStderr.optJSONObject(i)?.optString("text", "") ?: ""
                    stderrBuilder.appendLine(line)
                    callback?.onStderr(line + "\n")
                }
            }

            ExecutionResult(
                title = "$compilerTitle - $fileName",
                output = stdoutBuilder.toString().trimEnd(),
                error = stderrBuilder.toString().trimEnd(),
                exitCode = execCode,
                durationMs = System.currentTimeMillis() - startTime
            )
        } catch (t: Throwable) {
            val err = "Compiler connection error: ${t.message ?: t.toString()}\n(Note: C/C++/Rust/Java/Go compilation requires an active internet connection)"
            callback?.onStderr(err)
            ExecutionResult(
                title = "$compilerTitle - $fileName",
                output = "",
                error = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - startTime
            )
        }
    }

    private fun runPython(
        source: String,
        fileName: String,
        stdinInput: String,
        callback: LiveRunnerCallback? = null
    ): ExecutionResult {
        val duration: Long
        return try {
            var res: ExecutionResult
            duration = measureTimeMillis {
                val py = Python.getInstance()
                val module = py.getModule("pocketide_runner")
                val resultObj: PyObject = if (callback != null) {
                    module.callAttr("run_source", source, callback, stdinInput)
                } else {
                    module.callAttr("run_source", source, null, stdinInput)
                }
                val map = resultObj.asMap() as Map<String, PyObject>
                val stdout = map["stdout"]?.toString().orEmpty()
                val stderr = map["stderr"]?.toString().orEmpty()
                val code = map["exit_code"]?.toInt() ?: 0
                val isGui = map["is_gui"]?.toBoolean() ?: false
                val htmlContent = map["html_content"]?.toString().orEmpty()
                res = ExecutionResult(
                    title = if (isGui) "Python GUI - $fileName" else "Python 3 - $fileName",
                    output = stdout,
                    error = stderr,
                    exitCode = code,
                    isHtmlPreview = isGui,
                    htmlContent = htmlContent
                )
            }
            res.copy(durationMs = duration)
        } catch (t: Throwable) {
            val err = t.message ?: t.stackTraceToString()
            callback?.onStderr(err)
            ExecutionResult(
                title = "Python 3 - $fileName",
                output = "",
                error = err,
                exitCode = 1
            )
        }
    }

    private fun runShell(
        context: Context,
        source: String,
        fileName: String,
        stdinInput: String = "",
        callback: LiveRunnerCallback? = null
    ): ExecutionResult {
        val startTime = System.currentTimeMillis()
        return try {
            val cacheDir = File(context.cacheDir, "shell_exec").also { it.mkdirs() }
            val scriptFile = File(cacheDir, fileName).also {
                it.writeText(source)
                it.setExecutable(true)
            }

            val process = ProcessBuilder("/system/bin/sh", scriptFile.absolutePath)
                .directory(cacheDir)
                .redirectErrorStream(false)
                .start()

            if (stdinInput.isNotEmpty()) {
                process.outputStream.bufferedWriter().use {
                    it.write(stdinInput)
                    it.newLine()
                    it.flush()
                }
            }

            val stdoutBuilder = StringBuilder()
            val stderrBuilder = StringBuilder()

            val stdoutThread = Thread {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        stdoutBuilder.appendLine(line)
                        callback?.onStdout(line + "\n")
                    }
                }
            }.apply { start() }

            val stderrThread = Thread {
                process.errorStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        stderrBuilder.appendLine(line)
                        callback?.onStderr(line + "\n")
                    }
                }
            }.apply { start() }

            val exitCode = process.waitFor()
            stdoutThread.join()
            stderrThread.join()

            scriptFile.delete()

            ExecutionResult(
                title = "Shell - $fileName",
                output = stdoutBuilder.toString().trimEnd(),
                error = stderrBuilder.toString().trimEnd(),
                exitCode = exitCode,
                durationMs = System.currentTimeMillis() - startTime
            )
        } catch (t: Throwable) {
            val err = t.message ?: t.stackTraceToString()
            callback?.onStderr(err)
            ExecutionResult(
                title = "Shell - $fileName",
                output = "",
                error = err,
                exitCode = 1,
                durationMs = System.currentTimeMillis() - startTime
            )
        }
    }

    private suspend fun runJavaScript(
        context: Context,
        source: String,
        fileName: String,
        callback: LiveRunnerCallback? = null
    ): ExecutionResult {
        return withContext(Dispatchers.Main) {
            kotlin.coroutines.suspendCoroutine { cont ->
                val startTime = System.currentTimeMillis()
                val logs = StringBuilder()
                val errors = StringBuilder()
                var completed = false

                val webView = WebView(context).apply {
                    settings.javaScriptEnabled = true
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                            val msg = consoleMessage.message()
                            when (consoleMessage.messageLevel()) {
                                ConsoleMessage.MessageLevel.ERROR -> {
                                    errors.appendLine("Error: $msg")
                                    callback?.onStderr("Error: $msg\n")
                                }
                                ConsoleMessage.MessageLevel.WARNING -> {
                                    logs.appendLine("Warning: $msg")
                                    callback?.onStdout("Warning: $msg\n")
                                }
                                else -> {
                                    logs.appendLine(msg)
                                    callback?.onStdout(msg + "\n")
                                }
                            }
                            return true
                        }
                    }
                }

                val wrapped = """
                    (function() {
                        try {
                            $source
                        } catch (e) {
                            console.error(e.toString());
                        }
                    })();
                """.trimIndent()

                webView.evaluateJavascript(wrapped) { value ->
                    if (!completed) {
                        completed = true
                        val duration = System.currentTimeMillis() - startTime
                        val outputStr = logs.toString().ifBlank {
                            if (value != "null" && value != "\"\"" && value != "undefined") "Result: $value" else ""
                        }
                        cont.resumeWith(Result.success(
                            ExecutionResult(
                                title = "Node.js / JS - $fileName",
                                output = outputStr,
                                error = errors.toString(),
                                exitCode = if (errors.isNotBlank()) 1 else 0,
                                durationMs = duration
                            )
                        ))
                    }
                }

                // Timeout fallback after 10s
                Handler(Looper.getMainLooper()).postDelayed({
                    if (!completed) {
                        completed = true
                        cont.resumeWith(Result.success(
                            ExecutionResult(
                                title = "JavaScript - $fileName",
                                output = logs.toString(),
                                error = "Execution timed out (10s)",
                                exitCode = 124,
                                durationMs = 10000
                            )
                        ))
                    }
                }, 10000)
            }
        }
    }
}
