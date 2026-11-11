package com.pocketide.app.viewmodel

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketide.app.data.files.WorkspaceFile
import com.pocketide.app.data.files.WorkspaceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FileTreeViewModel(private val store: WorkspaceStore) : ViewModel() {

    var rootFiles by mutableStateOf(listOf<WorkspaceFile>())
        private set
    var expandedDirs by mutableStateOf(setOf<Uri>())
        private set
    var childrenMap by mutableStateOf(mapOf<Uri, List<WorkspaceFile>>())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun refresh() {
        viewModelScope.launch {
            isLoading = true
            error = null
            withContext(Dispatchers.IO) {
                rootFiles = runCatching { store.listFiles() }
                    .onFailure { error = it.message }
                    .getOrDefault(emptyList())
            }
            isLoading = false
        }
    }

    fun toggleDir(dir: WorkspaceFile) {
        if (dir.uri in expandedDirs) {
            expandedDirs = expandedDirs - dir.uri
        } else {
            expandedDirs = expandedDirs + dir.uri
            if (childrenMap[dir.uri] == null) loadChildren(dir)
        }
    }

    private fun loadChildren(dir: WorkspaceFile) {
        viewModelScope.launch(Dispatchers.IO) {
            val children = runCatching {
                store.listFiles(dir.uri, dir.depth + 1)
            }.getOrDefault(emptyList())
            childrenMap = childrenMap + (dir.uri to children)
        }
    }

    fun createFile(name: String, parentUri: Uri?, content: String = "", onDone: (Uri) -> Unit) {
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching { store.createFile(name, content, parentUri) }.getOrNull()
            }
            if (uri != null) { refresh(); onDone(uri) }
            else error = "Failed to create file"
        }
    }

    fun createDirectory(name: String, parentUri: Uri?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { store.createDirectory(name, parentUri) }
                    .onFailure { error = it.message }
            }
            refresh()
        }
    }

    fun renameFile(uri: Uri, newName: String, onRenamed: (Uri) -> Unit = {}) {
        viewModelScope.launch {
            val newUri = withContext(Dispatchers.IO) {
                runCatching { store.renameFile(uri, newName) }
                    .onFailure { error = it.message }
                    .getOrNull()
            }
            if (newUri != null) {
                withContext(Dispatchers.Main) {
                    onRenamed(newUri)
                }
            }
            refresh()
        }
    }

    fun deleteFile(uri: Uri) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { store.deleteFile(uri) }
                    .onFailure { error = it.message }
            }
            refresh()
        }
    }
}
