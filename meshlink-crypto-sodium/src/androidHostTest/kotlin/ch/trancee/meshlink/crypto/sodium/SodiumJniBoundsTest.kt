package ch.trancee.meshlink.crypto.sodium

import kotlin.test.Test
import kotlin.test.assertFailsWith

/** The JNI bridge checks every length itself and refuses a wrong one before libsodium reads memory (ADR 0023). */
class SodiumJniBoundsTest {
    @Test
    fun aShortFixedSizeInputIsRefused() {
        // Act + Assert
        assertFailsWith<IllegalArgumentException> { SodiumClassicalJni.x25519(ByteArray(SHORT), ByteArray(KEY)) }
        assertFailsWith<IllegalArgumentException> {
            SodiumKemsJni.mlKem768Decapsulate(ByteArray(SHORT), ByteArray(KEY))
        }
    }

    @Test
    fun anOverlongBlake2bKeyOrOutputIsRefused() {
        // Act + Assert
        assertFailsWith<IllegalArgumentException> { SodiumHashingJni.blake2b(KEY, ByteArray(1), ByteArray(LONG_KEY)) }
        assertFailsWith<IllegalArgumentException> { SodiumHashingJni.blake2b(LONG_KEY + 1, ByteArray(1), null) }
    }

    @Test
    fun aSealedInputShorterThanItsTagAndANegativeCountAreRefused() {
        // Act + Assert
        assertFailsWith<IllegalArgumentException> {
            SodiumClassicalJni.chaCha20Poly1305Open(ByteArray(KEY), ByteArray(NONCE), ByteArray(SHORT), ByteArray(0))
        }
        assertFailsWith<IllegalArgumentException> { SodiumRandomJni.randomBytes(-1) }
        assertFailsWith<IllegalArgumentException> {
            SodiumHashingJni.hkdfSha256Expand(ByteArray(KEY), ByteArray(0), -1)
        }
    }

    private companion object {
        const val KEY = 32
        const val NONCE = 12
        const val SHORT = 8
        const val LONG_KEY = 64 + 1
    }
}
