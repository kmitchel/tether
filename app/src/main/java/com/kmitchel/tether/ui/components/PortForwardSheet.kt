package com.kmitchel.tether.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.kmitchel.tether.data.PortForwardRule
import com.kmitchel.tether.data.PortForwardType
import com.kmitchel.tether.ssh.SshSession
import com.kmitchel.tether.ui.theme.TetherColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortForwardSheet(
    session: SshSession,
    onDismiss: () -> Unit,
) {
    val activeForwards by session.activeForwards.collectAsState()
    var type by remember { mutableStateOf(PortForwardType.LOCAL) }
    var bindPort by remember { mutableStateOf("8080") }
    var targetHost by remember { mutableStateOf("127.0.0.1") }
    var targetPort by remember { mutableStateOf("80") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = TetherColors.Surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Port Forwarding", style = MaterialTheme.typography.titleMedium)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PortForwardType.entries.forEach { t ->
                    FilterChip(
                        selected = type == t,
                        onClick = { type = t },
                        label = {
                            Text(
                                when (t) {
                                    PortForwardType.LOCAL -> "-L Local"
                                    PortForwardType.REMOTE -> "-R Remote"
                                    PortForwardType.DYNAMIC -> "-D SOCKS5"
                                },
                            )
                        },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = bindPort,
                    onValueChange = { bindPort = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Bind Port") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                if (type != PortForwardType.DYNAMIC) {
                    OutlinedTextField(
                        value = targetHost,
                        onValueChange = { targetHost = it },
                        label = { Text("Target Host") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f),
                    )
                    OutlinedTextField(
                        value = targetPort,
                        onValueChange = { targetPort = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Target Port") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Button(
                onClick = {
                    val bp = bindPort.toIntOrNull() ?: return@Button
                    val tp = targetPort.toIntOrNull() ?: 0
                    if (bp !in 1..65535) return@Button
                    val rule = PortForwardRule(
                        hostId = session.host.id,
                        type = type,
                        bindHost = "127.0.0.1",
                        bindPort = bp,
                        targetHost = targetHost.ifBlank { "127.0.0.1" },
                        targetPort = tp,
                    )
                    session.startForward(rule)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Start Forward")
            }

            HorizontalDivider(color = TetherColors.Border)

            if (activeForwards.isEmpty()) {
                Text("No active forwards", style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(modifier = Modifier.height(180.dp)) {
                    items(activeForwards) { fw ->
                        val r = fw.rule
                        val label = when (r.type) {
                            PortForwardType.LOCAL -> "-L ${r.bindHost}:${r.bindPort} -> ${r.targetHost}:${r.targetPort}"
                            PortForwardType.REMOTE -> "-R ${r.bindHost}:${r.bindPort} -> ${r.targetHost}:${r.targetPort}"
                            PortForwardType.DYNAMIC -> "-D ${r.bindHost}:${r.bindPort} (SOCKS5)"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, fontFamily = FontFamily.Monospace)
                                fw.error?.let {
                                    Text(it, color = TetherColors.Error, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = fw.active,
                                onCheckedChange = { enable ->
                                    if (enable) session.startForward(r) else session.stopForward(r)
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
