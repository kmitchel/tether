package com.kmitchel.tether.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kmitchel.tether.data.HostProfile
import com.kmitchel.tether.data.SshKeyRecord
import com.kmitchel.tether.ssh.SessionState
import com.kmitchel.tether.ssh.SshSession
import com.kmitchel.tether.ui.theme.TetherColors

@Composable
fun HostsScreen(
    hosts: List<HostProfile>,
    keys: List<SshKeyRecord>,
    sessions: List<SshSession>,
    onQuickConnect: (String) -> Unit,
    onConnectHost: (HostProfile) -> Unit,
    onOpenSession: (String) -> Unit,
    onEditHost: (HostProfile?) -> Unit,
    onDuplicateHost: (HostProfile) -> Unit,
    onDeleteHost: (HostProfile) -> Unit,
) {
    var quickConnectInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<String?>(null) }

    val allTags = remember(hosts) {
        hosts.flatMap { it.tags.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }

    val filteredHosts = remember(hosts, searchQuery, selectedTag) {
        hosts.filter { h ->
            val matchesQuery = searchQuery.isBlank() ||
                h.alias.contains(searchQuery, ignoreCase = true) ||
                h.hostname.contains(searchQuery, ignoreCase = true) ||
                h.username.contains(searchQuery, ignoreCase = true)
            val matchesTag = selectedTag == null ||
                h.tags.split(',').map { it.trim() }.contains(selectedTag)
            matchesQuery && matchesTag
        }
    }

    Scaffold(
        containerColor = TetherColors.Background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onEditHost(null) },
                containerColor = TetherColors.Accent,
                contentColor = TetherColors.Background,
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Host")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Quick Connect bar
            OutlinedTextField(
                value = quickConnectInput,
                onValueChange = { quickConnectInput = it },
                placeholder = { Text("Quick connect: user@host[:port]") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Bolt, contentDescription = null, tint = TetherColors.Accent) },
                trailingIcon = {
                    if (quickConnectInput.isNotBlank()) {
                        IconButton(onClick = {
                            onQuickConnect(quickConnectInput)
                            quickConnectInput = ""
                        }) {
                            Icon(Icons.Default.Terminal, contentDescription = "Connect", tint = TetherColors.Connected)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    if (quickConnectInput.isNotBlank()) {
                        onQuickConnect(quickConnectInput)
                        quickConnectInput = ""
                    }
                }),
                modifier = Modifier.fillMaxWidth(),
            )

            // Active sessions jump bar
            if (sessions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sessions.forEach { session ->
                        val state by session.state.collectAsState()
                        val title by session.title.collectAsState()
                        val dotColor = when (state) {
                            SessionState.CONNECTED -> TetherColors.Connected
                            SessionState.CONNECTING -> TetherColors.Connecting
                            SessionState.ERROR -> TetherColors.Error
                            SessionState.DISCONNECTED -> TetherColors.TextSecondary
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(TetherColors.SurfaceElevated)
                                .border(1.dp, TetherColors.Border, RoundedCornerShape(8.dp))
                                .clickable { onOpenSession(session.id) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }

            // Search bar
            if (hosts.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Filter hosts...") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Tag filter chips
            if (allTags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedTag == null,
                        onClick = { selectedTag = null },
                        label = { Text("All") },
                    )
                    allTags.forEach { tag ->
                        FilterChip(
                            selected = selectedTag == tag,
                            onClick = { selectedTag = if (selectedTag == tag) null else tag },
                            label = { Text(tag) },
                        )
                    }
                }
            }

            if (filteredHosts.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    Text(
                        text = if (hosts.isEmpty()) "Tap + to add a host or use Quick Connect above" else "No matching hosts",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredHosts, key = { it.id }) { host ->
                        val activeSession = sessions.firstOrNull { it.host.id == host.id }
                        val sessionState = activeSession?.state?.collectAsState()?.value
                        HostCard(
                            host = host,
                            keyName = keys.firstOrNull { it.id == host.keyId }?.name,
                            sessionState = sessionState,
                            onConnect = { onConnectHost(host) },
                            onEdit = { onEditHost(host) },
                            onDuplicate = { onDuplicateHost(host) },
                            onDelete = { onDeleteHost(host) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HostCard(
    host: HostProfile,
    keyName: String?,
    sessionState: SessionState?,
    onConnect: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val statusColor = when (sessionState) {
        SessionState.CONNECTED -> TetherColors.Connected
        SessionState.CONNECTING -> TetherColors.Connecting
        SessionState.ERROR -> TetherColors.Error
        else -> TetherColors.Border
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(TetherColors.Surface)
            .border(1.dp, TetherColors.Border, RoundedCornerShape(10.dp))
            .clickable(onClick = onConnect)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(statusColor),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = host.alias.ifBlank { host.hostname },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            val portSuffix = if (host.port != 22) ":${host.port}" else ""
            val authBadge = keyName ?: host.authType.name.lowercase()
            Text(
                text = "${host.username}@${host.hostname}$portSuffix  •  $authBadge",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = TetherColors.TextSecondary)
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = TetherColors.SurfaceElevated,
            ) {
                DropdownMenuItem(text = { Text("Connect") }, onClick = { menuExpanded = false; onConnect() })
                DropdownMenuItem(text = { Text("Edit") }, onClick = { menuExpanded = false; onEdit() })
                DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menuExpanded = false; onDuplicate() })
                DropdownMenuItem(
                    text = { Text("Delete", color = TetherColors.Error) },
                    onClick = { menuExpanded = false; onDelete() },
                )
            }
        }
    }
}
