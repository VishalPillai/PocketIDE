package com.pocketide.app.viewmodel

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketide.app.data.files.WorkspaceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EditorTab(
    val uri: Uri,
    val name: String,
    val text: String,
    val dirty: Boolean = false,
    val cursorLine: Int = 1,
    val cursorCol: Int = 1
)

class EditorViewModel(private val store: WorkspaceStore) : ViewModel() {

    var tabs by mutableStateOf(listOf<EditorTab>())
        private set
    var activeIndex by mutableIntStateOf(0)
        private set

    val activeTab: EditorTab? get() = tabs.getOrNull(activeIndex) ?: tabs.firstOrNull()

    private var autosaveJob: Job? = null

    fun openFile(uri: Uri, name: String) {
        val existing = tabs.indexOfFirst { it.uri == uri }
        if (existing >= 0) {
            activeIndex = existing
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val content = store.read(uri)
            val tab = EditorTab(uri, name, content)
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                tabs = tabs + tab
                activeIndex = tabs.lastIndex
            }
            store.addRecentFile(name, uri)
        }
    }

    fun selectTab(index: Int) {
        if (index in tabs.indices) activeIndex = index
    }

    fun closeTab(index: Int) {
        if (tabs.isEmpty()) return
        val newTabs = tabs.toMutableList().also { it.removeAt(index) }
        tabs = newTabs
        activeIndex = when {
            newTabs.isEmpty() -> 0
            activeIndex >= newTabs.size -> newTabs.lastIndex
            else -> activeIndex
        }
    }

    fun onTextChanged(index: Int, newText: String) {
        val list = tabs.toMutableList()
        list[index] = list[index].copy(text = newText, dirty = true)
        tabs = list
        scheduleAutosave(index)
    }

    fun onCursorChanged(index: Int, line: Int, col: Int) {
        val list = tabs.toMutableList()
        list[index] = list[index].copy(cursorLine = line, cursorCol = col)
        tabs = list
    }

    fun replaceActiveText(newText: String) {
        val idx = activeIndex
        if (idx in tabs.indices) {
            onTextChanged(idx, newText)
            saveActive()
        }
    }

    fun insertAtActiveCursor(insertedText: String) {
        val idx = activeIndex
        val tab = activeTab ?: return
        val currentText = tab.text
        val newText = if (currentText.isBlank()) {
            insertedText
        } else {
            currentText.trimEnd() + "\n\n" + insertedText
        }
        onTextChanged(idx, newText)
        saveActive()
    }

    fun onFileRenamed(oldUri: Uri, newUri: Uri, newName: String) {
        val list = tabs.toMutableList()
        val index = list.indexOfFirst { it.uri == oldUri }
        if (index >= 0) {
            list[index] = list[index].copy(uri = newUri, name = newName)
            tabs = list
        }
    }

    fun saveActive() {
        val tab = activeTab ?: return
        viewModelScope.launch(Dispatchers.IO) {
            store.write(tab.uri, tab.text)
        }
        val list = tabs.toMutableList()
        list[activeIndex] = list[activeIndex].copy(dirty = false)
        tabs = list
        autosaveJob?.cancel()
    }

    fun saveAll() {
        tabs.forEachIndexed { i, tab ->
            if (tab.dirty) {
                viewModelScope.launch(Dispatchers.IO) { store.write(tab.uri, tab.text) }
                val list = tabs.toMutableList()
                list[i] = list[i].copy(dirty = false)
                tabs = list
            }
        }
        autosaveJob?.cancel()
    }

    suspend fun saveAllAndWait() {
        autosaveJob?.cancel()
        val dirtyTabs = tabs.filter { it.dirty }
        withContext(Dispatchers.IO) {
            dirtyTabs.forEach { store.write(it.uri, it.text) }
        }
        val savedText = dirtyTabs.associate { it.uri to it.text }
        withContext(Dispatchers.Main) {
            tabs = tabs.map { tab ->
                if (savedText[tab.uri] == tab.text) tab.copy(dirty = false) else tab
            }
        }
    }

    private fun scheduleAutosave(index: Int) {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(300)
            val tab = tabs.getOrNull(index) ?: return@launch
            if (tab.dirty) {
                store.write(tab.uri, tab.text)
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    val list = tabs.toMutableList()
                    if (list.getOrNull(index) != null) {
                        list[index] = list[index].copy(dirty = false)
                        tabs = list
                    }
                }
            }
        }
    }
}
