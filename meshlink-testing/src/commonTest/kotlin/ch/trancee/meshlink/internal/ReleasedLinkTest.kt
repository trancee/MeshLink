package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.SendResult
import ch.trancee.meshlink.meshLinkConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A secured link the radio lost writes nothing more: its keys are gone (ADR 0023). */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
class ReleasedLinkTest {
    @Test
    fun aCentralThatLosesItsLinkAfterItsBearerSwitchBeforeThePeersDisconnectsItsChannel() =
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
            val bob =
                nodes[0]
                    .peers.value
                    .single()
                    .nodeId
            backgroundScope.launch { nodes[1].messages.collect {} }
            // A first message sets up the end-to-end session, so the next one goes out at once.
            val first = assertIs<SendResult.Accepted>(nodes[0].send(bob, byteArrayOf(1))).message
            while (first.status.value != DeliveryStatus.Delivered) advanceTimeBy(1)
            // Muted, the central never reads the peer's BEARER_SWITCH, and its writer runs out of credits.
            link.muted = true
            nodes[0].send(bob, Random(SEED).nextBytes(MESSAGE_BYTES))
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
        // One incompressible message in more records than the window the central opens with (D-83),
        // so its writer waits for a grant the muted link never reads.
        const val MESSAGE_BYTES = 2 * CREDIT_WINDOW * LinkRecord.BODY_MAX
        const val SEED = 1
    }
}
