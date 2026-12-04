package com.kmitchel.tether.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmitchel.tether.data.SshKeyAlgorithm
import com.kmitchel.tether.data.SshKeyRecord
import com.kmitchel.tether.ui.theme.TetherColors

@Composable
fun KeysScreen(
    keys: List<SshKeyRecord>,
    onGenerateKey: (name: String, alg: SshKeyAlgorithm, passphrase: String?) -> Unit,
    onImportKey: (name: String, privateKeyText: String, passphrase: String?) -> Unit,
    onDeleteKey: (SshKeyRecord) -> Unit,
) {
    val context = LocalContext.current
    var showGenerateDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = TetherColors.Background,
        floatingActionButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FloatingActionButton(
                    onClick = { showImportDialog = true },
                    containerColor = TetherColors.SurfaceElevated,
                    contentColor = TetherColors.TextPrimary,
                ) {
                    Icon(Icons.Default.FileUpload, contentDescription = "Import Key")
                }
                FloatingActionButton(
                    onClick = { showGenerateDialog = true },
                    containerColor = TetherColors.Accent,
                    contentColor = TetherColors.Background,
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Generate Key")
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text("SSH Keys", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))

            if (keys.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text("No SSH keys yet. Generate Ed25519/RSA or import a private key.", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(keys, key = { it.id }) { key ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TetherColors.Surface)
                                .border(1.dp, TetherColors.Border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(key.name, style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = key.algorithm.name,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = TetherColors.Accent,
                                        modifier = Modifier
                                            .background(TetherColors.Background, RoundedCornerShape(4.dp))
                                            .border(1.dp, TetherColors.Border, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = key.fingerprint,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("SSH Public Key", key.publicKey))
                                Toast.makeText(context, "Public key copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy Public Key", tint = TetherColors.Accent)
                            }
                            IconButton(onClick = { onDeleteKey(key) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Key", tint = TetherColors.Error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGenerateDialog) {
        var name by remember { mutableStateOf("") }
        var alg by remember { mutableStateOf(SshKeyAlgorithm.ED25519) }
        var passphrase by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showGenerateDialog = false },
            containerColor = TetherColors.Surface,
            title = { Text("Generate SSH Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Key name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(SshKeyAlgorithm.ED25519, SshKeyAlgorithm.RSA).forEach { candidate ->
                            FilterChip(
                                selected = alg == candidate,
                                onClick = { alg = candidate },
                                label = { Text(if (candidate == SshKeyAlgorithm.ED25519) "Ed25519" else "RSA-4096") },
                            )
                        }
                    }
                    if (alg != SshKeyAlgorithm.ED25519) {
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("Passphrase (optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showGenerateDialog = false
                    onGenerateKey(name.trim(), alg, passphrase.takeIf { it.isNotEmpty() })
                }) { Text("Generate") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showGenerateDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showImportDialog) {
        var name by remember { mutableStateOf("") }
        var pem by remember { mutableStateOf("") }
        var passphrase by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = TetherColors.Surface,
            title = { Text("Import Private Key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Key name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pem,
                        onValueChange = { pem = it },
                        label = { Text("Paste PEM / OpenSSH private key") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Passphrase (if encrypted)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImportDialog = false
                        onImportKey(name.trim(), pem, passphrase.takeIf { it.isNotEmpty() })
                    },
                    enabled = pem.isNotBlank(),
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            },
        )
    }
}
