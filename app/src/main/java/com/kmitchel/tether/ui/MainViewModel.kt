package com.kmitchel.tether.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kmitchel.tether.data.AppDatabase
import com.kmitchel.tether.data.AuthType
import com.kmitchel.tether.data.CommandSnippet
import com.kmitchel.tether.data.HostProfile
import com.kmitchel.tether.data.KnownHostEntry
import com.kmitchel.tether.data.PortForwardRule
import com.kmitchel.tether.data.PreferencesStore
import com.kmitchel.tether.data.SshConfigParser
import com.kmitchel.tether.data.SshKeyAlgorithm
import com.kmitchel.tether.data.SshKeyRecord
import com.kmitchel.tether.data.TetherRepository
import com.kmitchel.tether.data.TetherSettings
import com.kmitchel.tether.security.AndroidKeystoreVault
import com.kmitchel.tether.service.SshSessionService
import com.kmitchel.tether.ssh.SessionManager
import com.kmitchel.tether.ssh.SshKeyGenerator
import com.kmitchel.tether.ssh.SshSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MainTab {
    HOSTS,
    KEYS,
    SNIPPETS,
    SETTINGS,
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val repository = TetherRepository(
        db = AppDatabase.getInstance(application),
        vault = AndroidKeystoreVault(),
        preferences = PreferencesStore(application),
    )

    val sessionManager = SessionManager(
        repository = repository,
        onActiveCountChanged = { count ->
            val holdWakeLock = repository.preferences.settings.value.wakeLockEnabled
            SshSessionService.sync(getApplication(), count, holdWakeLock)
        },
    )

    val hosts: StateFlow<List<HostProfile>> = repository.observeHosts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val keys: StateFlow<List<SshKeyRecord>> = repository.observeKeys()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val knownHosts: StateFlow<List<KnownHostEntry>> = repository.observeKnownHosts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val snippets: StateFlow<List<CommandSnippet>> = repository.observeSnippets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<TetherSettings> = repository.preferences.settings
    val sessions: StateFlow<List<SshSession>> = sessionManager.sessions
    val activeSessionId: StateFlow<String?> = sessionManager.activeSessionId

    private val _selectedTab = MutableStateFlow(MainTab.HOSTS)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _inTerminal = MutableStateFlow(false)
    val inTerminal: StateFlow<Boolean> = _inTerminal.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
        _inTerminal.value = false
    }

    fun openTerminal(sessionId: String? = null) {
        if (sessionId != null) {
            sessionManager.selectSession(sessionId)
        }
        _inTerminal.value = true
    }

    fun exitTerminal() {
        _inTerminal.value = false
    }

    fun connectHost(host: HostProfile) {
        sessionManager.openSession(host)
        _inTerminal.value = true
    }

    fun quickConnect(spec: String) {
        val parsed = parseQuickConnect(spec)
        if (parsed == null) {
            _toastMessage.value = "Enter user@host[:port]"
            return
        }
        connectHost(parsed)
    }

    fun parseQuickConnect(raw: String): HostProfile? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val userPart = if (trimmed.contains('@')) trimmed.substringBefore('@').ifBlank { "root" } else "root"
        val hostPortPart = if (trimmed.contains('@')) trimmed.substringAfter('@') else trimmed
        if (hostPortPart.isBlank()) return null

        val lastColon = hostPortPart.lastIndexOf(':')
        val (host, port) = if (lastColon > 0 && !hostPortPart.endsWith("]")) {
            val h = hostPortPart.substring(0, lastColon).trim('[', ']')
            val p = hostPortPart.substring(lastColon + 1).toIntOrNull()?.coerceIn(1, 65535) ?: 22
            h to p
        } else {
            hostPortPart.trim('[', ']') to 22
        }
        if (host.isBlank()) return null
        return HostProfile(
            alias = "$userPart@$host",
            hostname = host,
            port = port,
            username = userPart,
            authType = AuthType.PASSWORD,
            keepAliveSeconds = settings.value.defaultKeepAliveSeconds,
            colorScheme = settings.value.colorSchemeId,
        )
    }

    fun saveHost(
        host: HostProfile,
        plainPassword: String?,
        clearPassword: Boolean,
        forwards: List<PortForwardRule>,
    ) {
        viewModelScope.launch {
            repository.saveHost(host, plainPassword, clearPassword, forwards)
        }
    }

    fun deleteHost(host: HostProfile) {
        viewModelScope.launch { repository.deleteHost(host) }
    }

    fun duplicateHost(host: HostProfile) {
        viewModelScope.launch {
            val forwards = repository.getForwardsForHost(host.id)
            val copy = host.copy(id = 0, alias = "${host.alias} (copy)", lastConnectedAt = 0L)
            repository.saveHost(copy, plainPassword = null, clearPassword = false, forwards = forwards)
        }
    }

    fun generateKey(name: String, algorithm: SshKeyAlgorithm, passphrase: String?) {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val gen = SshKeyGenerator.generate(
                    algorithm = algorithm,
                    comment = "$name@tether",
                    passphrase = passphrase,
                )
                repository.saveKey(
                    name = name.ifBlank { "${algorithm.name.lowercase()}-key" },
                    algorithm = gen.algorithm,
                    publicKey = gen.publicKey,
                    privateKeyPem = gen.privateKeyPem,
                    passphrase = passphrase,
                    fingerprint = gen.fingerprint,
                )
                _toastMessage.value = "Generated ${algorithm.name} key"
            } catch (e: Exception) {
                _toastMessage.value = "Key generation failed: ${e.message}"
            }
        }
    }

    fun importKey(name: String, privateKeyText: String, passphrase: String?) {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val imported = SshKeyGenerator.importPrivateKey(
                    privateKeyText = privateKeyText,
                    passphrase = passphrase,
                    comment = "$name@tether",
                )
                repository.saveKey(
                    name = name.ifBlank { "imported-key" },
                    algorithm = imported.algorithm,
                    publicKey = imported.publicKey,
                    privateKeyPem = imported.privateKeyPem,
                    passphrase = passphrase,
                    fingerprint = imported.fingerprint,
                )
                _toastMessage.value = "Imported ${imported.algorithm.name} key"
            } catch (e: Exception) {
                _toastMessage.value = "Import failed: ${e.message}"
            }
        }
    }

    fun deleteKey(key: SshKeyRecord) {
        viewModelScope.launch { repository.deleteKey(key) }
    }

    fun saveSnippet(snippet: CommandSnippet) {
        viewModelScope.launch { repository.saveSnippet(snippet) }
    }

    fun deleteSnippet(snippet: CommandSnippet) {
        viewModelScope.launch { repository.deleteSnippet(snippet) }
    }

    fun runSnippetInActiveTerminal(snippet: CommandSnippet) {
        val active = sessions.value.firstOrNull { it.id == activeSessionId.value } ?: sessions.value.lastOrNull()
        if (active == null) {
            _toastMessage.value = "No active SSH session"
            return
        }
        val payload = if (snippet.sendNewline) snippet.command.trimEnd() + "\r" else snippet.command
        active.sendText(payload)
        _inTerminal.value = true
    }

    fun revokeKnownHost(hostPort: String) {
        viewModelScope.launch { repository.revokeKnownHost(hostPort) }
    }

    fun updateSettings(transform: (TetherSettings) -> TetherSettings) {
        repository.preferences.update(transform)
    }

    fun importOpenSshConfig(configText: String) {
        viewModelScope.launch {
            val blocks = SshConfigParser.parse(configText)
            if (blocks.isEmpty()) {
                _toastMessage.value = "No valid Host blocks found"
                return@launch
            }
            val aliasToId = mutableMapOf<String, Long>()
            for (block in blocks) {
                val id = repository.saveHost(
                    host = HostProfile(
                        alias = block.alias,
                        hostname = block.hostname,
                        port = block.port,
                        username = block.username,
                        authType = AuthType.PASSWORD,
                        keepAliveSeconds = settings.value.defaultKeepAliveSeconds,
                        colorScheme = settings.value.colorSchemeId,
                    ),
                    forwards = block.forwards.map { fw ->
                        PortForwardRule(
                            hostId = 0,
                            type = fw.type,
                            bindHost = fw.bindHost,
                            bindPort = fw.bindPort,
                            targetHost = fw.targetHost,
                            targetPort = fw.targetPort,
                        )
                    },
                )
                aliasToId[block.alias] = id
            }
            // Second pass: wire ProxyJump references
            for (block in blocks) {
                val jumpAlias = block.proxyJump ?: continue
                val targetId = aliasToId[block.alias] ?: continue
                val jumpId = aliasToId[jumpAlias] ?: continue
                val existing = repository.getHostById(targetId) ?: continue
                repository.saveHost(existing.copy(jumpHostId = jumpId))
            }
            _toastMessage.value = "Imported ${blocks.size} host(s)"
        }
    }

    suspend fun exportOpenSshConfig(): String = withContext(Dispatchers.IO) {
        val allHosts = repository.getAllHosts()
        val forwardsMap = allHosts.associate { it.id to repository.getForwardsForHost(it.id) }
        SshConfigParser.export(allHosts, forwardsMap)
    }

    fun clearToast() {
        _toastMessage.value = null
    }
}
