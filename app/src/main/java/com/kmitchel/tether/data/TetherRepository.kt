package com.kmitchel.tether.data

import com.kmitchel.tether.security.SecretVault
import kotlinx.coroutines.flow.Flow

/**
 * Unified data repository coordinating Room DAOs, Keystore-backed [SecretVault], and [PreferencesStore].
 */
class TetherRepository(
    private val db: AppDatabase,
    private val vault: SecretVault,
    val preferences: PreferencesStore,
) {
    private val hostDao = db.hostProfileDao()
    private val keyDao = db.sshKeyDao()
    private val knownHostDao = db.knownHostDao()
    private val forwardDao = db.portForwardDao()
    private val snippetDao = db.commandSnippetDao()

    fun observeHosts(): Flow<List<HostProfile>> = hostDao.observeAll()
    fun observeKeys(): Flow<List<SshKeyRecord>> = keyDao.observeAll()
    fun observeKnownHosts(): Flow<List<KnownHostEntry>> = knownHostDao.observeAll()
    fun observeForwards(hostId: Long): Flow<List<PortForwardRule>> = forwardDao.observeForHost(hostId)
    fun observeSnippets(): Flow<List<CommandSnippet>> = snippetDao.observeAll()

    suspend fun getAllHosts(): List<HostProfile> = hostDao.getAll()
    suspend fun getHostById(id: Long): HostProfile? = hostDao.getById(id)
    suspend fun getForwardsForHost(hostId: Long): List<PortForwardRule> = forwardDao.getForHost(hostId)
    suspend fun getKeyById(id: Long): SshKeyRecord? = keyDao.getById(id)

    suspend fun saveHost(
        host: HostProfile,
        plainPassword: String? = null,
        clearPassword: Boolean = false,
        forwards: List<PortForwardRule>? = null,
    ): Long {
        val encryptedPw = when {
            clearPassword -> null
            !plainPassword.isNullOrEmpty() -> vault.encrypt(plainPassword)
            else -> host.encryptedPassword
        }
        val savedId = hostDao.upsert(host.copy(encryptedPassword = encryptedPw))
        if (forwards != null) {
            forwardDao.deleteForHost(savedId)
            for (rule in forwards) {
                forwardDao.upsert(rule.copy(id = 0, hostId = savedId))
            }
        }
        return savedId
    }

    suspend fun deleteHost(host: HostProfile) = hostDao.delete(host)

    suspend fun markHostConnected(hostId: Long) {
        if (hostId > 0) {
            hostDao.updateLastConnected(hostId, System.currentTimeMillis())
        }
    }

    fun decryptHostPassword(host: HostProfile): String? {
        val enc = host.encryptedPassword ?: return null
        if (enc.isEmpty()) return null
        return runCatching { vault.decrypt(enc) }.getOrNull()
    }

    suspend fun saveKey(
        name: String,
        algorithm: SshKeyAlgorithm,
        publicKey: String,
        privateKeyPem: String,
        passphrase: String?,
        fingerprint: String,
        existingId: Long = 0L,
    ): Long {
        val record = SshKeyRecord(
            id = existingId,
            name = name,
            algorithm = algorithm,
            publicKey = publicKey,
            encryptedPrivateKey = vault.encrypt(privateKeyPem),
            encryptedPassphrase = if (passphrase.isNullOrEmpty()) null else vault.encrypt(passphrase),
            fingerprint = fingerprint,
        )
        return keyDao.upsert(record)
    }

    suspend fun deleteKey(key: SshKeyRecord) = keyDao.delete(key)

    fun decryptPrivateKey(record: SshKeyRecord): ByteArray {
        return vault.decrypt(record.encryptedPrivateKey).toByteArray(Charsets.UTF_8)
    }

    fun decryptKeyPassphrase(record: SshKeyRecord): ByteArray? {
        val enc = record.encryptedPassphrase ?: return null
        if (enc.isEmpty()) return null
        return vault.decrypt(enc).toByteArray(Charsets.UTF_8)
    }

    suspend fun getKnownHost(hostPort: String): KnownHostEntry? = knownHostDao.getByHostPort(hostPort)
    suspend fun trustKnownHost(entry: KnownHostEntry) = knownHostDao.upsert(entry)
    suspend fun revokeKnownHost(hostPort: String) = knownHostDao.deleteByHostPort(hostPort)

    suspend fun saveSnippet(snippet: CommandSnippet): Long =
        snippetDao.upsert(snippet.copy(updatedAt = System.currentTimeMillis()))

    suspend fun deleteSnippet(snippet: CommandSnippet) = snippetDao.delete(snippet)

    suspend fun savePortForward(rule: PortForwardRule): Long = forwardDao.upsert(rule)
    suspend fun deletePortForward(rule: PortForwardRule) = forwardDao.delete(rule)
}
