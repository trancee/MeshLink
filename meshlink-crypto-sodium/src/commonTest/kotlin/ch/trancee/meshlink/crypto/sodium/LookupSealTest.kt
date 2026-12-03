package ch.trancee.meshlink.crypto.sodium

import ch.trancee.meshlink.internal.LookupSeal
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LookupSealTest {
    private val requester = SodiumCryptoProvider.x25519KeyPair()
    private val responder = SodiumCryptoProvider.x25519KeyPair()
    private val salt = ByteArray(SALT_LENGTH) { 1 }
    private val lookupTag = ByteArray(TAG_LENGTH) { 2 }
    private val certificate = ByteArray(CERTIFICATE_LENGTH) { 3 }

    @Test
    fun aSealAndAnOpenThatSucceedsOrFailsZeroTheirSharedSecretAndKey() {
        val recorder = SecretRecorder(SodiumCryptoProvider)
        val seal = LookupSeal(recorder)
        val sealed = assertNotNull(seal.seal(responder, requester.publicKey, salt, lookupTag, certificate))
        val tampered = sealed.copyOf().also { it[0] = (it[0] + 1).toByte() }

        val opened = seal.open(requester, responder.publicKey, salt, lookupTag, sealed)
        val refused = seal.open(requester, responder.publicKey, salt, lookupTag, tampered)

        assertContentEquals(certificate, opened)
        assertNull(refused)
        assertTrue(recorder.secrets.isNotEmpty())
        (recorder.secrets + recorder.keys).forEach { secret -> assertTrue(secret.all { it == 0.toByte() }) }
    }

    private companion object {
        const val SALT_LENGTH = 16
        const val TAG_LENGTH = 16
        const val CERTIFICATE_LENGTH = 64
    }
}
