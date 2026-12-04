package com.kmitchel.tether

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.kmitchel.tether.data.HostProfile
import com.kmitchel.tether.service.SshSessionService
import com.kmitchel.tether.ui.MainTab
import com.kmitchel.tether.ui.MainViewModel
import com.kmitchel.tether.ui.components.AuthPromptDialog
import com.kmitchel.tether.ui.components.HostKeyDialog
import com.kmitchel.tether.ui.screens.HostEditorSheet
import com.kmitchel.tether.ui.screens.HostsScreen
import com.kmitchel.tether.ui.screens.KeysScreen
import com.kmitchel.tether.ui.screens.SettingsScreen
import com.kmitchel.tether.ui.screens.SnippetsScreen
import com.kmitchel.tether.ui.screens.TerminalScreen
import com.kmitchel.tether.ui.theme.TetherColors
import com.kmitchel.tether.ui.theme.TetherTheme

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var unlocked by mutableStateOf(false)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? SshSessionService.LocalBinder ?: return
            binder.getService().onDisconnectAllRequested = {
                viewModel.sessionManager.disconnectAll()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        bindService(Intent(this, SshSessionService::class.java), serviceConnection, Context.BIND_AUTO_CREATE)

        val biometricRequired = viewModel.settings.value.biometricLockEnabled && canUseBiometric()
        unlocked = !biometricRequired
        if (biometricRequired) {
            promptBiometric()
        }

        setContent {
            TetherTheme {
                if (!unlocked) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Tether is locked")
                            Button(
                                onClick = { promptBiometric() },
                                modifier = Modifier.padding(top = 12.dp),
                            ) {
                                Text("Unlock")
                            }
                        }
                    }
                    return@TetherTheme
                }

                val hosts by viewModel.hosts.collectAsState()
                val keys by viewModel.keys.collectAsState()
                val knownHosts by viewModel.knownHosts.collectAsState()
                val snippets by viewModel.snippets.collectAsState()
                val settings by viewModel.settings.collectAsState()
                val sessions by viewModel.sessions.collectAsState()
                val activeSessionId by viewModel.activeSessionId.collectAsState()
                val selectedTab by viewModel.selectedTab.collectAsState()
                val inTerminal by viewModel.inTerminal.collectAsState()
                val hostKeyChallenge by viewModel.sessionManager.hostKeyChallenge.collectAsState()
                val authPrompt by viewModel.sessionManager.authPrompt.collectAsState()
                val toastMsg by viewModel.toastMessage.collectAsState()

                var editingHost by remember { mutableStateOf<HostProfile?>(null) }
                var showHostEditor by remember { mutableStateOf(false) }

                LaunchedEffect(toastMsg) {
                    toastMsg?.let {
                        Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                        viewModel.clearToast()
                    }
                }

                LaunchedEffect(settings.hapticBell) {
                    viewModel.sessionManager.bellEvents.collect {
                        if (settings.hapticBell) triggerHapticBell()
                    }
                }

                if (inTerminal && sessions.isNotEmpty()) {
                    BackHandler { viewModel.exitTerminal() }
                    TerminalScreen(
                        sessions = sessions,
                        activeSessionId = activeSessionId,
                        snippets = snippets,
                        settings = settings,
                        onSelectSession = { viewModel.sessionManager.selectSession(it) },
                        onCloseSession = { viewModel.sessionManager.closeSession(it) },
                        onNewSessionForHost = { viewModel.connectHost(it) },
                        onBackToHosts = { viewModel.exitTerminal() },
                        onFontSizeChanged = { sp -> viewModel.updateSettings { it.copy(fontSizeSp = sp) } },
                    )
                } else {
                    Scaffold(
                        containerColor = TetherColors.Background,
                        bottomBar = {
                            NavigationBar(containerColor = TetherColors.Surface) {
                                NavigationBarItem(
                                    selected = selectedTab == MainTab.HOSTS,
                                    onClick = { viewModel.selectTab(MainTab.HOSTS) },
                                    icon = { Icon(Icons.Default.Dns, contentDescription = "Hosts") },
                                    label = { Text("Hosts") },
                                )
                                NavigationBarItem(
                                    selected = selectedTab == MainTab.KEYS,
                                    onClick = { viewModel.selectTab(MainTab.KEYS) },
                                    icon = { Icon(Icons.Default.Key, contentDescription = "Keys") },
                                    label = { Text("Keys") },
                                )
                                NavigationBarItem(
                                    selected = selectedTab == MainTab.SNIPPETS,
                                    onClick = { viewModel.selectTab(MainTab.SNIPPETS) },
                                    icon = { Icon(Icons.Default.Code, contentDescription = "Snippets") },
                                    label = { Text("Snippets") },
                                )
                                NavigationBarItem(
                                    selected = selectedTab == MainTab.SETTINGS,
                                    onClick = { viewModel.selectTab(MainTab.SETTINGS) },
                                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                                    label = { Text("Settings") },
                                )
                            }
                        },
                    ) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            when (selectedTab) {
                                MainTab.HOSTS -> HostsScreen(
                                    hosts = hosts,
                                    keys = keys,
                                    sessions = sessions,
                                    activeSessionId = activeSessionId,
                                    onQuickConnect = { viewModel.quickConnect(it) },
                                    onConnectHost = { viewModel.connectHost(it) },
                                    onOpenSession = { viewModel.openTerminal(it) },
                                    onCloseSession = { viewModel.sessionManager.closeSession(it) },
                                    onEditHost = { host ->
                                        editingHost = host
                                        showHostEditor = true
                                    },
                                    onDuplicateHost = { viewModel.duplicateHost(it) },
                                    onDeleteHost = { viewModel.deleteHost(it) },
                                )
                                MainTab.KEYS -> KeysScreen(
                                    keys = keys,
                                    onGenerateKey = { name, alg, pass -> viewModel.generateKey(name, alg, pass) },
                                    onImportKey = { name, pem, pass -> viewModel.importKey(name, pem, pass) },
                                    onDeleteKey = { viewModel.deleteKey(it) },
                                )
                                MainTab.SNIPPETS -> SnippetsScreen(
                                    snippets = snippets,
                                    onRunSnippet = { viewModel.runSnippetInActiveTerminal(it) },
                                    onSaveSnippet = { viewModel.saveSnippet(it) },
                                    onDeleteSnippet = { viewModel.deleteSnippet(it) },
                                )
                                MainTab.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    knownHosts = knownHosts,
                                    onUpdateSettings = { viewModel.updateSettings(it) },
                                    onRevokeKnownHost = { viewModel.revokeKnownHost(it) },
                                    onImportSshConfig = { viewModel.importOpenSshConfig(it) },
                                    onExportSshConfig = { viewModel.exportOpenSshConfig() },
                                )
                            }
                        }
                    }
                }

                if (showHostEditor) {
                    HostEditorSheet(
                        existing = editingHost,
                        allHosts = hosts,
                        keys = keys,
                        repository = viewModel.repository,
                        onSave = { host, pw, clearPw, forwards ->
                            showHostEditor = false
                            viewModel.saveHost(host, pw, clearPw, forwards)
                        },
                        onDismiss = { showHostEditor = false },
                    )
                }

                hostKeyChallenge?.let { challenge ->
                    HostKeyDialog(
                        challenge = challenge,
                        onDecision = { accepted -> viewModel.sessionManager.resolveHostKeyChallenge(accepted) },
                    )
                }

                authPrompt?.let { req ->
                    AuthPromptDialog(
                        request = req,
                        onSubmit = { response -> viewModel.sessionManager.resolveAuthPrompt(response) },
                    )
                }
            }
        }
    }

    private fun canUseBiometric(): Boolean {
        val bm = BiometricManager.from(this)
        val res = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
        return res == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun promptBiometric() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Tether")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
            .build()
        prompt.authenticate(info)
    }

    private fun triggerHapticBell() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    override fun onDestroy() {
        runCatching { unbindService(serviceConnection) }
        super.onDestroy()
    }
}
