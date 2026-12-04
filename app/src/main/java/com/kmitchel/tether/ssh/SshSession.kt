package com.kmitchel.tether.ssh

import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import com.kmitchel.tether.data.AuthType
import com.kmitchel.tether.data.HostProfile
import com.kmitchel.tether.data.PortForwardRule
import com.kmitchel.tether.data.PortForwardType
import com.kmitchel.tether.data.TetherRepository
import com.kmitchel.tether.terminal.AnsiParser
import com.kmitchel.tether.terminal.TerminalBuffer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class SessionState {
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
    ERROR,
}

data class AuthPromptRequest(
    val sessionId: String,
    val title: String,
    val prompt: String,
    val echo: Boolean,
    val deferred: CompletableDeferred<String?>,
)

data class ActiveForward(
    val rule: PortForwardRule,
    val active: Boolean,
    val error: String? = null,
)

/**
 * Live SSH2 session with PTY shell, ProxyJump chaining, port forwarding (-L/-R/-D), and SFTP.
 */
class SshSession(
    val host: HostProfile,
    private val repository: TetherRepository,
    private val hostKeyVerifier: HostKeyVerifier,
    private val onAuthPrompt: (AuthPromptRequest) -> Unit,
    private val onBell: () -> Unit = {},
    private val onStateChanged: () -> Unit = {},
    scrollbackLines: Int = 5000,
) {
    val id: String = UUID.randomUUID().toString()
    val buffer: TerminalBuffer = TerminalBuffer(80, 24, maxScrollback = scrollbackLines)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(SessionState.CONNECTING)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _statusMessage = MutableStateFlow("Connecting to ${host.username}@${host.hostname}:${host.port}...")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _title = MutableStateFlow(host.alias.ifBlank { host.hostname })
    val title: StateFlow<String> = _title.asStateFlow()

    private val _activeForwards = MutableStateFlow<List<ActiveForward>>(emptyList())
    val activeForwards: StateFlow<List<ActiveForward>> = _activeForwards.asStateFlow()

    private var mainSession: Session? = null
    private val bastionSessions = mutableListOf<Session>()
    private var shellChannel: ChannelShell? = null
    private var shellOut: OutputStream? = null
    private var sftpClient: SftpClient? = null
    private var readerJob: Job? = null
    private val dynamicServers = ConcurrentHashMap<Int, ServerSocket>()

    private val parser = AnsiParser(
        buffer = buffer,
        onBell = onBell,
        onTitleChanged = { newTitle ->
            if (newTitle.isNotBlank()) _title.value = newTitle
        },
        onResponse = { bytes -> sendBytes(bytes) },
    )

    fun connect(initialCols: Int = 80, initialRows: Int = 24) {
        scope.launch {
            disconnectInternal(keepScope = true)
            _state.value = SessionState.CONNECTING
            _statusMessage.value = "Connecting to ${host.username}@${host.hostname}:${host.port}..."
            onStateChanged()

            try {
                buffer.resize(initialCols, initialRows)
                val jsch = JSch()
                jsch.hostKeyRepository = hostKeyVerifier

                val session = openSessionWithJump(jsch, host, mutableSetOf())
                mainSession = session

                val channel = session.openChannel("shell") as ChannelShell
                channel.setPty(true)
                channel.setPtyType("xterm-256color", initialCols, initialRows, 0, 0)
                val inputStream = channel.inputStream
                shellOut = channel.outputStream
                channel.connect(15_000)
                shellChannel = channel

                _state.value = SessionState.CONNECTED
                _statusMessage.value = "Connected"
                repository.markHostConnected(host.id)
                onStateChanged()

                // Auto-start saved port forwards
                if (host.id > 0) {
                    val savedRules = repository.getForwardsForHost(host.id)
                    for (rule in savedRules.filter { it.autoStart }) {
                        startForward(rule)
                    }
                }

                // Startup command if configured
                if (host.startupCommand.isNotBlank()) {
                    sendText(host.startupCommand.trimEnd() + "\r")
                }

                readerJob = scope.launch {
                    val buf = ByteArray(8192)
                    try {
                        while (channel.isConnected) {
                            val n = inputStream.read(buf)
                            if (n < 0) break
                            if (n > 0) {
                                parser.feed(buf, n)
                            }
                        }
                    } catch (_: Exception) {
                        // Stream closed on disconnect
                    } finally {
                        if (_state.value == SessionState.CONNECTED) {
                            _state.value = SessionState.DISCONNECTED
                            _statusMessage.value = "Session closed"
                            onStateChanged()
                        }
                    }
                }
            } catch (e: Exception) {
                _state.value = SessionState.ERROR
                _statusMessage.value = e.message ?: "Connection failed"
                parser.feed("\r\n\u001B[31m[Tether] Connection error: ${_statusMessage.value}\u001B[0m\r\n")
                onStateChanged()
            }
        }
    }

    private suspend fun openSessionWithJump(
        jsch: JSch,
        target: HostProfile,
        visitedIds: MutableSet<Long>,
    ): Session {
        var connectHost = target.hostname
        var connectPort = target.port

        val jumpId = target.jumpHostId
        if (jumpId != null && jumpId > 0) {
            if (!visitedIds.add(jumpId)) {
                throw IllegalStateException("Circular ProxyJump configuration detected")
            }
            val bastion = repository.getHostById(jumpId)
                ?: throw IllegalStateException("Jump host #$jumpId not found")
            _statusMessage.value = "Connecting via bastion ${bastion.username}@${bastion.hostname}..."
            val bastionSession = openSessionWithJump(jsch, bastion, visitedIds)
            bastionSessions.add(bastionSession)
            val localPort = bastionSession.setPortForwardingL(0, target.hostname, target.port)
            connectHost = "127.0.0.1"
            connectPort = localPort
        }

        // Load key if PUBLIC_KEY auth
        if (target.authType == AuthType.PUBLIC_KEY && target.keyId != null) {
            val keyRecord = repository.getKeyById(target.keyId)
            if (keyRecord != null) {
                val priv = repository.decryptPrivateKey(keyRecord)
                val pass = repository.decryptKeyPassphrase(keyRecord)
                jsch.addIdentity(keyRecord.name, priv, null, pass)
            }
        }

        val session = jsch.getSession(target.username, connectHost, connectPort)
        session.setConfig("StrictHostKeyChecking", "yes")
        session.setConfig("PreferredAuthentications", "publickey,keyboard-interactive,password")
        session.setConfig("MaxAuthTries", "2")
        if (target.keepAliveSeconds > 0) {
            session.setServerAliveInterval(target.keepAliveSeconds * 1000)
            session.setServerAliveCountMax(3)
        }

        val savedPassword = repository.decryptHostPassword(target)
        if (!savedPassword.isNullOrEmpty() && target.authType == AuthType.PASSWORD) {
            session.setPassword(savedPassword)
        }

        session.userInfo = object : UserInfo, UIKeyboardInteractive {
            private var promptedPassword: String? = null
            private var promptedPassphrase: String? = null
            private var passwordPromptCount = 0

            override fun getPassphrase(): String? = promptedPassphrase
            override fun getPassword(): String? = promptedPassword
            override fun promptPassword(message: String): Boolean {
                if (passwordPromptCount >= 2) return false
                passwordPromptCount++
                val promptText = if (!savedPassword.isNullOrEmpty()) {
                    "Saved password rejected. Enter password for ${target.username}@${target.hostname}:"
                } else {
                    "Password for ${target.username}@${target.hostname}:"
                }
                promptedPassword = promptSync("Password", promptText, echo = false)
                return promptedPassword != null
            }
            override fun promptPassphrase(message: String): Boolean {
                promptedPassphrase = promptSync("Key Passphrase", "Enter passphrase for key:", echo = false)
                return promptedPassphrase != null
            }
            override fun promptYesNo(message: String): Boolean = true
            override fun showMessage(message: String) {
                parser.feed("\r\n$message\r\n")
            }

            override fun promptKeyboardInteractive(
                destination: String,
                name: String,
                instruction: String,
                prompt: Array<out String>,
                echo: BooleanArray,
            ): Array<String>? {
                if (prompt.isEmpty()) return emptyArray()
                val responses = Array(prompt.size) { "" }
                for (i in prompt.indices) {
                    val answer = if (i == 0 && !savedPassword.isNullOrEmpty() && !echo[i]) {
                        savedPassword
                    } else {
                        promptSync(name.ifBlank { destination }, prompt[i], echo = echo.getOrElse(i) { false })
                            ?: return null
                    }
                    responses[i] = answer
                }
                return responses
            }
        }

        session.connect(20_000)
        return session
    }

    private fun promptSync(title: String, prompt: String, echo: Boolean): String? {
        val deferred = CompletableDeferred<String?>()
        onAuthPrompt(AuthPromptRequest(id, title, prompt, echo, deferred))
        return runBlocking { deferred.await() }
    }

    fun sendBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        scope.launch {
            runCatching {
                shellOut?.let { out ->
                    out.write(bytes)
                    out.flush()
                }
            }
        }
    }

    fun sendText(text: String) = sendBytes(text.toByteArray(Charsets.UTF_8))

    fun resize(cols: Int, rows: Int) {
        val c = cols.coerceAtLeast(10)
        val r = rows.coerceAtLeast(4)
        buffer.resize(c, r)
        scope.launch {
            runCatching { shellChannel?.setPtySize(c, r, 0, 0) }
        }
    }

    fun startForward(rule: PortForwardRule) {
        scope.launch {
            val session = mainSession ?: return@launch
            try {
                when (rule.type) {
                    PortForwardType.LOCAL -> {
                        session.setPortForwardingL(rule.bindHost, rule.bindPort, rule.targetHost, rule.targetPort)
                    }
                    PortForwardType.REMOTE -> {
                        session.setPortForwardingR(rule.bindHost, rule.bindPort, rule.targetHost, rule.targetPort)
                    }
                    PortForwardType.DYNAMIC -> {
                        startSocks5Proxy(session, rule.bindHost, rule.bindPort)
                    }
                }
                updateForwardState(rule, active = true, error = null)
            } catch (e: Exception) {
                updateForwardState(rule, active = false, error = e.message ?: "Forward failed")
            }
        }
    }

    fun stopForward(rule: PortForwardRule) {
        scope.launch {
            val session = mainSession
            runCatching {
                when (rule.type) {
                    PortForwardType.LOCAL -> session?.delPortForwardingL(rule.bindHost, rule.bindPort)
                    PortForwardType.REMOTE -> session?.delPortForwardingR(rule.bindHost, rule.bindPort)
                    PortForwardType.DYNAMIC -> dynamicServers.remove(rule.bindPort)?.close()
                }
            }
            updateForwardState(rule, active = false, error = null)
        }
    }

    private fun updateForwardState(rule: PortForwardRule, active: Boolean, error: String?) {
        val current = _activeForwards.value.toMutableList()
        val idx = current.indexOfFirst { it.rule.bindPort == rule.bindPort && it.rule.type == rule.type }
        val entry = ActiveForward(rule, active, error)
        if (idx >= 0) current[idx] = entry else current.add(entry)
        _activeForwards.value = current
    }

    private fun startSocks5Proxy(session: Session, bindHost: String, bindPort: Int) {
        dynamicServers.remove(bindPort)?.close()
        val server = ServerSocket(bindPort, 50, InetAddress.getByName(bindHost))
        dynamicServers[bindPort] = server
        scope.launch {
            while (!server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                launch { handleSocks5Client(session, client) }
            }
        }
    }

    private fun handleSocks5Client(session: Session, client: Socket) {
        client.use { sock ->
            val inp = sock.getInputStream()
            val out = sock.getOutputStream()
            val ver = inp.read()
            if (ver != 0x05) return
            val nMethods = inp.read()
            if (nMethods <= 0) return
            readExact(inp, nMethods)
            out.write(byteArrayOf(0x05, 0x00)) // No auth
            out.flush()

            val header = readExact(inp, 4)
            if (header.size < 4 || header[1].toInt() != 0x01) return // CONNECT only
            val atyp = header[3].toInt() and 0xFF
            val destHost = when (atyp) {
                0x01 -> {
                    val addr = readExact(inp, 4)
                    InetAddress.getByAddress(addr).hostAddress ?: return
                }
                0x03 -> {
                    val len = inp.read()
                    String(readExact(inp, len), Charsets.UTF_8)
                }
                0x04 -> {
                    val addr = readExact(inp, 16)
                    InetAddress.getByAddress(addr).hostAddress ?: return
                }
                else -> return
            }
            val portBytes = readExact(inp, 2)
            if (portBytes.size < 2) return
            val destPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)

            val channel = session.openChannel("direct-tcpip") as ChannelDirectTCPIP
            channel.setHost(destHost)
            channel.setPort(destPort)
            channel.connect(10_000)

            out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            out.flush()

            val chIn = channel.inputStream
            val chOut = channel.outputStream
            val t1 = Thread {
                runCatching { inp.copyTo(chOut) }
                runCatching { chOut.close() }
            }
            t1.start()
            runCatching { chIn.copyTo(out) }
            runCatching { channel.disconnect() }
        }
    }


    private fun readExact(inp: InputStream, n: Int): ByteArray {
        val buf = ByteArray(n)
        var off = 0
        while (off < n) {
            val r = inp.read(buf, off, n - off)
            if (r < 0) break
            off += r
        }
        return if (off == n) buf else buf.copyOf(off)
    }

    fun getSftpClient(): SftpClient? {
        val sess = mainSession ?: return null
        if (!sess.isConnected) return null
        return sftpClient ?: SftpClient(sess).also { sftpClient = it }
    }

    fun disconnect() {
        scope.launch {
            disconnectInternal(keepScope = false)
            _state.value = SessionState.DISCONNECTED
            _statusMessage.value = "Disconnected"
            onStateChanged()
        }
    }

    private fun disconnectInternal(keepScope: Boolean) {
        readerJob?.cancel()
        readerJob = null
        dynamicServers.values.forEach { runCatching { it.close() } }
        dynamicServers.clear()
        sftpClient?.close()
        sftpClient = null
        runCatching { shellChannel?.disconnect() }
        shellChannel = null
        shellOut = null
        runCatching { mainSession?.disconnect() }
        mainSession = null
        bastionSessions.forEach { runCatching { it.disconnect() } }
        bastionSessions.clear()
        if (!keepScope) {
            scope.cancel()
        }
    }
}
