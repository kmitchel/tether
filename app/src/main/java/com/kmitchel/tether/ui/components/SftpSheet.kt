package com.kmitchel.tether.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmitchel.tether.ssh.SftpClient
import com.kmitchel.tether.ssh.SftpEntry
import com.kmitchel.tether.ui.theme.TetherColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SftpSheet(
    sftp: SftpClient,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentPath by remember { mutableStateOf(".") }
    var entries by remember { mutableStateOf<List<SftpEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var showMkdirDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SftpEntry?>(null) }
    var previewTitle by remember { mutableStateOf<String?>(null) }
    var previewContent by remember { mutableStateOf<String?>(null) }
    var pendingDownloadEntry by remember { mutableStateOf<SftpEntry?>(null) }

    fun loadDir(path: String) {
        scope.launch {
            loading = true
            errorMsg = null
            try {
                val resolved = if (path == ".") sftp.pwd() else path
                currentPath = resolved
                entries = sftp.listDir(resolved)
            } catch (e: Exception) {
                errorMsg = e.message ?: "SFTP error"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { loadDir(".") }

    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            loading = true
            try {
                val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "upload.bin"
                val dest = if (currentPath == "/") "/$fileName" else "$currentPath/$fileName"
                context.contentResolver.openInputStream(uri)?.use { inp ->
                    sftp.upload(dest, inp)
                }
                loadDir(currentPath)
            } catch (e: Exception) {
                errorMsg = "Upload failed: ${e.message}"
                loading = false
            }
        }
    }

    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val target = pendingDownloadEntry ?: return@rememberLauncherForActivityResult
        pendingDownloadEntry = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            loading = true
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    sftp.download(target.path, out)
                }
            } catch (e: Exception) {
                errorMsg = "Download failed: ${e.message}"
            } finally {
                loading = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = TetherColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .padding(horizontal = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(
                    onClick = {
                        val parent = currentPath.substringBeforeLast('/').ifBlank { "/" }
                        loadDir(parent)
                    },
                    enabled = currentPath != "/",
                ) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Up")
                }
                Text(
                    text = currentPath,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { showMkdirDialog = true }) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder")
                }
                IconButton(onClick = { uploadLauncher.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Default.Upload, contentDescription = "Upload")
                }
            }

            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            errorMsg?.let { err ->
                Text(err, color = TetherColors.Error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
            }

            HorizontalDivider(color = TetherColors.Border)

            LazyColumn(modifier = Modifier.weight(1f)) {
                items(entries, key = { it.path }) { entry ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (entry.isDirectory) {
                                    loadDir(entry.path)
                                } else {
                                    scope.launch {
                                        loading = true
                                        try {
                                            previewTitle = entry.name
                                            previewContent = sftp.readTextPreview(entry.path)
                                        } catch (e: Exception) {
                                            errorMsg = e.message
                                        } finally {
                                            loading = false
                                        }
                                    }
                                }
                            }
                            .padding(vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                            contentDescription = null,
                            tint = if (entry.isDirectory) TetherColors.Accent else TetherColors.TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${entry.permissions}  ${if (entry.isDirectory) "dir" else formatBytes(entry.sizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        if (!entry.isDirectory) {
                            IconButton(onClick = {
                                pendingDownloadEntry = entry
                                downloadLauncher.launch(entry.name)
                            }) {
                                Icon(Icons.Default.Download, contentDescription = "Download", modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = { renameTarget = entry }) {
                            Icon(Icons.Default.DriveFileRenameOutline, contentDescription = "Rename", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = {
                            scope.launch {
                                runCatching { sftp.delete(entry.path, entry.isDirectory) }
                                    .onFailure { errorMsg = it.message }
                                loadDir(currentPath)
                            }
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = TetherColors.Error, modifier = Modifier.size(18.dp))
                        }
                    }
                    HorizontalDivider(color = TetherColors.Border.copy(alpha = 0.4f))
                }
            }
        }
    }

    if (showMkdirDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMkdirDialog = false },
            containerColor = TetherColors.Surface,
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = folderName.trim()
                    showMkdirDialog = false
                    if (trimmed.isNotEmpty()) {
                        scope.launch {
                            val target = if (currentPath == "/") "/$trimmed" else "$currentPath/$trimmed"
                            runCatching { sftp.mkdir(target) }.onFailure { errorMsg = it.message }
                            loadDir(currentPath)
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showMkdirDialog = false }) { Text("Cancel") }
            },
        )
    }

    renameTarget?.let { target ->
        var newName by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = TetherColors.Surface,
            title = { Text("Rename") },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = newName.trim()
                    renameTarget = null
                    if (trimmed.isNotEmpty() && trimmed != target.name) {
                        scope.launch {
                            val dest = if (currentPath == "/") "/$trimmed" else "$currentPath/$trimmed"
                            runCatching { sftp.rename(target.path, dest) }.onFailure { errorMsg = it.message }
                            loadDir(currentPath)
                        }
                    }
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    if (previewTitle != null && previewContent != null) {
        AlertDialog(
            onDismissRequest = {
                previewTitle = null
                previewContent = null
            },
            containerColor = TetherColors.Surface,
            title = { Text(previewTitle!!, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Text(
                    text = previewContent!!,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .background(TetherColors.Background, RoundedCornerShape(6.dp))
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    previewTitle = null
                    previewContent = null
                }) { Text("Close") }
            },
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "${bytes}B"
    bytes < 1024 * 1024 -> "${bytes / 1024}KB"
    else -> String.format("%.1fMB", bytes / (1024f * 1024f))
}
