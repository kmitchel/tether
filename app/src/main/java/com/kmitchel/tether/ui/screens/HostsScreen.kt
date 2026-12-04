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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    activeSessionId: String?,
    onQuickConnect: (String) -> Unit,
    onConnectHost: (HostProfile) -> Unit,
    onOpenSession: (String) -> Unit,
    onCloseSession: (String) -> Unit,
    onEditHost: (HostProfile?) -> Unit,
    onDuplicateHost: (HostProfile) -> Unit,
    onDeleteHost: (HostProfile) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<String?>(null) }

    val allTags = remember(hosts) {
        hosts.flatMap { it.tags.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }

    val filteredHosts = remember(hosts, query, selectedTag) {
        hosts.filter { h ->
            val matchesQuery = query.isBlank() ||
                h.alias.contains(query, ignoreCase = true) ||
                h.hostname.contains(query, ignoreCase = true) ||
                h.username.contains(query, ignoreCase = true)
            val matchesTag = selectedTag == null ||
                h.tags.split(',').map { it.trim() }.contains(selectedTag)
            matchesQuery && matchesTag
        }
    }

    fun submitOmnibox() {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        if (filteredHosts.size == 1 && !trimmed.contains('@') && !trimmed.contains(':')) {
            onConnectHost(filteredHosts.first())
        } else {
            onQuickConnect(trimmed)
        }
        query = ""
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text("Hosts", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search hosts or user@host[:port]") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TetherColors.TextSecondary) },
                    trailingIcon = {
                        if (query.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { submitOmnibox() }) {
                                    Icon(Icons.Default.Terminal, contentDescription = "Quick Connect", tint = TetherColors.Connected)
                                }
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submitOmnibox() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (sessions.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(4.dp))
                    SectionHeader("ACTIVE · ${sessions.size}")
                    Spacer(Modifier.height(6.dp))
                    val hostLabels = sessions.map { it.host.alias.ifBlank { it.host.hostname } }
                    val labelCounts = hostLabels.groupingBy { it }.eachCount()
                    val seenLabels = mutableMapOf<String, Int>()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(TetherColors.Surface)
                            .border(1.dp, TetherColors.Border, RoundedCornerShape(12.dp)),
                    ) {
                        sessions.forEachIndexed { idx, session ->
                            val rawLabel = hostLabels[idx]
                            val occ = (seenLabels[rawLabel] ?: 0) + 1
                            seenLabels[rawLabel] = occ
                            val displayName = if ((labelCounts[rawLabel] ?: 1) > 1) "$rawLabel #$occ" else rawLabel
                            key(session.id) {
                                ActiveSessionRow(
                                    session = session,
                                    displayName = displayName,
                                    isCurrent = session.id == activeSessionId,
                                    onResume = { onOpenSession(session.id) },
                                    onClose = { onCloseSession(session.id) },
                                )
                            }
                            if (idx < sessions.lastIndex) {
                                HorizontalDivider(color = TetherColors.Border.copy(alpha = 0.6f))
                            }
                        }
                    }
                }
            }

            if (allTags.isNotEmpty()) {
                item {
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
            }

            item {
                Spacer(Modifier.height(4.dp))
                SectionHeader("SAVED · ${filteredHosts.size}")
            }

            if (filteredHosts.isEmpty()) {
                item {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                    ) {
                        Text(
                            text = if (hosts.isEmpty()) "Tap + to save a host, or enter user@host above" else "No matching hosts",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            } else {
                items(filteredHosts, key = { it.id }) { host ->
                    val hostSessions = sessions.filter { host.id > 0L && it.host.id == host.id }
                    val liveSessions = hostSessions.filter { sess ->
                        val st = sess.state.collectAsState().value
                        st == SessionState.CONNECTED || st == SessionState.CONNECTING
                    }
                    val latestLive = liveSessions.firstOrNull { it.id == activeSessionId } ?: liveSessions.lastOrNull()
                    val sessionState = latestLive?.state?.collectAsState()?.value
                    HostCard(
                        host = host,
                        keyName = keys.firstOrNull { it.id == host.keyId }?.name,
                        liveCount = liveSessions.size,
                        sessionState = sessionState,
                        onPrimaryTap = {
                            if (latestLive != null) {
                                onOpenSession(latestLive.id)
                            } else {
                                onConnectHost(host)
                            }
                        },
                        onNewSession = { onConnectHost(host) },
                        onEdit = { onEditHost(host) },
                        onDuplicate = { onDuplicateHost(host) },
                        onDelete = { onDeleteHost(host) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveSessionRow(
    session: SshSession,
    displayName: String,
    isCurrent: Boolean,
    onResume: () -> Unit,
    onClose: () -> Unit,
) {
    val state by session.state.collectAsState()
    val windowTitle by session.title.collectAsState()
    val stateColor = when (state) {
        SessionState.CONNECTED -> TetherColors.Connected
        SessionState.CONNECTING -> TetherColors.Connecting
        SessionState.ERROR -> TetherColors.Error
        SessionState.DISCONNECTED -> TetherColors.TextSecondary
    }
    val stateLabel = when (state) {
        SessionState.CONNECTED -> "Connected"
        SessionState.CONNECTING -> "Connecting"
        SessionState.ERROR -> "Error"
        SessionState.DISCONNECTED -> "Disconnected"
    }
    val portSuffix = if (session.host.port != 22) ":${session.host.port}" else ""
    val endpoint = "${session.host.username}@${session.host.hostname}$portSuffix"
    val subtitle = if (windowTitle.isNotBlank() && windowTitle != displayName && windowTitle != session.host.hostname) {
        "$endpoint  ·  $windowTitle"
    } else {
        "$endpoint  ·  $stateLabel"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isCurrent) TetherColors.SurfaceElevated else TetherColors.Surface)
            .clickable(onClick = onResume)
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(TetherColors.Background)
                .border(1.dp, stateColor.copy(alpha = 0.45f), CircleShape),
        ) {
            Icon(
                imageVector = Icons.Default.Terminal,
                contentDescription = null,
                tint = stateColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close session",
                tint = TetherColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = TetherColors.TextSecondary,
    )
}

@Composable
private fun HostCard(
    host: HostProfile,
    keyName: String?,
    liveCount: Int,
    sessionState: SessionState?,
    onPrimaryTap: () -> Unit,
    onNewSession: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isLive = liveCount > 0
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
            .clip(RoundedCornerShape(12.dp))
            .background(TetherColors.Surface)
            .border(1.dp, TetherColors.Border, RoundedCornerShape(12.dp))
            .clickable(onClick = onPrimaryTap)
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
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
            val subtitle = buildAnnotatedString {
                append("${host.username}@${host.hostname}$portSuffix")
                if (isLive) {
                    append("  ·  ")
                    withStyle(SpanStyle(color = TetherColors.Connected, fontWeight = FontWeight.Medium)) {
                        append(if (liveCount > 1) "$liveCount live" else "live")
                    }
                } else {
                    append("  ·  $authBadge")
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isLive) {
            IconButton(onClick = onNewSession, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "New parallel session",
                    tint = TetherColors.Accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Box {
            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Options",
                    tint = TetherColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = TetherColors.SurfaceElevated,
            ) {
                if (isLive) {
                    DropdownMenuItem(text = { Text("Resume") }, onClick = { menuExpanded = false; onPrimaryTap() })
                    DropdownMenuItem(text = { Text("New Session") }, onClick = { menuExpanded = false; onNewSession() })
                } else {
                    DropdownMenuItem(text = { Text("Connect") }, onClick = { menuExpanded = false; onNewSession() })
                }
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
