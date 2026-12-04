package com.kmitchel.tether.ssh

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jcraft.jsch.HostKeyRepository
import com.kmitchel.tether.data.AppDatabase
import com.kmitchel.tether.data.PreferencesStore
import com.kmitchel.tether.data.TetherRepository
import com.kmitchel.tether.security.InMemorySecretVault
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HostKeyVerifierTest {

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

    private fun fakeKeyBlob(tag: Byte): ByteArray {
        val type = "ssh-ed25519".toByteArray(Charsets.US_ASCII)
        val out = ByteArray(4 + type.size + 32)
        out[3] = type.size.toByte()
        System.arraycopy(type, 0, out, 4, type.size)
        for (i in (4 + type.size) until out.size) out[i] = tag
        return out
    }

    @Test
    fun `prompts TOFU on unknown host, trusts match, and flags MITM mismatch`() {
        val challenges = mutableListOf<HostKeyChallenge>()
        val verifier = HostKeyVerifier(repo) { challenge ->
            challenges.add(challenge)
            // Accept first TOFU, reject mismatch
            challenge.deferred.complete(!challenge.isMismatch)
        }

        val key1 = fakeKeyBlob(1)
        assertEquals(HostKeyRepository.OK, verifier.check("falcon.icr4sh.com", key1))
        assertEquals(1, challenges.size)
        assertFalse(challenges[0].isMismatch)

        // Second connection with same key -> silent OK
        assertEquals(HostKeyRepository.OK, verifier.check("falcon.icr4sh.com", key1))
        assertEquals(1, challenges.size)

        // Third connection with different key -> mismatch flagged & rejected
        val key2 = fakeKeyBlob(2)
        assertEquals(HostKeyRepository.CHANGED, verifier.check("falcon.icr4sh.com", key2))
        assertEquals(2, challenges.size)
        assertTrue(challenges[1].isMismatch)
    }
}
