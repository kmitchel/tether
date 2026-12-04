package com.kmitchel.tether.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class AuthType {
    PASSWORD,
    PUBLIC_KEY,
    KEYBOARD_INTERACTIVE,
}

enum class SshKeyAlgorithm {
    ED25519,
    RSA,
    ECDSA,
}

enum class PortForwardType {
    LOCAL,
    REMOTE,
    DYNAMIC,
}

@Entity(tableName = "host_profiles")
data class HostProfile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val alias: String,
    val hostname: String,
    val port: Int = 22,
    val username: String,
    val authType: AuthType = AuthType.PASSWORD,
    val encryptedPassword: String? = null,
    val keyId: Long? = null,
    val jumpHostId: Long? = null,
    val tags: String = "",
    val startupCommand: String = "",
    val keepAliveSeconds: Int = 30,
    val colorScheme: String = "tether_dark",
    val lastConnectedAt: Long = 0L,
)

@Entity(tableName = "ssh_keys")
data class SshKeyRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val algorithm: SshKeyAlgorithm,
    val publicKey: String,
    val encryptedPrivateKey: String,
    val encryptedPassphrase: String? = null,
    val fingerprint: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "known_hosts")
data class KnownHostEntry(
    @PrimaryKey val hostPort: String,
    val keyType: String,
    val fingerprintSha256: String,
    val rawKeyBase64: String,
    val trustedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "port_forwards",
    foreignKeys = [
        ForeignKey(
            entity = HostProfile::class,
            parentColumns = ["id"],
            childColumns = ["hostId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("hostId")],
)
data class PortForwardRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hostId: Long,
    val type: PortForwardType,
    val bindHost: String = "127.0.0.1",
    val bindPort: Int,
    val targetHost: String = "127.0.0.1",
    val targetPort: Int = 0,
    val autoStart: Boolean = true,
)

@Entity(tableName = "command_snippets")
data class CommandSnippet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val command: String,
    val tags: String = "",
    val sendNewline: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis(),
)
