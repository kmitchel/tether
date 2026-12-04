package com.kmitchel.tether.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmitchel.tether.ssh.AuthPromptRequest
import com.kmitchel.tether.ssh.HostKeyChallenge
import com.kmitchel.tether.ui.theme.TetherColors

@Composable
fun HostKeyDialog(
    challenge: HostKeyChallenge,
    onDecision: (Boolean) -> Unit,
) {
    AlertDialog(
        onDismissRequest = { onDecision(false) },
        containerColor = TetherColors.Surface,
        title = {
            Text(
                text = if (challenge.isMismatch) "HOST KEY CHANGED" else "Verify Host Key",
                color = if (challenge.isMismatch) TetherColors.Error else TetherColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (challenge.isMismatch) {
                    Text(
                        text = "WARNING: Remote host identification has changed. This could indicate a man-in-the-middle attack.",
                        color = TetherColors.Error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    challenge.previousFingerprint?.let { prev ->
                        Text("Previous: $prev", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        text = "Trust ${challenge.hostPort} (${challenge.keyType})?",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    text = challenge.fingerprintSha256,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = TetherColors.Accent,
                )
                Text(
                    text = challenge.randomArt,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    color = TetherColors.TextPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TetherColors.Background, RoundedCornerShape(6.dp))
                        .border(1.dp, TetherColors.Border, RoundedCornerShape(6.dp))
                        .padding(8.dp),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onDecision(true) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (challenge.isMismatch) TetherColors.Error else TetherColors.Accent,
                ),
            ) {
                Text(if (challenge.isMismatch) "Trust Anyway" else "Trust & Connect")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = { onDecision(false) }) {
                Text("Reject")
            }
        },
    )
}

@Composable
fun AuthPromptDialog(
    request: AuthPromptRequest,
    onSubmit: (String?) -> Unit,
) {
    var input by remember(request.sessionId, request.prompt) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { onSubmit(null) },
        containerColor = TetherColors.Surface,
        title = {
            Text(request.title.ifBlank { "Authentication" }, style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Column {
                Text(request.prompt, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = true,
                    visualTransformation = if (request.echo) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = if (request.echo) KeyboardType.Text else KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onSubmit(input) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(input) }) {
                Text("Submit")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = { onSubmit(null) }) {
                Text("Cancel")
            }
        },
    )
}
