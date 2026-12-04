package com.kmitchel.tether.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kmitchel.tether.data.AuthType
import com.kmitchel.tether.data.HostProfile
import com.kmitchel.tether.data.PortForwardRule
import com.kmitchel.tether.data.PortForwardType
import com.kmitchel.tether.data.SshKeyRecord
import com.kmitchel.tether.data.TetherRepository
import com.kmitchel.tether.ui.theme.TetherColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostEditorSheet(
    existing: HostProfile?,
    allHosts: List<HostProfile>,
    keys: List<SshKeyRecord>,
    repository: TetherRepository,
    onSave: (HostProfile, String?, Boolean, List<PortForwardRule>) -> Unit,
    onDismiss: () -> Unit,
) {
    var alias by remember { mutableStateOf(existing?.alias ?: "") }
    var hostname by remember { mutableStateOf(existing?.hostname ?: "") }
    var port by remember { mutableStateOf((existing?.port ?: 22).toString()) }
    var username by remember { mutableStateOf(existing?.username ?: "root") }
    var authType by remember { mutableStateOf(existing?.authType ?: AuthType.PASSWORD) }
    var password by remember { mutableStateOf("") }
    var clearPassword by remember { mutableStateOf(false) }
    var selectedKeyId by remember { mutableStateOf(existing?.keyId) }
    var jumpHostId by remember { mutableStateOf(existing?.jumpHostId) }
    var tags by remember { mutableStateOf(existing?.tags ?: "") }
    var startupCmd by remember { mutableStateOf(existing?.startupCommand ?: "") }
    var keepAlive by remember { mutableStateOf((existing?.keepAliveSeconds ?: 30).toString()) }
    var forwards by remember { mutableStateOf<List<PortForwardRule>>(emptyList()) }

    var keyDropdownExpanded by remember { mutableStateOf(false) }
    var jumpDropdownExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(existing?.id) {
        if (existing != null && existing.id > 0) {
            forwards = repository.getForwardsForHost(existing.id)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = TetherColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (existing == null) "New Host" else "Edit Host",
                style = MaterialTheme.typography.titleLarge,
            )

            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it },
                label = { Text("Alias (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hostname,
                    onValueChange = { hostname = it },
                    label = { Text("Hostname / IP") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
                    modifier = Modifier.weight(2f),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Username") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )

            Text("Authentication", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AuthType.entries.forEach { t ->
                    FilterChip(
                        selected = authType == t,
                        onClick = { authType = t },
                        label = {
                            Text(
                                when (t) {
                                    AuthType.PASSWORD -> "Password"
                                    AuthType.PUBLIC_KEY -> "SSH Key"
                                    AuthType.KEYBOARD_INTERACTIVE -> "Interactive"
                                },
                            )
                        },
                    )
                }
            }

            if (authType == AuthType.PASSWORD) {
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        clearPassword = false
                    },
                    label = {
                        Text(if (existing?.encryptedPassword != null && !clearPassword) "Password (saved — leave blank to keep)" else "Password (optional)")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (authType == AuthType.PUBLIC_KEY) {
                ExposedDropdownMenuBox(
                    expanded = keyDropdownExpanded,
                    onExpandedChange = { keyDropdownExpanded = it },
                ) {
                    val selectedKeyName = keys.firstOrNull { it.id == selectedKeyId }?.name ?: "Select SSH Key"
                    OutlinedTextField(
                        value = selectedKeyName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Private Key") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = keyDropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = keyDropdownExpanded,
                        onDismissRequest = { keyDropdownExpanded = false },
                    ) {
                        keys.forEach { k ->
                            DropdownMenuItem(
                                text = { Text("${k.name} (${k.algorithm.name})") },
                                onClick = {
                                    selectedKeyId = k.id
                                    keyDropdownExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            // ProxyJump selector
            val eligibleJumps = allHosts.filter { it.id != existing?.id }
            if (eligibleJumps.isNotEmpty()) {
                ExposedDropdownMenuBox(
                    expanded = jumpDropdownExpanded,
                    onExpandedChange = { jumpDropdownExpanded = it },
                ) {
                    val jumpName = eligibleJumps.firstOrNull { it.id == jumpHostId }?.let {
                        it.alias.ifBlank { it.hostname }
                    } ?: "None (Direct)"
                    OutlinedTextField(
                        value = jumpName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("ProxyJump / Bastion") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = jumpDropdownExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = jumpDropdownExpanded,
                        onDismissRequest = { jumpDropdownExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("None (Direct)") },
                            onClick = {
                                jumpHostId = null
                                jumpDropdownExpanded = false
                            },
                        )
                        eligibleJumps.forEach { j ->
                            DropdownMenuItem(
                                text = { Text("${j.alias.ifBlank { j.hostname }} (${j.username}@${j.hostname})") },
                                onClick = {
                                    jumpHostId = j.id
                                    jumpDropdownExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("Tags (comma-separated)") },
                    singleLine = true,
                    modifier = Modifier.weight(2f),
                )
                OutlinedTextField(
                    value = keepAlive,
                    onValueChange = { keepAlive = it.filter { ch -> ch.isDigit() } },
                    label = { Text("KeepAlive (s)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }

            OutlinedTextField(
                value = startupCmd,
                onValueChange = { startupCmd = it },
                label = { Text("Startup command (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // Port Forwarding Rules
            HorizontalDivider(color = TetherColors.Border)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Port Forwards", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    forwards = forwards + PortForwardRule(
                        hostId = existing?.id ?: 0,
                        type = PortForwardType.LOCAL,
                        bindPort = 8080,
                        targetHost = "127.0.0.1",
                        targetPort = 80,
                    )
                }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Add Rule")
                }
            }

            forwards.forEachIndexed { idx, rule ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilterChip(
                        selected = true,
                        onClick = {
                            val nextType = when (rule.type) {
                                PortForwardType.LOCAL -> PortForwardType.REMOTE
                                PortForwardType.REMOTE -> PortForwardType.DYNAMIC
                                PortForwardType.DYNAMIC -> PortForwardType.LOCAL
                            }
                            forwards = forwards.toMutableList().apply { set(idx, rule.copy(type = nextType)) }
                        },
                        label = { Text(rule.type.name.take(1)) },
                    )
                    OutlinedTextField(
                        value = rule.bindPort.toString(),
                        onValueChange = { v ->
                            val p = v.filter { it.isDigit() }.toIntOrNull() ?: 0
                            forwards = forwards.toMutableList().apply { set(idx, rule.copy(bindPort = p)) }
                        },
                        label = { Text("Bind") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    if (rule.type != PortForwardType.DYNAMIC) {
                        OutlinedTextField(
                            value = rule.targetHost,
                            onValueChange = { v ->
                                forwards = forwards.toMutableList().apply { set(idx, rule.copy(targetHost = v)) }
                            },
                            label = { Text("Target") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f),
                        )
                        OutlinedTextField(
                            value = rule.targetPort.toString(),
                            onValueChange = { v ->
                                val p = v.filter { it.isDigit() }.toIntOrNull() ?: 0
                                forwards = forwards.toMutableList().apply { set(idx, rule.copy(targetPort = p)) }
                            },
                            label = { Text("Port") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    IconButton(onClick = {
                        forwards = forwards.toMutableList().apply { removeAt(idx) }
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove", tint = TetherColors.Error)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val hostTrimmed = hostname.trim()
                    if (hostTrimmed.isEmpty()) return@Button
                    val profile = HostProfile(
                        id = existing?.id ?: 0,
                        alias = alias.trim().ifBlank { hostTrimmed },
                        hostname = hostTrimmed,
                        port = port.toIntOrNull()?.coerceIn(1, 65535) ?: 22,
                        username = username.trim().ifBlank { "root" },
                        authType = authType,
                        encryptedPassword = existing?.encryptedPassword,
                        keyId = if (authType == AuthType.PUBLIC_KEY) selectedKeyId else null,
                        jumpHostId = jumpHostId,
                        tags = tags.trim(),
                        startupCommand = startupCmd.trim(),
                        keepAliveSeconds = keepAlive.toIntOrNull()?.coerceIn(0, 300) ?: 30,
                        colorScheme = existing?.colorScheme ?: "tether_dark",
                        lastConnectedAt = existing?.lastConnectedAt ?: 0L,
                    )
                    onSave(profile, password.takeIf { it.isNotEmpty() }, clearPassword, forwards)
                },
                enabled = hostname.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Save Host")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
