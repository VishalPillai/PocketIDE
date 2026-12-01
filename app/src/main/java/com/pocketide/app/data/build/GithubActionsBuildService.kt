package com.pocketide.app.data.build

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.pocketide.app.data.files.WorkspaceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

data class WorkspaceArchive(
    val file: File,
    val fileCount: Int,
    val byteCount: Long
)

data class ApkBuildResult(
    val apkFile: File,
    val runUrl: String,
    val releaseUrl: String,
    val cleanupWarning: String? = null
)

object GithubActionsBuildService {
    private const val API_ROOT = "https://api.github.com"
    private const val WORKFLOW_FILE = "build-apk.yml"
    private const val ARTIFACT_NAME = "pocketide-debug-apk"
    private const val MAX_ARCHIVE_BYTES = 20L * 1024 * 1024
    private const val MAX_APK_BYTES = 250L * 1024 * 1024
    private const val BUILD_TIMEOUT_MS = 30L * 60 * 1000

    private val excludedDirectories = setOf(
        ".git", ".github", ".gradle", ".idea", ".kotlin", ".cache", ".venv", "__pycache__",
        "build", "node_modules", "toolchains", "venv"
    )

    suspend fun prepareWorkspace(context: Context, store: WorkspaceStore): WorkspaceArchive =
        withContext(Dispatchers.IO) {
            val entries = mutableListOf<Pair<String, Uri>>()
            collectWorkspaceFiles(context, store, store.workspaceUri(), "", entries)
            if (entries.isEmpty()) throw IOException("The workspace has no files to upload.")
            if (entries.none { it.first == "settings.gradle" || it.first == "settings.gradle.kts" }) {
                throw IOException("No settings.gradle or settings.gradle.kts file was found at the workspace root.")
            }
            if (entries.none { it.first == "app/build.gradle" || it.first == "app/build.gradle.kts" }) {
                throw IOException("No app/build.gradle or app/build.gradle.kts file was found in the workspace.")
            }

            val archiveFile = File(context.cacheDir, "pocketide-workspace-${UUID.randomUUID()}.zip")
            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(archiveFile))).use { zip ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    for ((path, uri) in entries) {
                        val stream = if (uri.scheme == "file") {
                            File(uri.path ?: throw IOException("Invalid workspace file path: $path")).inputStream()
                        } else {
                            context.contentResolver.openInputStream(uri)
                                ?: throw IOException("Unable to read workspace file: $path")
                        }
                        stream.use { input ->
                            zip.putNextEntry(ZipEntry(path))
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                zip.write(buffer, 0, count)
                                if (archiveFile.length() > MAX_ARCHIVE_BYTES) {
                                    throw IOException("The compressed workspace exceeds the 20 MB cloud-upload limit.")
                                }
                            }
                            zip.closeEntry()
                        }
                    }
                }
                WorkspaceArchive(archiveFile, entries.size, archiveFile.length())
            } catch (e: Exception) {
                archiveFile.delete()
                throw e
            }
        }

    suspend fun build(
        context: Context,
        archive: WorkspaceArchive,
        repository: String,
        baseBranch: String,
        token: String,
        onProgress: (String) -> Unit
    ): ApkBuildResult = withContext(Dispatchers.IO) {
        require(repository.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+"))) {
            "Enter a GitHub repository as owner/repo."
        }
        require(baseBranch.matches(Regex("[A-Za-z0-9._/-]+")) && !baseBranch.startsWith("/") && !baseBranch.endsWith("/")) {
            "Enter a valid Git branch name."
        }
        require(token.isNotBlank()) { "Add a GitHub token in Settings before building." }

        var buildBranch: String? = null
        var workflowDispatched = false
        var result: ApkBuildResult? = null
        var buildError: Exception? = null
        var cleanupWarning: String? = null

        try {
            coroutineContext.ensureActive()
            onProgress("Preparing temporary build branch…")
            val repositoryPath = repositoryPath(repository)
            val baseRef = request(
                "GET",
                "$repositoryPath/git/ref/heads/${encodePath(baseBranch)}",
                token
            )
            val baseCommitSha = baseRef.getJSONObject("object").getString("sha")
            val baseCommit = request("GET", "$repositoryPath/git/commits/$baseCommitSha", token)
            val baseTreeSha = baseCommit.getJSONObject("tree").getString("sha")

            onProgress("Uploading ${archive.fileCount} project files (${formatBytes(archive.byteCount)})…")
            val archiveBytes = archive.file.readBytes()
            val blob = request(
                "POST",
                "$repositoryPath/git/blobs",
                token,
                JSONObject()
                    .put("content", Base64.encodeToString(archiveBytes, Base64.NO_WRAP))
                    .put("encoding", "base64")
            )
            val tree = request(
                "POST",
                "$repositoryPath/git/trees",
                token,
                JSONObject()
                    .put("base_tree", baseTreeSha)
                    .put(
                        "tree",
                        JSONArray().put(
                            JSONObject()
                                .put("path", ".pocketide-workspace.zip")
                                .put("mode", "100644")
                                .put("type", "blob")
                                .put("sha", blob.getString("sha"))
                        )
                    )
            )
            val commit = request(
                "POST",
                "$repositoryPath/git/commits",
                token,
                JSONObject()
                    .put("message", "Pocket IDE cloud build snapshot")
                    .put("tree", tree.getString("sha"))
                    .put("parents", JSONArray().put(baseCommitSha))
            )
            buildBranch = "pocketide-build/${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}"
            request(
                "POST",
                "$repositoryPath/git/refs",
                token,
                JSONObject()
                    .put("ref", "refs/heads/$buildBranch")
                    .put("sha", commit.getString("sha"))
            )

            onProgress("Starting GitHub Actions build…")
            request(
                "POST",
                "$repositoryPath/actions/workflows/$WORKFLOW_FILE/dispatches",
                token,
                JSONObject().put("ref", buildBranch)
            )
            workflowDispatched = true
            val (run, runUrl) = waitForBuild(repositoryPath, buildBranch, token, onProgress)

            onProgress("Downloading the APK artifact…")
            val artifact = findArtifact(repositoryPath, run.getLong("id"), token)
            val apkFile = downloadApk(context, repositoryPath, artifact, run.getLong("id"), token)
            val releaseUrl = findReleaseUrl(repositoryPath, run, token)
            result = ApkBuildResult(apkFile, runUrl, releaseUrl)
        } catch (e: Exception) {
            buildError = e
        } finally {
            archive.file.delete()
            val branch = buildBranch
            if (branch != null && !workflowDispatched) {
                try {
                    onProgress("Removing temporary GitHub branch…")
                    request(
                        "DELETE",
                        "${repositoryPath(repository)}/git/refs/heads/${encodePath(branch)}",
                        token
                    )
                } catch (e: Exception) {
                    cleanupWarning = "Could not remove temporary branch $branch: ${e.message ?: "GitHub API error"}"
                }
            }
        }

        if (buildError != null) {
            val error = buildError!!
            if (cleanupWarning != null) {
                throw IOException("${error.message ?: "Cloud APK build failed."}\n$cleanupWarning", error)
            }
            throw error
        }
        val completed = result ?: throw IOException("The cloud build ended without an APK.")
        completed.copy(cleanupWarning = cleanupWarning)
    }

    private suspend fun waitForBuild(
        repositoryPath: String,
        branch: String,
        token: String,
        onProgress: (String) -> Unit
    ): Pair<JSONObject, String> {
        val start = System.currentTimeMillis()
        var run: JSONObject? = null
        while (System.currentTimeMillis() - start < BUILD_TIMEOUT_MS) {
            coroutineContext.ensureActive()
            val response = request(
                "GET",
                "$repositoryPath/actions/runs?event=workflow_dispatch&branch=${urlEncode(branch)}&per_page=10",
                token
            )
            val runs = response.optJSONArray("workflow_runs") ?: JSONArray()
            for (index in 0 until runs.length()) {
                val candidate = runs.getJSONObject(index)
                if (candidate.optString("head_branch") == branch) {
                    run = candidate
                    break
                }
            }
            val current = run
            if (current != null) {
                val status = current.optString("status")
                val htmlUrl = current.optString("html_url")
                if (status == "completed") {
                    if (current.optString("conclusion") != "success") {
                        throw IOException("GitHub Actions build failed. Open the run for details: $htmlUrl")
                    }
                    return current to htmlUrl
                }
                onProgress("GitHub Actions: ${status.replaceFirstChar { it.uppercase() }}…")
            } else {
                onProgress("Waiting for GitHub Actions to start…")
            }
            delay(10_000)
        }
        val runUrl = run?.optString("html_url").orEmpty()
        throw IOException(
            if (runUrl.isBlank()) "Timed out waiting for the GitHub Actions build."
            else "Timed out waiting for the GitHub Actions build. Check its status: $runUrl"
        )
    }

    private fun findArtifact(repositoryPath: String, runId: Long, token: String): JSONObject {
        val response = request("GET", "$repositoryPath/actions/runs/$runId/artifacts?per_page=100", token)
        val artifacts = response.optJSONArray("artifacts") ?: JSONArray()
        for (index in 0 until artifacts.length()) {
            val artifact = artifacts.getJSONObject(index)
            if (artifact.optString("name") == ARTIFACT_NAME && !artifact.optBoolean("expired")) {
                return artifact
            }
        }
        throw IOException("The build succeeded, but GitHub did not provide the APK artifact.")
    }

    private fun findReleaseUrl(repositoryPath: String, run: JSONObject, token: String): String {
        val runId = run.getLong("id")
        val attempt = run.optInt("run_attempt", 1)
        val tag = "pocketide-build-$runId-$attempt"
        val release = request("GET", "$repositoryPath/releases/tags/${urlEncode(tag)}", token)
        return release.optString("html_url").ifBlank {
            throw IOException("The APK was built, but its GitHub Release URL was missing.")
        }
    }

    private fun downloadApk(
        context: Context,
        repositoryPath: String,
        artifact: JSONObject,
        runId: Long,
        token: String
    ): File {
        val apiUrl = "$API_ROOT$repositoryPath/actions/artifacts/${artifact.getLong("id")}/zip"
        val connection = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 30_000
            readTimeout = 120_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        val archiveFile = File(context.cacheDir, "pocketide-artifact-$runId.zip")
        var redirectedConnection: HttpURLConnection? = null
        try {
            val responseCode = connection.responseCode
            val input = when {
                responseCode == HttpURLConnection.HTTP_OK -> connection.inputStream
                responseCode in 300..399 -> {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("GitHub returned a download redirect without a location.")
                    val downloadUrl = URL(location)
                    if (downloadUrl.protocol != "https") {
                        throw IOException("GitHub returned an insecure artifact download URL.")
                    }
                    connection.disconnect()
                    val redirected = (downloadUrl.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 30_000
                        readTimeout = 120_000
                    }
                    redirectedConnection = redirected
                    if (redirected.responseCode !in 200..299) {
                        throw IOException("Artifact download failed with HTTP ${redirected.responseCode}.")
                    }
                    redirected.inputStream
                }
                else -> throw IOException("Artifact download failed: ${readError(connection)}")
            }
            input.use { source ->
                BufferedOutputStream(FileOutputStream(archiveFile)).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_APK_BYTES) {
                            throw IOException("The APK artifact exceeds the 250 MB download limit.")
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }
            ZipInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory && name.endsWith(".apk", ignoreCase = true) &&
                        !name.startsWith("/") && name.split('/').none { it == ".." }
                    ) {
                        val apkFile = File(context.cacheDir, "PocketIDE-$runId-${name.substringAfterLast('/')}")
                        try {
                            BufferedOutputStream(FileOutputStream(apkFile)).use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                var total = 0L
                                while (true) {
                                    val count = zip.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    if (total > MAX_APK_BYTES) {
                                        throw IOException("The APK exceeds the 250 MB download limit.")
                                    }
                                    output.write(buffer, 0, count)
                                }
                            }
                            return apkFile
                        } catch (e: Exception) {
                            apkFile.delete()
                            throw e
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            throw IOException("The downloaded artifact did not contain an APK.")
        } finally {
            archiveFile.delete()
            connection.disconnect()
            redirectedConnection?.disconnect()
        }
    }

    private fun collectWorkspaceFiles(
        context: Context,
        store: WorkspaceStore,
        directoryUri: Uri,
        parentPath: String,
        results: MutableList<Pair<String, Uri>>,
        seenPaths: MutableSet<String> = mutableSetOf()
    ) {
        val children = store.listFiles(directoryUri)
        for (child in children) {
            if (child.isDirectory) {
                if (child.name.lowercase() !in excludedDirectories) {
                    collectWorkspaceFiles(
                        context,
                        store,
                        child.uri,
                        joinPath(parentPath, child.name),
                        results,
                        seenPaths
                    )
                }
                continue
            }
            if (isExcludedFile(child.name)) continue
            val path = joinPath(parentPath, child.name)
            if (path.startsWith("/") || path.split('/').any { it.isEmpty() || it == "." || it == ".." } || path.contains('\\')) {
                throw IOException("The workspace contains an unsupported file path: $path")
            }
            if (!seenPaths.add(path)) {
                throw IOException("The workspace contains duplicate file paths: $path")
            }
            results += path to child.uri
            if (results.size > 10_000) {
                throw IOException("The workspace contains more than 10,000 files; reduce it before building.")
            }
        }
    }

    private fun isExcludedFile(name: String): Boolean {
        val lower = name.lowercase()
        return lower == "local.properties" ||
            lower == ".env" ||
            lower.startsWith(".env.") ||
            lower.endsWith(".jks") ||
            lower.endsWith(".keystore") ||
            lower.endsWith(".p12") ||
            lower.endsWith(".pem") ||
            lower.endsWith(".key") ||
            lower == "id_rsa" ||
            lower == "id_ed25519"
    }

    private fun joinPath(parent: String, name: String): String =
        if (parent.isEmpty()) name else "$parent/$name"

    private fun repositoryPath(repository: String): String =
        "/repos/" + repository.split('/').joinToString("/") { urlEncode(it) }

    private fun encodePath(value: String): String =
        value.split('/').joinToString("/") { urlEncode(it) }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun request(
        method: String,
        path: String,
        token: String,
        body: JSONObject? = null
    ): JSONObject {
        val connection = (URL("$API_ROOT$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 30_000
            readTimeout = 60_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "PocketIDE")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body.toString()) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IOException("GitHub API returned HTTP $status: ${readError(connection)}")
            }
            if (status == HttpURLConnection.HTTP_NO_CONTENT) return JSONObject()
            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return if (response.isBlank()) JSONObject() else JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun readError(connection: HttpURLConnection): String {
        val body = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        return if (body.isBlank()) {
            connection.responseMessage ?: "Unknown error"
        } else {
            runCatching { JSONObject(body).optString("message").ifBlank { body.take(300) } }
                .getOrElse { body.take(300) }
        }
    }

    private fun formatBytes(bytes: Long): String =
        if (bytes < 1024 * 1024) "${bytes / 1024} KB" else "%.1f MB".format(bytes / (1024f * 1024f))
}
