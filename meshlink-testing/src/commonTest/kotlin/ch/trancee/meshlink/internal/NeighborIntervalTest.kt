package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Both ends of a link handshake keep `handshake-neighbor-interval` (spec "Handshake limits", D-73). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class NeighborIntervalTest {
    @Test
    fun aChannelLostWithinTheNeighborIntervalLinksAgainWithoutADroppedHandshake() =
        listOf(SecurityProfile.Classical, SecurityProfile.PostQuantum).forEach { profile ->
            runTest {
                // Arrange
                val air = VirtualAir(backgroundScope, TestClock(testScheduler), SeededRandom(1))
                val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler), coc = true) }
                val nodes = platforms.map { securedNode(it, profile) }
                val dropped = nodes.map { diagnostics(it, "ML4002") }
                nodes.forEach { it.start() }
                advanceTimeBy(NEIGHBOR_INTERVAL_MILLIS / 2)
                val lost = centralEnd(platforms)

                // Act
                lost.channels.single().drop()
                advanceTimeBy(HANDSHAKE_TIMEOUT_MILLIS - MILLIS_PER_SECOND)

                // Assert
                assertEquals(listOf(emptyList(), emptyList()), dropped, profile.toString())
                assertFalse(lost.open, profile.toString())
                assertEquals(1, centralEnd(platforms).channels.size, profile.toString())
                assertEquals(listOf(1, 1), nodes.map { it.peers.value.size }, profile.toString())
            }
        }

    private fun centralEnd(platforms: List<VirtualPlatform>): VirtualLinkEnd =
        platforms.flatMap { it.radio.ends }.single { it.open && it is VirtualCentralEnd }

    private fun securedNode(
        platform: VirtualPlatform,
        profile: SecurityProfile,
    ): MeshLink =
        MeshLink.create(
            meshLinkConfig(Preset.OfflineChat, profile) { meshId = MESH }.build(),
            MeshPlatform.of(platform),
        )

    private companion object {
        const val NEIGHBOR_INTERVAL_MILLIS = 2_000L
        const val HANDSHAKE_TIMEOUT_MILLIS = 10_000L
        const val MILLIS_PER_SECOND = 1_000L
    }
}
