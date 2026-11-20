package com.pocketide.app.data.files

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

data class WorkspaceFile(
    val name: String,
    val uri: Uri,
    val isDirectory: Boolean,
    val depth: Int = 0,
    val parentUri: Uri? = null
)

class WorkspaceStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("workspace", Context.MODE_PRIVATE)
    private val fallback get() = File(context.filesDir, "workspace").also { it.mkdirs() }

    fun workspaceUri(): Uri = prefs.getString("tree_uri", null)?.let(Uri::parse)
        ?: Uri.fromFile(fallback)

    fun workspaceName(): String = prefs.getString("workspace_name", null) ?: "Default Workspace"

    fun hasWorkspace(): Boolean = prefs.getString("tree_uri", null) != null

    fun lastFileUri(): Uri? = prefs.getString("last_file_uri", null)?.let(Uri::parse)

    fun setLastFile(uri: Uri) = prefs.edit().putString("last_file_uri", uri.toString()).apply()

    fun getRecentFiles(): List<Pair<String, Uri>> {
        val raw = prefs.getString("recent_files_list", null) ?: return emptyList()
        return raw.split(";").mapNotNull { entry ->
            val parts = entry.split("|")
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                Pair(parts[0], Uri.parse(parts[1]))
            } else null
        }
    }

    fun addRecentFile(name: String, uri: Uri) {
        val current = getRecentFiles().toMutableList()
        current.removeAll { it.second == uri || it.first == name }
        current.add(0, Pair(name, uri))
        val trimmed = current.take(5)
        val serialized = trimmed.joinToString(";") { "${it.first}|${it.second}" }
        prefs.edit().putString("recent_files_list", serialized).putString("last_file_uri", uri.toString()).apply()
    }

    fun clearWorkspaceAccess() {
        prefs.getString("tree_uri", null)?.let { stored ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(stored),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        prefs.edit().remove("tree_uri").remove("last_file_uri").remove("workspace_name").apply()
    }

    fun setWorkspace(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        val name = DocumentFile.fromTreeUri(context, uri)?.name ?: "Workspace"
        prefs.edit()
            .putString("tree_uri", uri.toString())
            .putString("workspace_name", name)
            .apply()
    }

    fun listFiles(parentUri: Uri = workspaceUri(), depth: Int = 0): List<WorkspaceFile> {
        return if (parentUri.scheme == "file") {
            val dir = File(parentUri.path!!)
            dir.listFiles()
                ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                ?.map { WorkspaceFile(it.name, Uri.fromFile(it), it.isDirectory, depth, parentUri) }
                ?: emptyList()
        } else {
            DocumentFile.fromTreeUri(context, parentUri)?.listFiles()
                ?.sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name?.lowercase() ?: "" })
                ?.map { WorkspaceFile(it.name ?: "Unnamed", it.uri, it.isDirectory, depth, parentUri) }
                ?: emptyList()
        }
    }

    fun createFile(name: String, content: String, parentUri: Uri? = null): Uri {
        require(name.matches(Regex("[^\\\\/:\\*?\"<>|]+"))) { "Invalid file name" }
        val root = parentUri ?: workspaceUri()
        return if (root.scheme == "file") {
            File(File(root.path!!), name).also { it.writeText(content) }.let(Uri::fromFile)
        } else {
            val file = DocumentFile.fromTreeUri(context, root)
                ?.createFile("application/octet-stream", name) ?: error("Unable to create file")
            if (file.name != name && file.name?.endsWith(".txt") == true && !name.endsWith(".txt")) {
                file.renameTo(name)
            }
            write(file.uri, content)
            file.uri
        }
    }

    fun createDirectory(name: String, parentUri: Uri? = null): Uri {
        val root = parentUri ?: workspaceUri()
        return if (root.scheme == "file") {
            File(root.path!!, name).also { it.mkdirs() }.let(Uri::fromFile)
        } else {
            val parentDoc = DocumentFile.fromTreeUri(context, root)
            val existing = parentDoc?.findFile(name)
            if (existing != null && existing.isDirectory) {
                existing.uri
            } else {
                parentDoc?.createDirectory(name)?.uri
                    ?: error("Unable to create directory")
            }
        }
    }

    fun renameFile(uri: Uri, newName: String): Uri? {
        return if (uri.scheme == "file") {
            val f = File(uri.path!!)
            val newFile = File(f.parentFile, newName)
            if (f.renameTo(newFile)) Uri.fromFile(newFile) else null
        } else {
            try {
                android.provider.DocumentsContract.renameDocument(context.contentResolver, uri, newName)
            } catch (e: Exception) {
                val doc = DocumentFile.fromSingleUri(context, uri) ?: DocumentFile.fromTreeUri(context, uri)
                if (doc?.renameTo(newName) == true) doc.uri else null
            }
        }
    }

    fun deleteFile(uri: Uri): Boolean {
        return if (uri.scheme == "file") {
            File(uri.path!!).deleteRecursively()
        } else {
            DocumentFile.fromSingleUri(context, uri)?.delete() ?: false
        }
    }

    fun importFile(relativePath: String, content: String) {
        val parts = relativePath.split('/').filter { it.isNotBlank() }
        require(parts.isNotEmpty())
        var current = workspaceUri()
        parts.dropLast(1).forEach { dir ->
            val existing = if (current.scheme == "file") {
                File(current.path!!, dir).takeIf { it.isDirectory }?.let(Uri::fromFile)
            } else {
                val doc = DocumentFile.fromTreeUri(context, current)
                val found = doc?.findFile(dir)
                if (found != null && found.isDirectory) found.uri else null
            }
            current = existing ?: if (current.scheme == "file") {
                File(current.path!!, dir).also { it.mkdirs() }.let(Uri::fromFile)
            } else {
                DocumentFile.fromTreeUri(context, current)?.createDirectory(dir)?.uri
                    ?: error("Unable to create directory: $dir")
            }
        }
        val fileName = parts.last()
        val uri = if (current.scheme == "file") {
            File(current.path!!, fileName).let(Uri::fromFile)
        } else {
            val parentDoc = DocumentFile.fromTreeUri(context, current) ?: error("Unable to access directory")
            val existing = parentDoc.findFile(fileName)
            if (existing != null && !existing.isDirectory) {
                existing.uri
            } else {
                val newFile = parentDoc.createFile("application/octet-stream", fileName)
                    ?: error("Unable to create file: $fileName")
                if (newFile.name != fileName && newFile.name?.endsWith(".txt") == true && !fileName.endsWith(".txt")) {
                    try {
                        android.provider.DocumentsContract.renameDocument(context.contentResolver, newFile.uri, fileName)
                    } catch (_: Exception) {
                        newFile.renameTo(fileName)
                    }
                }
                newFile.uri
            }
        }
        write(uri, content)
    }

    fun read(uri: Uri): String = runCatching {
        if (uri.scheme == "file") {
            val path = uri.path ?: return ""
            val f = File(path)
            if (f.exists()) f.readText() else ""
        } else {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
        }
    }.getOrDefault("")

    fun write(uri: Uri, content: String) {
        if (uri.scheme == "file") {
            val path = uri.path ?: error("Invalid file uri")
            File(path).writeText(content)
        } else {
            context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(content) }
                ?: error("Unable to save file")
        }
    }
}
