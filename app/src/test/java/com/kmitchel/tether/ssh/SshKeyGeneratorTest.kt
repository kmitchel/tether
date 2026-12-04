package com.kmitchel.tether.ssh

import com.kmitchel.tether.data.SshKeyAlgorithm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SshKeyGeneratorTest {

    @Test
    fun `generates Ed25519 key pair and re-imports it`() {
        val gen = SshKeyGenerator.generate(
            algorithm = SshKeyAlgorithm.ED25519,
            comment = "test@tether",
            passphrase = "secret",
        )
        assertEquals(SshKeyAlgorithm.ED25519, gen.algorithm)
        assertTrue(gen.publicKey.startsWith("ssh-ed25519 "))
        assertTrue(gen.fingerprint.startsWith("SHA256:"))
        assertTrue(gen.privateKeyPem.contains("PRIVATE KEY"))

        val imported = SshKeyGenerator.importPrivateKey(gen.privateKeyPem, passphrase = "secret")
        assertEquals(gen.fingerprint, imported.fingerprint)
        assertEquals(SshKeyAlgorithm.ED25519, imported.algorithm)
    }

    @Test
    fun `generates RSA 4096 key pair without passphrase`() {
        val gen = SshKeyGenerator.generate(
            algorithm = SshKeyAlgorithm.RSA,
            comment = "rsa@tether",
            passphrase = null,
        )
        assertEquals(SshKeyAlgorithm.RSA, gen.algorithm)
        assertTrue(gen.publicKey.startsWith("ssh-rsa "))
        assertTrue(gen.fingerprint.startsWith("SHA256:"))
    }
}
