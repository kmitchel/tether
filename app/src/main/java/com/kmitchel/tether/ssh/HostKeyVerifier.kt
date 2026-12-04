package com.kmitchel.tether.ssh

import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import com.kmitchel.tether.data.KnownHostEntry
import com.kmitchel.tether.data.TetherRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import java.util.Base64

data class HostKeyChallenge(
    val hostPort: String,
    val keyType: String,
    val fingerprintSha256: String,
    val randomArt: String,
    val isMismatch: Boolean,
    val previousFingerprint: String? = null,
    val deferred: CompletableDeferred<Boolean>,
)

/**
 * JSch [HostKeyRepository] backed by Room [KnownHostEntry] with interactive TOFU and MITM detection.
 */
class HostKeyVerifier(
    private val repository: TetherRepository,
    private val onChallenge: (HostKeyChallenge) -> Unit,
) : HostKeyRepository {

    override fun check(host: String, key: ByteArray): Int {
        val normalized = normalizeHostPort(host)
        val rawBase64 = Base64.getEncoder().encodeToString(key)
        val sha256 = sha256Fingerprint(key)
        val keyType = parseKeyType(key)

        val existing = runBlocking { repository.getKnownHost(normalized) }
        if (existing != null) {
            if (existing.rawKeyBase64 == rawBase64) {
                return HostKeyRepository.OK
            }
            // Key changed -> potential MITM; require explicit user confirmation
            val deferred = CompletableDeferred<Boolean>()
            onChallenge(
                HostKeyChallenge(
                    hostPort = normalized,
                    keyType = keyType,
                    fingerprintSha256 = sha256,
                    randomArt = randomArt(key, keyType),
                    isMismatch = true,
                    previousFingerprint = existing.fingerprintSha256,
                    deferred = deferred,
                ),
            )
            val accepted = runBlocking { deferred.await() }
            if (accepted) {
                runBlocking {
                    repository.trustKnownHost(
                        KnownHostEntry(normalized, keyType, sha256, rawBase64),
                    )
                }
                return HostKeyRepository.OK
            }
            return HostKeyRepository.CHANGED
        }

        // Unknown host -> TOFU prompt
        val deferred = CompletableDeferred<Boolean>()
        onChallenge(
            HostKeyChallenge(
                hostPort = normalized,
                keyType = keyType,
                fingerprintSha256 = sha256,
                randomArt = randomArt(key, keyType),
                isMismatch = false,
                deferred = deferred,
            ),
        )
        val accepted = runBlocking { deferred.await() }
        return if (accepted) {
            runBlocking {
                repository.trustKnownHost(
                    KnownHostEntry(normalized, keyType, sha256, rawBase64),
                )
            }
            HostKeyRepository.OK
        } else {
            HostKeyRepository.NOT_INCLUDED
        }
    }

    override fun add(hostkey: HostKey, ui: UserInfo?) {
        val normalized = normalizeHostPort(hostkey.host)
        val rawBytes = Base64.getDecoder().decode(hostkey.key)
        runBlocking {
            repository.trustKnownHost(
                KnownHostEntry(
                    hostPort = normalized,
                    keyType = hostkey.type,
                    fingerprintSha256 = sha256Fingerprint(rawBytes),
                    rawKeyBase64 = hostkey.key,
                ),
            )
        }
    }

    override fun remove(host: String, type: String?) {
        runBlocking { repository.revokeKnownHost(normalizeHostPort(host)) }
    }

    override fun remove(host: String, type: String?, key: ByteArray?) {
        runBlocking { repository.revokeKnownHost(normalizeHostPort(host)) }
    }

    override fun getKnownHostsRepositoryID(): String = "tether-room-known-hosts"

    override fun getHostKey(): Array<HostKey> = emptyArray()

    override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()

    companion object {
        fun normalizeHostPort(host: String): String {
            // JSch passes "[host]:port" when port != 22, or "host" when port == 22
            val cleaned = host.trim()
            return if (cleaned.startsWith("[") && cleaned.contains("]:")) {
                cleaned.removePrefix("[").replace("]:", ":")
            } else if (cleaned.contains(':')) {
                cleaned
            } else {
                "$cleaned:22"
            }
        }

        fun sha256Fingerprint(keyBytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
            val b64 = Base64.getEncoder().withoutPadding().encodeToString(digest)
            return "SHA256:$b64"
        }

        fun parseKeyType(keyBytes: ByteArray): String {
            if (keyBytes.size < 4) return "unknown"
            val len = ((keyBytes[0].toInt() and 0xFF) shl 24) or
                ((keyBytes[1].toInt() and 0xFF) shl 16) or
                ((keyBytes[2].toInt() and 0xFF) shl 8) or
                (keyBytes[3].toInt() and 0xFF)
            if (len <= 0 || 4 + len > keyBytes.size) return "unknown"
            return String(keyBytes, 4, len, Charsets.US_ASCII)
        }

        /**
         * OpenSSH-style drunken bishop randomart for visual key verification.
         */
        fun randomArt(keyBytes: ByteArray, keyType: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
            val width = 17
            val height = 9
            val field = Array(height) { IntArray(width) }
            var x = width / 2
            var y = height / 2
            val startX = x
            val startY = y

            for (byte in digest) {
                var b = byte.toInt() and 0xFF
                for (step in 0 until 4) {
                    x += if ((b and 0x01) != 0) 1 else -1
                    y += if ((b and 0x02) != 0) 1 else -1
                    x = x.coerceIn(0, width - 1)
                    y = y.coerceIn(0, height - 1)
                    if (field[y][x] < 14) field[y][x]++
                    b = b shr 2
                }
            }

            val symbols = " .o+=*BOX@%&#/^"
            val header = "+---[${keyType.take(11).padEnd(11, '-')}]+"
            val sb = StringBuilder(header).append('\n')
            for (r in 0 until height) {
                sb.append('|')
                for (c in 0 until width) {
                    val ch = when {
                        r == startY && c == startX -> 'S'
                        r == y && c == x -> 'E'
                        else -> symbols[field[r][c].coerceIn(0, symbols.length - 1)]
                    }
                    sb.append(ch)
                }
                sb.append("|\n")
            }
            sb.append("+--[SHA256]-------+")
            return sb.toString()
        }
    }
}
