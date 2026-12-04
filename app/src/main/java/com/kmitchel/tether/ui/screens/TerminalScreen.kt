package com.kmitchel.tether.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmitchel.tether.data.CommandSnippet
import com.kmitchel.tether.data.HostProfile
import com.kmitchel.tether.data.TetherSettings
import com.kmitchel.tether.ssh.SessionState
import com.kmitchel.tether.ssh.SshSession
import com.kmitchel.tether.terminal.KeyEncoder
import com.kmitchel.tether.terminal.TerminalThemes
import com.kmitchel.tether.ui.components.PortForwardSheet
import com.kmitchel.tether.ui.components.SftpSheet
import com.kmitchel.tether.ui.components.TerminalView
import com.kmitchel.tether.ui.theme.TetherColors

@Composable
fun TerminalScreen(
    sessions: List<SshSession>,
    activeSessionId: String?,
    snippets: List<CommandSnippet>,
    settings: TetherSettings,
    onSelectSession: (String) -> Unit,
    onCloseSession: (String) -> Unit,
    onNewSessionForHost: (HostProfile) -> Unit,
    onBackToHosts: () -> Unit,
    onFontSizeChanged: (Float) -> Unit,
) {
    val context = LocalContext.current
    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.lastOrNull()

    var stickyCtrl by remember { mutableStateOf(false) }
    var stickyAlt by remember { mutableStateOf(false) }
    var showSftp by remember { mutableStateOf(false) }
    var showForwards by remember { mutableStateOf(false) }
    var showSnippetsMenu by remember { mutableStateOf(false) }
    var showNewTabMenu by remember { mutableStateOf(false) }

    if (activeSession == null) {
        onBackToHosts()
        return
    }

    val state by activeSession.state.collectAsState()
    val theme = remember(settings.colorSchemeId, activeSession.host.colorScheme) {
        TerminalThemes.byId(settings.colorSchemeId)
    }
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TetherColors.Background)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
    ) {
        // Minimalist Top Session Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(TetherColors.Surface)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tabLabels = sessions.map { it.host.alias.ifBlank { it.host.hostname } }
                val tabLabelCounts = tabLabels.groupingBy { it }.eachCount()
                val seenTabLabels = mutableMapOf<String, Int>()
                sessions.forEachIndexed { idx, sess ->
                    val rawLabel = tabLabels[idx]
                    val occ = (seenTabLabels[rawLabel] ?: 0) + 1
                    seenTabLabels[rawLabel] = occ
                    val sTitle = if ((tabLabelCounts[rawLabel] ?: 1) > 1) "$rawLabel #$occ" else rawLabel
                    key(sess.id) {
                        val sState by sess.state.collectAsState()
                        val isSelected = sess.id == activeSession.id
                        val dotColor = when (sState) {
                            SessionState.CONNECTED -> TetherColors.Connected
                            SessionState.CONNECTING -> TetherColors.Connecting
                            SessionState.ERROR -> TetherColors.Error
                            SessionState.DISCONNECTED -> TetherColors.TextSecondary
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSelected) TetherColors.SurfaceElevated else TetherColors.Surface)
                                .border(
                                    1.dp,
                                    if (isSelected) TetherColors.Accent else TetherColors.Border,
                                    RoundedCornerShape(6.dp),
                                )
                                .clickable { onSelectSession(sess.id) }
                                .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(sTitle, fontSize = 12.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Tab",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onCloseSession(sess.id) },
                                tint = TetherColors.TextSecondary,
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { showNewTabMenu = true }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Add, contentDescription = "New Session", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(
                        expanded = showNewTabMenu,
                        onDismissRequest = { showNewTabMenu = false },
                        containerColor = TetherColors.SurfaceElevated,
                    ) {
                        val hostLabel = activeSession.host.alias.ifBlank { activeSession.host.hostname }
                        DropdownMenuItem(
                            text = { Text("New $hostLabel session") },
                            onClick = {
                                showNewTabMenu = false
                                onNewSessionForHost(activeSession.host)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("All hosts...") },
                            onClick = {
                                showNewTabMenu = false
                                onBackToHosts()
                            },
                        )
                    }
                }
            }

            if (state != SessionState.CONNECTED && state != SessionState.CONNECTING) {
                IconButton(
                    onClick = { activeSession.connect(activeSession.buffer.cols, activeSession.buffer.rows) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reconnect", tint = TetherColors.Accent, modifier = Modifier.size(18.dp))
                }
            }

            IconButton(
                onClick = { showSftp = true },
                enabled = state == SessionState.CONNECTED,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = "SFTP", modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = { showForwards = true },
                enabled = state == SessionState.CONNECTED,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = "Port Forwards", modifier = Modifier.size(18.dp))
            }
            Box {
                IconButton(onClick = { showSnippetsMenu = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Code, contentDescription = "Snippets", modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = showSnippetsMenu,
                    onDismissRequest = { showSnippetsMenu = false },
                    containerColor = TetherColors.SurfaceElevated,
                ) {
                    if (snippets.isEmpty()) {
                        DropdownMenuItem(text = { Text("No snippets saved") }, onClick = { showSnippetsMenu = false })
                    } else {
                        snippets.forEach { snip ->
                            DropdownMenuItem(
                                text = { Text(snip.title) },
                                onClick = {
                                    showSnippetsMenu = false
                                    val payload = if (snip.sendNewline) snip.command.trimEnd() + "\r" else snip.command
                                    activeSession.sendText(payload)
                                },
                            )
                        }
                    }
                }
            }
            IconButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clipText = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (!clipText.isNullOrEmpty()) {
                        if (activeSession.buffer.bracketedPaste) {
                            activeSession.sendText("\u001B[200~$clipText\u001B[201~")
                        } else {
                            activeSession.sendText(clipText)
                        }
                    }
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Default.ContentPaste, contentDescription = "Paste", modifier = Modifier.size(18.dp))
            }
        }

        HorizontalDivider(color = TetherColors.Border)

        // Full-bleed Terminal Canvas
        key(activeSession.id) {
        TerminalView(
            buffer = activeSession.buffer,
            theme = theme,
            cursorStyle = settings.cursorStyle,
            fontSizeSp = settings.fontSizeSp,
            stickyCtrl = stickyCtrl,
            stickyAlt = stickyAlt,
            onModifiersConsumed = {
                stickyCtrl = false
                stickyAlt = false
            },
            onSendBytes = { bytes -> activeSession.sendBytes(bytes) },
            onGridSizeChanged = { cols, rows -> activeSession.resize(cols, rows) },
            onFontSizeChanged = onFontSizeChanged,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        }

        // Sticky Extra-Keys Bar (only visible while soft keyboard is open)
        if (isImeVisible) {
            HorizontalDivider(color = TetherColors.Border)
            ExtraKeysBar(
                stickyCtrl = stickyCtrl,
                stickyAlt = stickyAlt,
                onToggleCtrl = { stickyCtrl = !stickyCtrl },
                onToggleAlt = { stickyAlt = !stickyAlt },
                onSpecialKey = { key ->
                    val appCursor = activeSession.buffer.applicationCursorKeys
                    val bytes = KeyEncoder.encodeSpecialKey(key, appCursor, stickyCtrl, stickyAlt)
                    activeSession.sendBytes(bytes)
                    stickyCtrl = false
                    stickyAlt = false
                },
                onTextKey = { ch ->
                    val bytes = KeyEncoder.encodeText(ch, ctrl = stickyCtrl, alt = stickyAlt)
                    activeSession.sendBytes(bytes)
                    stickyCtrl = false
                    stickyAlt = false
                },
            )
        }
    }

    if (showSftp) {
        val sftp = activeSession.getSftpClient()
        if (sftp != null) {
            SftpSheet(sftp = sftp, onDismiss = { showSftp = false })
        } else {
            showSftp = false
        }
    }

    if (showForwards) {
        PortForwardSheet(session = activeSession, onDismiss = { showForwards = false })
    }
}

