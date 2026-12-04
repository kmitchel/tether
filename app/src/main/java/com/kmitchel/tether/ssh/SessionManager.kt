package com.kmitchel.tether.ssh

import com.kmitchel.tether.data.HostProfile
import com.kmitchel.tether.data.TetherRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates all active [SshSession] tabs, host key verification challenges, and auth prompts.
 */
class SessionManager(
    private val repository: TetherRepository,
    private val onActiveCountChanged: (Int) -> Unit = {},
) {
    private val _sessions = MutableStateFlow<List<SshSession>>(emptyList())
    val sessions: StateFlow<List<SshSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    private val _hostKeyChallenge = MutableStateFlow<HostKeyChallenge?>(null)
    val hostKeyChallenge: StateFlow<HostKeyChallenge?> = _hostKeyChallenge.asStateFlow()

    private val _authPrompt = MutableStateFlow<AuthPromptRequest?>(null)
    val authPrompt: StateFlow<AuthPromptRequest?> = _authPrompt.asStateFlow()

    private val _bellEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val bellEvents: SharedFlow<Unit> = _bellEvents.asSharedFlow()

    private val challengeQueue = ArrayDeque<HostKeyChallenge>()
    private val authQueue = ArrayDeque<AuthPromptRequest>()

    private val hostKeyVerifier = HostKeyVerifier(repository) { challenge ->
        synchronized(challengeQueue) {
            if (_hostKeyChallenge.value == null) {
                _hostKeyChallenge.value = challenge
            } else {
                challengeQueue.addLast(challenge)
            }
        }
    }

    fun openSession(host: HostProfile, initialCols: Int = 80, initialRows: Int = 24): SshSession {
        val scrollback = repository.preferences.settings.value.scrollbackLines
        val session = SshSession(
            host = host,
            repository = repository,
            hostKeyVerifier = hostKeyVerifier,
            onAuthPrompt = { req ->
                synchronized(authQueue) {
                    if (_authPrompt.value == null) {
                        _authPrompt.value = req
                    } else {
                        authQueue.addLast(req)
                    }
                }
            },
            onBell = { _bellEvents.tryEmit(Unit) },
            onStateChanged = { notifyActiveCount() },
            scrollbackLines = scrollback,
        )
        _sessions.value = _sessions.value + session
        _activeSessionId.value = session.id
        session.connect(initialCols, initialRows)
        notifyActiveCount()
        return session
    }

    fun selectSession(sessionId: String?) {
        _activeSessionId.value = sessionId
    }

    fun closeSession(sessionId: String) {
        val target = _sessions.value.firstOrNull { it.id == sessionId } ?: return
        target.disconnect()
        val remaining = _sessions.value.filterNot { it.id == sessionId }
        _sessions.value = remaining
        if (_activeSessionId.value == sessionId) {
            _activeSessionId.value = remaining.lastOrNull()?.id
        }
        notifyActiveCount()
    }

    fun disconnectAll() {
        _sessions.value.forEach { it.disconnect() }
        _sessions.value = emptyList()
        _activeSessionId.value = null
        notifyActiveCount()
    }

    fun resolveHostKeyChallenge(accepted: Boolean) {
        val current = _hostKeyChallenge.value ?: return
        current.deferred.complete(accepted)
        synchronized(challengeQueue) {
            _hostKeyChallenge.value = challengeQueue.removeFirstOrNull()
        }
    }

    fun resolveAuthPrompt(response: String?) {
        val current = _authPrompt.value ?: return
        current.deferred.complete(response)
        synchronized(authQueue) {
            _authPrompt.value = authQueue.removeFirstOrNull()
        }
    }

    private fun notifyActiveCount() {
        val activeCount = _sessions.value.count {
            it.state.value == SessionState.CONNECTING || it.state.value == SessionState.CONNECTED
        }
        onActiveCountChanged(activeCount)
    }
}
