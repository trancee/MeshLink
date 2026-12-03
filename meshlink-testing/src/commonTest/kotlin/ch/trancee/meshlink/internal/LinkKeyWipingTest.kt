package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.crypto.sodium.SodiumCryptoProvider
import ch.trancee.meshlink.meshLinkConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A released link zeroes its keys in both secured profiles (ADR 0023). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class LinkKeyWipingTest {
    @Test
    fun aReleasedLinkLeavesNoLinkKey() =
        listOf(SecurityProfile.Classical, SecurityProfile.PostQuantum).forEach { profile ->
            runTest {
                // Arrange
                val air = air()
                val keys = mutableListOf<ByteArray>()
                val recording =
                    object : CryptoProvider by SodiumCryptoProvider {
                        override fun chaCha20Poly1305Seal(
                            key: ByteArray,
                            nonce: ByteArray,
                            plaintext: ByteArray,
                            associatedData: ByteArray,
                        ): ByteArray {
                            keys += key
                            return SodiumCryptoProvider.chaCha20Poly1305Seal(key, nonce, plaintext, associatedData)
                        }
                    }
                val alice = node(air.platform(StandardTestDispatcher(testScheduler)), profile, recording)
                val bob = node(air.platform(StandardTestDispatcher(testScheduler)), profile, SodiumCryptoProvider)
                listOf(alice, bob).forEach { it.start() }
                advanceTimeBy(SETTLE_MILLIS)
                assertEquals(1, alice.peers.value.size)

                // Act
                bob.stop()
                advanceTimeBy(SETTLE_MILLIS)

                // Assert
                assertEquals(emptyList(), alice.peers.value)
                assertTrue(keys.isNotEmpty())
                assertTrue(keys.all { key -> key.all { it == 0.toByte() } }, "$profile")
                alice.close()
            }
        }

    private fun node(
        platform: PlatformPort,
        profile: SecurityProfile,
        crypto: CryptoProvider,
    ): MeshLink =
        MeshLink.create(
            meshLinkConfig(Preset.OfflineChat, profile) { meshId = MESH }.build(),
            MeshPlatform.of(platform, crypto),
        )
}
