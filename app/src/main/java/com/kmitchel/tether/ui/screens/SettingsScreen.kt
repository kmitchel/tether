package com.kmitchel.tether.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmitchel.tether.data.KnownHostEntry
import com.kmitchel.tether.data.TetherSettings
import com.kmitchel.tether.terminal.CursorStyle
import com.kmitchel.tether.terminal.TerminalThemes
import com.kmitchel.tether.ui.theme.TetherColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: TetherSettings,
    knownHosts: List<KnownHostEntry>,
    onUpdateSettings: ((TetherSettings) -> TetherSettings) -> Unit,
    onRevokeKnownHost: (String) -> Unit,
    onImportSshConfig: (String) -> Unit,
    onExportSshConfig: suspend () -> String,
) {
    val scope = rememberCoroutineScope()
    var showImportConfig by remember { mutableStateOf(false) }
    var exportedConfig by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)

        // Font size
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(TetherColors.Surface)
                .border(1.dp, TetherColors.Border, RoundedCornerShape(10.dp))
                .padding(14.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Terminal Font Size", style = MaterialTheme.typography.titleMedium)
                Text("${settings.fontSizeSp.roundToInt()} sp", fontFamily = FontFamily.Monospace)
            }
            Slider(
                value = settings.fontSizeSp,
                onValueChange = { v -> onUpdateSettings { it.copy(fontSizeSp = v) } },
                valueRange = 8f..24f,
            )

            Spacer(Modifier.height(6.dp))
            Text("Cursor Style", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CursorStyle.entries.forEach { style ->
                    FilterChip(
                        selected = settings.cursorStyle == style,
                        onClick = { onUpdateSettings { it.copy(cursorStyle = style) } },
                        label = { Text(style.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    )
                }
            }
        }

        // Color schemes
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(TetherColors.Surface)
                .border(1.dp, TetherColors.Border, RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Color Scheme", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TerminalThemes.all.forEach { theme ->
                    val selected = settings.colorSchemeId == theme.id
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(theme.background))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) TetherColors.Accent else TetherColors.Border,
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable { onUpdateSettings { it.copy(colorSchemeId = theme.id) } }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(theme.displayName, color = Color(theme.foreground), fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(1, 2, 3, 4, 5, 6).forEach { idx ->
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(theme.ansi16[idx])),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Toggles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(TetherColors.Surface)
                .border(1.dp, TetherColors.Border, RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingToggle("Haptic Bell", "Vibrate on terminal BEL (\\a)", settings.hapticBell) { v ->
                onUpdateSettings { it.copy(hapticBell = v) }
            }
            HorizontalDivider(color = TetherColors.Border.copy(alpha = 0.5f))
            SettingToggle("Background Wake Lock", "Keep CPU awake while sessions are open", settings.wakeLockEnabled) { v ->
                onUpdateSettings { it.copy(wakeLockEnabled = v) }
            }
            HorizontalDivider(color = TetherColors.Border.copy(alpha = 0.5f))
            SettingToggle("Biometric App Lock", "Require fingerprint/face unlock on launch", settings.biometricLockEnabled) { v ->
                onUpdateSettings { it.copy(biometricLockEnabled = v) }
            }
        }

        // OpenSSH Config Import / Export
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { showImportConfig = true }, modifier = Modifier.weight(1f)) {
                Text("Import ~/.ssh/config")
            }
            OutlinedButton(
                onClick = {
                    scope.launch { exportedConfig = onExportSshConfig() }
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("Export ~/.ssh/config")
            }
        }

        // Known Hosts
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(TetherColors.Surface)
                .border(1.dp, TetherColors.Border, RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Trusted Host Keys (${knownHosts.size})", style = MaterialTheme.typography.titleMedium)
            if (knownHosts.isEmpty()) {
                Text("No trusted hosts yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                knownHosts.forEach { kh ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(kh.hostPort, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                            Text("${kh.keyType}  ${kh.fingerprintSha256}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                        IconButton(onClick = { onRevokeKnownHost(kh.hostPort) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Revoke", tint = TetherColors.Error)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showImportConfig) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportConfig = false },
            containerColor = TetherColors.Surface,
            title = { Text("Import OpenSSH Config") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Paste ~/.ssh/config contents") },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImportConfig = false
                        onImportSshConfig(text)
                    },
                    enabled = text.isNotBlank(),
                ) { Text("Import") }
            },
            dismissButton = {
                TextButton(onClick = { showImportConfig = false }) { Text("Cancel") }
            },
        )
    }

    exportedConfig?.let { cfg ->
        AlertDialog(
            onDismissRequest = { exportedConfig = null },
            containerColor = TetherColors.Surface,
            title = { Text("Exported OpenSSH Config") },
            text = {
                Text(
                    text = cfg,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(TetherColors.Background, RoundedCornerShape(6.dp))
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { exportedConfig = null }) { Text("Done") }
            },
        )
    }
}

@Composable
private fun SettingToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
