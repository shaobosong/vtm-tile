package io.vtm.tile

import com.jcraft.jsch.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SshConnectionTest {
    @get:Rule val temp = TemporaryFolder()
    private fun key(): ByteArray {
        val pair = KeyPair.genKeyPair(JSch(), KeyPair.RSA, 2048)
        return try { pair.publicKeyBlob } finally { pair.dispose() }
    }

    @Test fun trustPersistsAndChangedKeyIsRejectedWithoutPrompting() {
        val file = File(temp.root, "known_hosts")
        file.writeText("# existing comment\n")
        val publicKey = key()
        var prompts = 0
        val repository = SshKnownHosts(file, "example.test", 2222) {
            prompts++
            assertTrue(it.fingerprint.startsWith("SHA256:"))
            true
        }
        assertEquals(HostKeyRepository.OK, repository.check("[example.test]:2222", publicKey))
        assertEquals(HostKeyRepository.OK, repository.check("[example.test]:2222", publicKey))
        assertEquals(1, prompts)
        assertTrue(file.readText().startsWith("# existing comment\n"))
        val original = file.readText()
        try { repository.check("[example.test]:2222", key()); fail("Changed key accepted") }
        catch (_: IllegalStateException) {}
        assertEquals(original, file.readText())
        assertEquals(1, prompts)
    }

    @Test fun rejectedHostAndRevokedHostAreNeverWritten() {
        val file = File(temp.root, "known_hosts")
        val publicKey = key()
        try { SshKnownHosts(file, "::1", 22) { false }.check("::1", publicKey); fail() }
        catch (_: IllegalStateException) {}
        assertFalse(file.exists())
        file.writeText("@revoked ::1 ssh-rsa ${Base64.getEncoder().encodeToString(publicKey)}\n")
        try { SshKnownHosts(file, "::1", 22) { fail("Prompted for revoked key"); true }.check("::1", publicKey); fail() }
        catch (_: IllegalStateException) {}
    }

    @Test fun authenticationCanBeCancelledAndAnsweredOnlyOnce() {
        val request = AuthenticationRequest("test", "", listOf("Password"), listOf(false))
        val complete = CountDownLatch(1)
        val reader = Thread { assertNull(request.await()); complete.countDown() }.apply { start() }
        request.answer(null)
        request.answer(listOf("late answer"))
        assertTrue(complete.await(2, TimeUnit.SECONDS))
        reader.join()
    }

    @Test fun hashedIpv6HostRecordsRemainUsableWithoutPrompting() {
        val publicKey = key()
        val file = File(temp.root, "known_hosts")
        val name = "[2001:db8::1]:2222"
        val salt = ByteArray(20) { it.toByte() }
        val mac = javax.crypto.Mac.getInstance("HmacSHA1")
        mac.init(javax.crypto.spec.SecretKeySpec(salt, "HmacSHA1"))
        val base64 = Base64.getEncoder()
        val record = "|1|${base64.encodeToString(salt)}|${base64.encodeToString(mac.doFinal(name.toByteArray()))}"
        val contents = "$record ssh-rsa ${base64.encodeToString(publicKey)}\n"
        file.writeText(contents)
        val repository = SshKnownHosts(file, "2001:db8::1", 2222) { fail("Known host prompted"); false }
        assertEquals(HostKeyRepository.OK, repository.check(name, publicKey))
        assertEquals(contents, file.readText())
    }

    @Test fun encryptedOpenSshKeysLoadWithPassphrases() {
        for (type in listOf(KeyPair.RSA, KeyPair.ECDSA, KeyPair.ED25519)) {
            val client = SshCrypto.newClient()
            val pair = KeyPair.genKeyPair(client, type, if (type == KeyPair.RSA) 2048 else 256)
            val encoded = java.io.ByteArrayOutputStream()
            try {
                pair.writeOpenSSHv1PrivateKey(encoded, "fixture-passphrase".toByteArray())
                val loaded = KeyPair.load(client, encoded.toByteArray(), null)
                try {
                    assertTrue(loaded.isEncrypted)
                    assertFalse(loaded.decrypt("wrong"))
                    assertTrue(loaded.decrypt("fixture-passphrase"))
                    val message = "authentication fixture".toByteArray()
                    val signature = loaded.getSignature(message)
                    val verifier = loaded.verifier
                    verifier.update(message)
                    assertTrue(verifier.verify(signature))
                } finally { loaded.dispose() }
            } finally { pair.dispose() }
        }
    }
}
