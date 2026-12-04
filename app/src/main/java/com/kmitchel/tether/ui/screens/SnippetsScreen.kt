package com.kmitchel.tether.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kmitchel.tether.data.CommandSnippet
import com.kmitchel.tether.ui.theme.TetherColors

@Composable
fun SnippetsScreen(
    snippets: List<CommandSnippet>,
    onRunSnippet: (CommandSnippet) -> Unit,
    onSaveSnippet: (CommandSnippet) -> Unit,
    onDeleteSnippet: (CommandSnippet) -> Unit,
) {
    var editing by remember { mutableStateOf<CommandSnippet?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = TetherColors.Background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editing = null
                    showEditor = true
                },
                containerColor = TetherColors.Accent,
                contentColor = TetherColors.Background,
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Snippet")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text("Command Snippets", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))

            if (snippets.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text("Save reusable commands for 1-tap execution in any session.", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(snippets, key = { it.id }) { snippet ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TetherColors.Surface)
                                .border(1.dp, TetherColors.Border, RoundedCornerShape(10.dp))
                                .clickable { onRunSnippet(snippet) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(snippet.title, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = snippet.command,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { onRunSnippet(snippet) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Run", tint = TetherColors.Connected)
                            }
                            IconButton(onClick = {
                                editing = snippet
                                showEditor = true
                            }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit", tint = TetherColors.TextSecondary)
                            }
                            IconButton(onClick = { onDeleteSnippet(snippet) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = TetherColors.Error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        var title by remember(editing) { mutableStateOf(editing?.title ?: "") }
        var command by remember(editing) { mutableStateOf(editing?.command ?: "") }
        var sendNewline by remember(editing) { mutableStateOf(editing?.sendNewline ?: true) }

        AlertDialog(
            onDismissRequest = { showEditor = false },
            containerColor = TetherColors.Surface,
            title = { Text(if (editing == null) "New Snippet" else "Edit Snippet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = command,
                        onValueChange = { command = it },
                        label = { Text("Command") },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = sendNewline, onCheckedChange = { sendNewline = it })
                        Text("Press Enter after inserting")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEditor = false
                        onSaveSnippet(
                            CommandSnippet(
                                id = editing?.id ?: 0L,
                                title = title.trim().ifBlank { "Snippet" },
                                command = command,
                                sendNewline = sendNewline,
                            ),
                        )
                    },
                    enabled = command.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showEditor = false }) { Text("Cancel") }
            },
        )
    }
}
