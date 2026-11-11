package com.pocketide.app.ui.filetree

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketide.app.data.files.WorkspaceFile
import com.pocketide.app.viewmodel.FileTreeViewModel

@Composable
fun FileTreePanel(
    viewModel: FileTreeViewModel,
    workspaceName: String,
    onFileOpen: (WorkspaceFile) -> Unit,
    onNewFile: (Uri?) -> Unit,
    onNewFolder: (Uri?) -> Unit,
    onFileRenamed: (Uri, Uri, String) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val rootFiles = viewModel.rootFiles
    val expandedDirs = viewModel.expandedDirs
    val childrenMap = viewModel.childrenMap
    val isLoading = viewModel.isLoading
    val error = viewModel.error

    var contextMenuTarget by remember { mutableStateOf<WorkspaceFile?>(null) }
    var renameTarget by remember { mutableStateOf<WorkspaceFile?>(null) }
    var deleteTarget by remember { mutableStateOf<WorkspaceFile?>(null) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    Column(modifier.background(Color(0xFF252526))) {
        // Header
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                workspaceName.uppercase(),
                color = Color(0xFFBBBBBB),
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onNewFile(null) }, modifier = Modifier.size(20.dp)) {
                Icon(Icons.Default.NoteAdd, "New File", tint = Color(0xFFBBBBBB), modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = { onNewFolder(null) }, modifier = Modifier.size(20.dp)) {
                Icon(Icons.Default.CreateNewFolder, "New Folder", tint = Color(0xFFBBBBBB), modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = { viewModel.refresh() }, modifier = Modifier.size(20.dp)) {
                Icon(Icons.Default.Refresh, "Refresh", tint = Color(0xFFBBBBBB), modifier = Modifier.size(16.dp))
            }
        }

        if (isLoading) {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
            }
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
        }

        LazyColumn(Modifier.fillMaxSize()) {
            fun renderFiles(files: List<WorkspaceFile>) {
                items(files, key = { it.uri.toString() }) { file ->
                    FileTreeItem(
                        file = file,
                        isExpanded = file.uri in expandedDirs,
                        onClick = {
                            if (file.isDirectory) viewModel.toggleDir(file)
                            else onFileOpen(file)
                        },
                        onLongClick = { contextMenuTarget = file }
                    )
                    if (file.isDirectory && file.uri in expandedDirs) {
                        val children = childrenMap[file.uri] ?: emptyList()
                        renderFiles(children)
                    }
                }
            }
            renderFiles(rootFiles)
        }
    }

    // Context menu
    contextMenuTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { contextMenuTarget = null },
            title = { Text(target.name) },
            text = {
                Column {
                    if (target.isDirectory) {
                        TextButton({ contextMenuTarget = null; onNewFile(target.uri) }) {
                            Icon(Icons.Default.NoteAdd, null)
                            Spacer(Modifier.width(8.dp))
                            Text("New File Inside")
                        }
                        TextButton({ contextMenuTarget = null; onNewFolder(target.uri) }) {
                            Icon(Icons.Default.CreateNewFolder, null)
                            Spacer(Modifier.width(8.dp))
                            Text("New Folder Inside")
                        }
                    }
                    TextButton({ contextMenuTarget = null; renameTarget = target }) {
                        Icon(Icons.Default.DriveFileRenameOutline, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Rename")
                    }
                    TextButton({ contextMenuTarget = null; deleteTarget = target },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Icon(Icons.Default.Delete, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete")
                    }
                }
            },
            confirmButton = {}
        )
    }

    // Rename dialog
    renameTarget?.let { target ->
        var newName by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newName.isNotBlank() && newName != target.name) {
                        val finalName = if (!newName.contains('.') && target.name.contains('.')) {
                            val origExt = target.name.substringAfterLast('.', "")
                            "$newName.$origExt"
                        } else {
                            newName
                        }
                        viewModel.renameFile(target.uri, finalName) { newUri ->
                            onFileRenamed(target.uri, newUri, finalName)
                        }
                    }
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton({ renameTarget = null }) { Text("Cancel") } }
        )
    }

    // Delete confirmation
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${target.name}?") },
            text = { Text("This action cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = { viewModel.deleteFile(target.uri); deleteTarget = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton({ deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileTreeItem(
    file: WorkspaceFile,
    isExpanded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val indent = (file.depth * 12).dp
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 8.dp + indent, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (file.isDirectory) {
            Icon(
                if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                null,
                tint = Color(0xFF9D9D9D),
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                null,
                tint = Color(0xFFE8C46B),
                modifier = Modifier.size(16.dp)
            )
        } else {
            Spacer(Modifier.width(16.dp))
            Icon(
                fileIcon(file.name),
                null,
                tint = fileIconColor(file.name),
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            file.name,
            color = Color(0xFFCCCCCC),
            fontSize = 13.sp,
            fontFamily = FontFamily.Default,
            maxLines = 1
        )
    }
}

private fun fileIcon(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
    "kt", "kts" -> Icons.Default.Code
    "java" -> Icons.Default.Code
    "py" -> Icons.Default.Code
    "js", "ts", "jsx", "tsx" -> Icons.Default.Code
    "html", "htm" -> Icons.Default.Language
    "css", "scss" -> Icons.Default.Palette
    "json" -> Icons.Default.DataObject
    "xml" -> Icons.Default.Code
    "md" -> Icons.Default.Article
    "sh", "bash", "ps1" -> Icons.Default.Terminal
    "png", "jpg", "jpeg", "gif", "svg", "webp" -> Icons.Default.Image
    "pdf" -> Icons.Default.PictureAsPdf
    "zip", "tar", "gz" -> Icons.Default.FolderZip
    else -> Icons.Default.Description
}

private fun fileIconColor(name: String) = when (name.substringAfterLast('.', "").lowercase()) {
    "kt", "kts" -> Color(0xFF7B68EE)
    "java" -> Color(0xFFFF6B35)
    "py" -> Color(0xFF3572A5)
    "js", "jsx" -> Color(0xFFF1E05A)
    "ts", "tsx" -> Color(0xFF2B7489)
    "html", "htm" -> Color(0xFFE34C26)
    "css", "scss" -> Color(0xFF563D7C)
    "json" -> Color(0xFFCBCB41)
    "xml" -> Color(0xFFE37933)
    "md" -> Color(0xFF888888)
    "sh", "bash" -> Color(0xFF89E051)
    "ps1" -> Color(0xFF012456)
    "rs" -> Color(0xFFDE4B00)
    "go" -> Color(0xFF00ACD7)
    "cpp", "c" -> Color(0xFFF34B7D)
    "cs" -> Color(0xFF178600)
    "rb" -> Color(0xFF701516)
    "swift" -> Color(0xFFFFAC45)
    "dart" -> Color(0xFF00B4AB)
    else -> Color(0xFF9D9D9D)
}
