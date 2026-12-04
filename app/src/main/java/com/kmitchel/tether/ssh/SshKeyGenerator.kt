package com.kmitchel.tether.ssh

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import com.kmitchel.tether.data.SshKeyAlgorithm
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import java.security.Security
import java.util.Base64

data class GeneratedSshKey(
    val algorithm: SshKeyAlgorithm,
    val publicKey: String,
    val privateKeyPem: String,
    val fingerprint: String,
)

object SshKeyGenerator {

    init {
        ensureSecurityProvider()
    }

    private fun ensureSecurityProvider() {
        if (Security.getProvider("BC") == null) {
            runCatching {
                val clazz = Class.forName("org.bouncycastle.jce.provider.BouncyCastleProvider")
                val provider = clazz.getDeclaredConstructor().newInstance() as java.security.Provider
                Security.addProvider(provider)
            }
        }
    }

    fun generate(
        algorithm: SshKeyAlgorithm,
        comment: String = "tether@android",
        passphrase: String? = null,
    ): GeneratedSshKey {
        if (algorithm == SshKeyAlgorithm.ED25519) {
            return generateEd25519OpenSsh(comment)
        }
        val jsch = JSch()
        val type = when (algorithm) {
            SshKeyAlgorithm.RSA -> KeyPair.RSA
            SshKeyAlgorithm.ECDSA -> KeyPair.ECDSA
            SshKeyAlgorithm.ED25519 -> error("unreachable")
        }
        val keySize = if (algorithm == SshKeyAlgorithm.RSA) 4096 else 256
        val kpair = KeyPair.genKeyPair(jsch, type, keySize)
        val privOut = ByteArrayOutputStream()
        val pubOut = ByteArrayOutputStream()
        val passBytes = passphrase?.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
        kpair.writePrivateKey(privOut, passBytes)
        kpair.writePublicKey(pubOut, comment)
        val fingerprint = HostKeyVerifier.sha256Fingerprint(kpair.publicKeyBlob)
        kpair.dispose()

        return GeneratedSshKey(
            algorithm = algorithm,
            publicKey = pubOut.toString(Charsets.UTF_8.name()).trim(),
            privateKeyPem = privOut.toString(Charsets.UTF_8.name()),
            fingerprint = fingerprint,
        )
    }

    private fun generateEd25519OpenSsh(comment: String): GeneratedSshKey {
        val random = SecureRandom()
        val gen = Ed25519KeyPairGenerator()
        gen.init(Ed25519KeyGenerationParameters(random))
        val pair = gen.generateKeyPair()
        val privParams = pair.private as Ed25519PrivateKeyParameters
        val pubParams = pair.public as Ed25519PublicKeyParameters

        val privSeed = privParams.encoded // 32 bytes
        val pubBytes = pubParams.encoded  // 32 bytes

        val keyType = "ssh-ed25519".toByteArray(Charsets.US_ASCII)
        val pubBlobOut = ByteArrayOutputStream()
        DataOutputStream(pubBlobOut).use { dos ->
            writeSshBytes(dos, keyType)
            writeSshBytes(dos, pubBytes)
        }
        val pubBlob = pubBlobOut.toByteArray()
        val pubB64 = Base64.getEncoder().encodeToString(pubBlob)
        val publicKeyLine = "ssh-ed25519 $pubB64 $comment".trim()
        val fingerprint = HostKeyVerifier.sha256Fingerprint(pubBlob)

        // OpenSSH v1 private key format
        val checkInt = random.nextInt()
        val privSectionOut = ByteArrayOutputStream()
        DataOutputStream(privSectionOut).use { dos ->
            dos.writeInt(checkInt)
            dos.writeInt(checkInt)
            writeSshBytes(dos, keyType)
            writeSshBytes(dos, pubBytes)
            writeSshBytes(dos, privSeed + pubBytes) // 64-byte ed25519 sk+pk
            writeSshBytes(dos, comment.toByteArray(Charsets.UTF_8))
            var pad = 1
            while (privSectionOut.size() % 8 != 0) {
                dos.writeByte(pad++)
            }
        }
        val privSection = privSectionOut.toByteArray()

        val fullOut = ByteArrayOutputStream()
        DataOutputStream(fullOut).use { dos ->
            dos.write("openssh-key-v1\u0000".toByteArray(Charsets.US_ASCII))
            writeSshBytes(dos, "none".toByteArray(Charsets.US_ASCII))
            writeSshBytes(dos, "none".toByteArray(Charsets.US_ASCII))
            writeSshBytes(dos, ByteArray(0))
            dos.writeInt(1) // number of keys
            writeSshBytes(dos, pubBlob)
            writeSshBytes(dos, privSection)
        }
        val b64 = Base64.getMimeEncoder(70, "\n".toByteArray(Charsets.US_ASCII)).encodeToString(fullOut.toByteArray())
        val pem = "-----BEGIN OPENSSH PRIVATE KEY-----\n$b64\n-----END OPENSSH PRIVATE KEY-----\n"

        return GeneratedSshKey(
            algorithm = SshKeyAlgorithm.ED25519,
            publicKey = publicKeyLine,
            privateKeyPem = pem,
            fingerprint = fingerprint,
        )
    }

    private fun writeSshBytes(dos: DataOutputStream, bytes: ByteArray) {
        dos.writeInt(bytes.size)
        dos.write(bytes)
    }

    fun importPrivateKey(
        privateKeyText: String,
        passphrase: String? = null,
        comment: String = "imported@tether",
    ): GeneratedSshKey {
        val jsch = JSch()
        val privBytes = privateKeyText.trim().toByteArray(Charsets.UTF_8)
        val kpair = KeyPair.load(jsch, privBytes, null)
        if (kpair.isEncrypted) {
            val passBytes = passphrase?.toByteArray(Charsets.UTF_8)
                ?: throw IllegalArgumentException("Key is encrypted; passphrase required")
            if (!kpair.decrypt(passBytes)) {
                kpair.dispose()
                throw IllegalArgumentException("Incorrect passphrase for private key")
            }
        }
        val alg = when (kpair.keyType) {
            KeyPair.ED25519 -> SshKeyAlgorithm.ED25519
            KeyPair.ECDSA -> SshKeyAlgorithm.ECDSA
            else -> SshKeyAlgorithm.RSA
        }
        val pubOut = ByteArrayOutputStream()
        kpair.writePublicKey(pubOut, comment)
        val pubString = pubOut.toString(Charsets.UTF_8.name()).trim()
        val blob = kpair.publicKeyBlob ?: Base64.getDecoder().decode(pubString.split(' ').getOrNull(1).orEmpty())
        val fingerprint = HostKeyVerifier.sha256Fingerprint(blob)
        kpair.dispose()

        return GeneratedSshKey(
            algorithm = alg,
            publicKey = pubString,
            privateKeyPem = privateKeyText.trim() + "\n",
            fingerprint = fingerprint,
        )
    }
}
