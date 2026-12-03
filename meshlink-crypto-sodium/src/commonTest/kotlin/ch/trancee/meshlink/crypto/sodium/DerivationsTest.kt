package ch.trancee.meshlink.crypto.sodium

import ch.trancee.meshlink.internal.Derivations
import ch.trancee.meshlink.internal.Domain
import ch.trancee.meshlink.internal.WireProfile
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DerivationsTest {
    private val derivations = Derivations(SodiumCryptoProvider)

    @Test
    fun meshIdDigestRejectsMeshIdentifiersOutside1To64Bytes() {
        assertFailsWith<IllegalArgumentException> { derivations.meshIdDigest(ByteArray(0), WireProfile.CLASSICAL) }
        assertFailsWith<IllegalArgumentException> { derivations.meshIdDigest(ByteArray(65), WireProfile.CLASSICAL) }
    }

    @Test
    fun epochRejectsTimesOutsideTheU32Range() {
        assertFailsWith<IllegalArgumentException> { Derivations.epoch(-1) }
        assertFailsWith<IllegalArgumentException> { Derivations.epoch(1L shl 32) }
    }

    @Test
    fun kdfZeroesItsExtractOutputAndLeavesItsSaltAndOutput() {
        val recorder = SecretRecorder(SodiumCryptoProvider)
        val salt = ByteArray(KEY_LENGTH) { 1 }

        val output = Derivations(recorder).kdf(ByteArray(KEY_LENGTH) { 2 }, salt, Domain.MESH_PSK)

        val wiped = recorder.secrets.filterNot { it === salt || it === output }
        assertTrue(wiped.isNotEmpty())
        wiped.forEach { secret -> assertTrue(secret.all { it == 0.toByte() }) }
        assertTrue(salt.all { it == 1.toByte() })
        assertTrue(output.any { it != 0.toByte() })
    }

    private companion object {
        const val KEY_LENGTH = 32
    }
}
