package ch.trancee.meshlink.internal

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshState
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Reachability
import io.github.menjoo.cucumberkmp.core.runner.StepsBuilder
import io.github.menjoo.cucumberkmp.core.runner.given
import io.github.menjoo.cucumberkmp.core.runner.then
import io.github.menjoo.cucumberkmp.core.runner.whenever
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
internal fun StepsBuilder.linkSteps() {
    lateinit var scope: TestScope
    lateinit var air: VirtualAir
    var scopeInitialized = false
    val platforms = mutableListOf<VirtualPlatform>()
    val nodes = mutableListOf<MeshLink>()
    var rememberedAlice: NodeId? = null

    after {
        nodes.forEach { it.close() }
        if (scopeInitialized) scope.backgroundScope.cancel()
    }

    fun assertDirectPeers() {
        nodes.forEachIndexed { index, node ->
            assertEquals(1, node.peers.value.size)
            val peer = node.peers.value.single()
            assertContentEquals(nodeId(platforms[1 - index]), peer.nodeId.toByteArray())
            assertEquals(Reachability.Direct, peer.reachability)
        }
    }

    fun moveBobOutOfRange() {
        air.move(platforms[1].radio, VirtualAir.DEFAULT_RANGE + 1, 0.0)
        scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
    }

    suspend fun startLinkedPair(adaptRadio: (Int, VirtualRadio) -> RadioPort) {
        val dispatcher = currentCoroutineContext()[ContinuationInterceptor] as TestDispatcher
        scope = TestScope(dispatcher)
        scopeInitialized = true
        air = scope.air()
        repeat(2) { index ->
            val platform = air.platform(StandardTestDispatcher(scope.testScheduler))
            platforms += platform
            nodes += node(platformWith(platform, adaptRadio(index, platform.radio)))
        }
        nodes.forEach { it.start() }
        scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
        assertDirectPeers()
    }

    given("Alice and Bob have a direct link") {
        startLinkedPair { _, radio -> radio }
    }

    fun terminationSteps() {
        given("Alice connected to Bob and cannot receive disconnect observations") {
            var suppressSightings = false
            startLinkedPair { index, radio ->
                if (index == 0) {
                    object : RadioPort by radio {
                        override val events =
                            radio.events.filter {
                                it !is RadioEvent.Disconnected && (!suppressSightings || it !is RadioEvent.Sighted)
                            }
                    }
                } else {
                    radio.background = true // Keep the address redial can use without any further sightings.
                    object : RadioPort by radio {
                        override suspend fun connect(peer: PeerHandle): RadioResult<CentralLink> =
                            RadioResult.Failed(RadioFailure.PEER_UNREACHABLE)
                    }
                }
            }
            suppressSightings = true
            // Expire the original identifier-less candidate, then let an unrelated sighting prune it.
            scope.testScheduler.advanceTimeBy(CANDIDATE_EXPIRY_MILLIS)
            val radio = platforms[0].radio
            suppressSightings = false
            radio.emit(RadioEvent.Sighted(Sighting(ByteArray(RadioPort.ADVERTISEMENT_LENGTH), radio.handle, -60)))
            scope.testScheduler.runCurrent()
            suppressSightings = true
        }

        whenever("the radio drops Alice's link transiently") {
            platforms[0]
                .radio.ends
                .single()
                .drop()
            scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
        }

        whenever("Alice's radio closes the link normally") {
            platforms[0]
                .radio.ends
                .single()
                .disconnect()
            scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
        }

        then("Alice opens exactly one replacement link") {
            assertEquals(listOf(false, true), platforms[0].radio.ends.map { it.open })
        }

        then("Alice does not open a replacement link") {
            assertEquals(listOf(false), platforms[0].radio.ends.map { it.open })
            assertEquals(emptyList(), nodes[0].peers.value)
        }
    }

    terminationSteps()

    given("Bob is out of range") {
        moveBobOutOfRange()
        nodes.forEach { assertEquals(emptyList(), it.peers.value) }
    }

    fun identitySteps() {
        given("Bob remembers Alice's identity") {
            rememberedAlice =
                nodes[1]
                    .peers.value
                    .single()
                    .nodeId
        }

        whenever("Alice restarts") {
            nodes[0].stop()
            nodes[0].start()
            scope.testScheduler.advanceTimeBy(RECONNECT_WAIT_MILLIS)
        }

        given("Alice is stopped") {
            nodes[0].stop()
            assertEquals(MeshState.Stopped, nodes[0].state.value)
        }

        whenever("Alice resets her identity and starts") {
            assertTrue(nodes[0].resetIdentity())
            nodes[0].start()
            scope.testScheduler.advanceTimeBy(RECONNECT_WAIT_MILLIS)
        }

        then("Bob sees Alice with the same identity") {
            assertEquals(
                rememberedAlice,
                nodes[1]
                    .peers.value
                    .single()
                    .nodeId,
            )
        }

        then("Bob sees Alice with a new identity") {
            val peer = nodes[1].peers.value.single()
            assertEquals(Reachability.Direct, peer.reachability)
            assertNotEquals(rememberedAlice, peer.nodeId)
        }
    }

    identitySteps()

    whenever("Bob moves out of range") {
        moveBobOutOfRange()
    }

    whenever("Bob returns within range") {
        air.move(platforms[1].radio, 0.0, 0.0)
        scope.testScheduler.advanceTimeBy(RECONNECT_WAIT_MILLIS)
    }

    then("neither node lists the other as a peer") {
        nodes.forEach { assertEquals(emptyList(), it.peers.value) }
    }

    then("Alice and Bob again list each other as direct peers") {
        assertDirectPeers()
    }
}

private const val RECONNECT_WAIT_MILLIS = 60_000L
private const val CANDIDATE_EXPIRY_MILLIS = 601_000L