@Composable
private fun ExtraKeysBar(
    stickyCtrl: Boolean,
    stickyAlt: Boolean,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onSpecialKey: (KeyEncoder.SpecialKey) -> Unit,
    onTextKey: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TetherColors.Surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ExtraKeyChip("ESC") { onSpecialKey(KeyEncoder.SpecialKey.ESCAPE) }
        ExtraKeyChip("TAB") { onSpecialKey(KeyEncoder.SpecialKey.TAB) }
        ExtraKeyChip("CTRL", active = stickyCtrl, onClick = onToggleCtrl)
        ExtraKeyChip("ALT", active = stickyAlt, onClick = onToggleAlt)
        ExtraKeyChip("↑") { onSpecialKey(KeyEncoder.SpecialKey.UP) }
        ExtraKeyChip("↓") { onSpecialKey(KeyEncoder.SpecialKey.DOWN) }
        ExtraKeyChip("←") { onSpecialKey(KeyEncoder.SpecialKey.LEFT) }
        ExtraKeyChip("→") { onSpecialKey(KeyEncoder.SpecialKey.RIGHT) }
        ExtraKeyChip("|") { onTextKey("|") }
        ExtraKeyChip("/") { onTextKey("/") }
        ExtraKeyChip("-") { onTextKey("-") }
        ExtraKeyChip("~") { onTextKey("~") }
        ExtraKeyChip("HOME") { onSpecialKey(KeyEncoder.SpecialKey.HOME) }
        ExtraKeyChip("END") { onSpecialKey(KeyEncoder.SpecialKey.END) }
        ExtraKeyChip("PGUP") { onSpecialKey(KeyEncoder.SpecialKey.PAGE_UP) }
        ExtraKeyChip("PGDN") { onSpecialKey(KeyEncoder.SpecialKey.PAGE_DOWN) }
    }
}

@Composable
private fun ExtraKeyChip(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) TetherColors.Accent else TetherColors.SurfaceElevated)
            .border(1.dp, if (active) TetherColors.Accent else TetherColors.Border, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = if (active) TetherColors.Background else TetherColors.TextPrimary,
        )
    }
}
