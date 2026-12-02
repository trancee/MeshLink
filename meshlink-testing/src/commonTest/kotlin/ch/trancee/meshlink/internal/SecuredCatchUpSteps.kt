package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.ReceivedMessage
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
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * A `CATCH_UP` longer than a sealed record's frame on a secured link (spec "Catch-up", "Fragmentation"): Alice
 * broadcasts to Carol while Bob is away, so her catch-up to Bob offers more broadcast IDs than one record holds.
 */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
internal fun StepsBuilder.securedCatchUpSteps() {
    lateinit var scope: TestScope
    lateinit var air: VirtualAir
    val platforms = mutableListOf<VirtualPlatform>()
    val nodes = mutableListOf<MeshLink>()
    val received = mutableListOf<ReceivedMessage>()
    after {
        nodes.forEach { it.close() }
        if (platforms.isNotEmpty()) scope.backgroundScope.cancel()
    }

    given("Alice, linked to Carol in a classical mesh, sent {int} broadcasts while Bob was away") { count: Int ->
        scope = TestScope(currentCoroutineContext()[ContinuationInterceptor] as TestDispatcher)
        air = scope.air()
        platforms += List(NODES) { air.platform(StandardTestDispatcher(scope.testScheduler)) }
        air.move(platforms[CAROL].radio, SPACING, 0.0)
        air.move(platforms[BOB].radio, AWAY, 0.0)
        platforms.forEachIndexed { index, platform ->
            val config = meshLinkConfig(Preset.OfflineChat, SecurityProfile.Classical) { meshId = MESH }.build()
            nodes += MeshLink.create(config, MeshPlatform.of(platform, SeededCrypto(SEED + index)))
        }
        scope.backgroundScope.launch { nodes[BOB].messages.collect { received += it } }
        nodes.forEach { it.start() }
        while (nodes[ALICE].peers.value.isEmpty()) scope.testScheduler.advanceTimeBy(1)
        repeat(count) { assertIs<SendResult.Accepted>(nodes[ALICE].broadcast("b$it".encodeToByteArray())) }
        scope.testScheduler.advanceTimeBy(SENT_MILLIS)
    }

    whenever("Bob comes into range of Alice alone") {
        air.move(platforms[BOB].radio, -SPACING, 0.0)
        scope.testScheduler.advanceTimeBy(RETURN_MILLIS)
    }

    then("Bob receives Alice's {int} broadcasts once each, and his link to Alice stays open") { count: Int ->
        assertEquals(List(count) { "b$it" }.sorted(), received.map { it.payload.decodeToString() }.sorted())
        assertEquals(
            listOf(nodeId(platforms[ALICE]).toList()),
            nodes[BOB].peers.value.map { it.nodeId.toByteArray().toList() },
        )
    }
}

private const val NODES = 3
private const val ALICE = 0
private const val BOB = 1
private const val CAROL = 2
private const val SEED = 83L

// Carol and Bob each hear Alice only, 25 m to either side; away is out of everyone's range.
private const val SPACING = 25.0
private const val AWAY = 1_000.0
private const val SENT_MILLIS = 1_000L
private const val RETURN_MILLIS = 40_000L
