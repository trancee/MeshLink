package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** A secured link the radio lost writes nothing more: its keys are gone (ADR 0023). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class ReleasedLinkTest {
    @Test
    fun aBearerSwitchWaitingBehindAWriterOutOfCreditsWhenTheLinkIsLostLeavesItsChannelUnused() =
        runTest {
            // Arrange
            val air = air()
            val platforms = List(2) { air.platform(StandardTestDispatcher(testScheduler), coc = true) }
            val starved = mutableListOf<StarvedLink>()
            val dialer =
                object : RadioPort by platforms[0].radio {
                    override suspend fun connect(peer: PeerHandle): RadioResult<CentralLink> =
                        when (val result = platforms[0].radio.connect(peer)) {
                            is RadioResult.Ok -> RadioResult.Ok(StarvedLink(result.value).also { starved += it })
                            is RadioResult.Failed -> result
                        }
                }
            // The second node doesn't scan, so the first is the central and opens the channel.
            val listener =
                object : RadioPort by platforms[1].radio {
                    override fun startScanning() = RadioResult.Ok(Unit)
                }
            val radios = listOf(dialer, listener)
            val nodes = platforms.zip(radios) { platform, radio -> securedNode(platformWith(platform, radio)) }
            nodes.forEach { it.start() }
            while (nodes.any { it.peers.value.isEmpty() }) advanceTimeBy(1)
            val link = starved.single()
            link.muted = true
            val bob =
                nodes[0]
                    .peers.value
                    .single()
                    .nodeId
            repeat(MESSAGES) { nodes[0].send(bob, byteArrayOf(it.toByte())) }
            advanceTimeBy(SETTLE_MILLIS)
            link.gate.complete(Unit)
            advanceTimeBy(SETTLE_MILLIS)

            // Act
            platforms[0]
                .radio.ends
                .single { it is VirtualCentralEnd }
                .drop()
            advanceTimeBy(SETTLE_MILLIS)

            // Assert
            assertTrue(link.channels.single().disconnected)
            nodes.forEach { it.close() }
        }

    private fun securedNode(platform: PlatformPort): MeshLink =
        MeshLink.create(
            meshLinkConfig(Preset.OfflineChat, SecurityProfile.Classical) { meshId = MESH }.build(),
            MeshPlatform.of(platform),
        )

    /** A central link whose channel opens only once [gate] completes, and which reads nothing while [muted]. */
    private class StarvedLink(
        private val link: CentralLink,
    ) : CentralLink by link {
        val gate = CompletableDeferred<Unit>()
        var muted = false
        val channels = mutableListOf<WatchedStream>()

        override val incoming: Flow<ByteArray> = link.incoming.filter { !muted }

        override suspend fun openChannel(psm: Int): RadioResult<RadioStream> {
            gate.await()
            return when (val result = link.openChannel(psm)) {
                is RadioResult.Ok -> RadioResult.Ok(WatchedStream(result.value).also { channels += it })
                is RadioResult.Failed -> result
            }
        }
    }

    /** A channel that records whether this end disconnected it. */
    private class WatchedStream(
        private val stream: RadioStream,
    ) : RadioStream by stream {
        var disconnected = false

        override fun disconnect() {
            disconnected = true
            stream.disconnect()
        }
    }

    private companion object {
        // More credited records than one credit window, so the writer waits for a grant.
        const val MESSAGES = 2 * CREDIT_WINDOW
    }
}
