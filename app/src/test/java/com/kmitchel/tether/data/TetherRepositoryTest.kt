package com.kmitchel.tether.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmitchel.tether.security.InMemorySecretVault
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TetherRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: TetherRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = TetherRepository(db, InMemorySecretVault(), PreferencesStore(context))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `encrypts and decrypts host passwords and SSH keys`() = runTest {
        val hostId = repo.saveHost(
            host = HostProfile(alias = "falcon", hostname = "falcon.icr4sh.com", username = "kmitchel"),
            plainPassword = "super-secret-password",
            forwards = listOf(
                PortForwardRule(hostId = 0, type = PortForwardType.LOCAL, bindPort = 8080, targetPort = 80),
            ),
        )
        val loaded = repo.getHostById(hostId)!!
        assertEquals("super-secret-password", repo.decryptHostPassword(loaded))
        assertEquals(1, repo.getForwardsForHost(hostId).size)

        val keyId = repo.saveKey(
            name = "work-ed25519",
            algorithm = SshKeyAlgorithm.ED25519,
            publicKey = "ssh-ed25519 AAAA...",
            privateKeyPem = "-----BEGIN OPENSSH PRIVATE KEY-----\n...",
            passphrase = "pass",
            fingerprint = "SHA256:abc",
        )
        val key = repo.getKeyById(keyId)!!
        assertEquals("-----BEGIN OPENSSH PRIVATE KEY-----\n...", String(repo.decryptPrivateKey(key)))
        assertEquals("pass", String(repo.decryptKeyPassphrase(key)!!))
    }

    @Test
    fun `stores and revokes known hosts`() = runTest {
        val entry = KnownHostEntry("falcon.icr4sh.com:22", "ssh-ed25519", "SHA256:xyz", "AAAA")
        repo.trustKnownHost(entry)
        assertEquals(entry, repo.getKnownHost("falcon.icr4sh.com:22"))

        repo.revokeKnownHost("falcon.icr4sh.com:22")
        assertNull(repo.getKnownHost("falcon.icr4sh.com:22"))
    }
}
