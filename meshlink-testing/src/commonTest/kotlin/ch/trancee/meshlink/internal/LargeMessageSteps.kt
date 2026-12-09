package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.OutgoingMessage
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.SendResult
import ch.trancee.meshlink.meshLinkConfig
import io.github.menjoo.cucumberkmp.core.runner.StepsBuilder
import io.github.menjoo.cucumberkmp.core.runner.given
import io.github.menjoo.cucumberkmp.core.runner.then
import io.github.menjoo.cucumberkmp.core.runner.whenever
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Two `Classical` nodes on air slow enough that the largest message takes many seconds to cross (D-75). */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun StepsBuilder.largeMessageSteps() {
    lateinit var scope: TestScope
    val platforms = mutableListOf<VirtualPlatform>()
    val nodes = mutableListOf<MeshLink>()
    val inboxes = List(2) { mutableListOf<ByteArray>() }
    val sent = mutableListOf<OutgoingMessage>()

    after {
        nodes.forEach { it.close() }
        if (platforms.isNotEmpty()) scope.backgroundScope.cancel()
    }

    given("Alice and Bob are running in a classical mesh on a slow link") {
        val dispatcher = currentCoroutineContext()[ContinuationInterceptor] as TestDispatcher
        scope = TestScope(dispatcher)
        val air = scope.air(airtimeBytesPerSecond = SLOW_AIRTIME)
        repeat(2) { platforms += air.platform(StandardTestDispatcher(scope.testScheduler)) }
        platforms.forEach { nodes += classicalNode(it) }
        nodes.forEach { it.start() }
        scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
        nodes.forEach { assertEquals(1, it.peers.value.size) }
    }

    given("Alice and Bob are collecting received messages") {
        nodes.forEachIndexed { index, node ->
            scope.backgroundScope.launch { node.messages.collect { inboxes[index] += it.payload } }
        }
        scope.testScheduler.runCurrent()
    }

    whenever("Alice and Bob each send the other {int} bytes at once") { size: Int ->
        nodes.forEachIndexed { index, node ->
            val other =
                node.peers.value
                    .single()
                    .nodeId
            sent += assertIs<SendResult.Accepted>(node.send(other, payload(size))).message
        }
        scope.testScheduler.advanceTimeBy(CROSSING_MILLIS)
    }

    then("Alice and Bob each receive the other's {int} bytes once") { size: Int ->
        assertEquals(List(2) { listOf(size) }, inboxes.map { inbox -> inbox.map { it.size } })
        inboxes.forEach { assertContentEquals(payload(size), it.single()) }
    }

    then("both messages are Delivered") {
        assertEquals(List(2) { DeliveryStatus.Delivered }, sent.map { it.status.value })
    }
}

@OptIn(InternalMeshLinkApi::class)
private fun classicalNode(platform: VirtualPlatform): MeshLink =
    MeshLink.create(
        meshLinkConfig(Preset.OfflineChat, SecurityProfile.Classical) { meshId = MESH }.build(),
        MeshPlatform.of(platform),
    )

private fun payload(size: Int): ByteArray = ByteArray(size) { it.toByte() }

/** Bytes per second of airtime, slow enough that the largest message takes about 24 s per direction. */
private const val SLOW_AIRTIME = 5_500

/** Long enough for two largest messages to cross at [SLOW_AIRTIME], one each way. */
private const val CROSSING_MILLIS = 60_000L
