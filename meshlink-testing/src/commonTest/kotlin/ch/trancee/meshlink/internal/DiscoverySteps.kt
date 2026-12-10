package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshLinkConfig
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.MeshState
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.Reachability
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import io.github.menjoo.cucumberkmp.core.runner.StepsBuilder
import io.github.menjoo.cucumberkmp.core.runner.given
import io.github.menjoo.cucumberkmp.core.runner.then
import io.github.menjoo.cucumberkmp.core.runner.whenever
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The nodes of one discovery scenario, on one [VirtualAir]. */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
private class DiscoveryNodes {
    lateinit var scope: TestScope
    var scopeInitialized = false
    val platforms = mutableListOf<VirtualPlatform>()
    val nodes = mutableListOf<MeshLink>()
    var closed: List<DiagnosticEvent> = emptyList()

    /**
     * Creates one node per entry of [configs]; a `null` entry is an unsecured node of [MESH]. The
     * first node's radio refuses its first scan if [refuseFirstScan].
     */
    suspend fun create(
        configs: List<MeshLinkConfig?>,
        refuseFirstScan: Boolean = false,
    ) {
        val dispatcher = currentCoroutineContext()[ContinuationInterceptor] as TestDispatcher
        scope = TestScope(dispatcher)
        scopeInitialized = true
        val air = scope.air()
        configs.forEach { config ->
            val platform = air.platform(StandardTestDispatcher(scope.testScheduler))
            platforms += platform
            val port = if (refuseFirstScan && nodes.isEmpty()) refusingFirstScan(platform) else platform
            nodes += config?.let { MeshLink.create(it, MeshPlatform.of(port)) } ?: node(port)
        }
    }

    fun close() {
        nodes.forEach { it.close() }
        if (scopeInitialized) scope.backgroundScope.cancel()
    }
}

/** [virtual] with a radio that refuses its first scan start. */
private fun refusingFirstScan(virtual: VirtualPlatform): PlatformPort {
    var refused = false
    val radio =
        object : RadioPort by virtual.radio {
            override fun startScanning(): RadioResult<Unit> =
                if (refused) {
                    virtual.radio.startScanning()
                } else {
                    refused = true
                    RadioResult.Failed(RadioFailure.RADIO_ERROR)
                }
        }
    return platformWith(virtual, radio)
}

private fun config(
    profile: SecurityProfile,
    meshId: String = MESH,
    meshKey: ByteArray? = null,
): MeshLinkConfig =
    meshLinkConfig(Preset.OfflineChat, profile) {
        this.meshId = meshId
        this.meshKey = meshKey
    }.build()

@OptIn(ExperimentalCoroutinesApi::class)
internal fun StepsBuilder.discoverySteps() {
    val world = DiscoveryNodes()
    val nodes = world.nodes
    val platforms = world.platforms

    after { world.close() }

    given("Alice and Bob are configured for the same mesh") { world.create(listOf(null, null)) }

    given("Alice's radio refuses her first scan and Bob is in the same mesh") {
        world.create(listOf(null, null), refuseFirstScan = true)
    }

    given("four nodes are configured for the same mesh") { world.create(List(4) { null }) }

    meshConfigurationSteps(world)

    whenever("the discovery nodes start") {
        nodes.forEach { it.start() }
        world.scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
    }

    whenever("the discovery nodes run for {int} seconds") { seconds: Int ->
        nodes.forEach { it.start() }
        world.scope.testScheduler.advanceTimeBy(seconds * MILLIS_PER_SECOND)
    }

    whenever("Alice's radio reports a failed scan and {int} seconds pass") { seconds: Int ->
        world.closed = world.scope.diagnostics(nodes[0], "ML3002")
        platforms[0].radio.emit(RadioEvent.ScanFailed(RadioFailure.RADIO_ERROR, platformCode = 2))
        world.scope.testScheduler.advanceTimeBy(seconds * MILLIS_PER_SECOND)
    }

    then("Alice closed no link") { assertEquals(emptyList(), world.closed) }

    then("Alice and Bob list each other as direct peers") {
        nodes.forEachIndexed { index, node ->
            assertEquals(1, node.peers.value.size)
            val peer = node.peers.value.single()
            assertContentEquals(nodeId(platforms[1 - index]), peer.nodeId.toByteArray())
            assertEquals(Reachability.Direct, peer.reachability)
        }
    }

    then("each of the four nodes lists the other three as direct peers") { assertEachListsTheOthers(world) }

    then("neither node lists a peer") {
        nodes.forEach { assertEquals(emptyList(), it.peers.value) }
    }

    then("both discovery nodes are running") {
        nodes.forEach { assertEquals(MeshState.Running(emptySet()), it.state.value) }
    }

    then("both discovery peers are secured") {
        nodes.forEach {
            assertTrue(
                it.peers.value
                    .single()
                    .secured,
            )
        }
    }
}

/** The steps that configure [world]'s nodes with different meshes, profiles or keys. */
private fun StepsBuilder.meshConfigurationSteps(world: DiscoveryNodes) {
    given("Alice and Bob are configured for different meshes") {
        world.create(listOf(null, config(SecurityProfile.Unsecured, meshId = "Elsewhere")))
    }

    given("Alice uses the unsecured profile and Bob uses the classical profile in the same mesh") {
        world.create(listOf(null, config(SecurityProfile.Classical)))
    }

    given("Alice uses the classical profile and Bob uses the post-quantum profile in the same mesh") {
        world.create(listOf(config(SecurityProfile.Classical), config(SecurityProfile.PostQuantum)))
    }

    given("Alice and Bob use the same key for the same classical gated mesh") {
        world.create(listOf<Byte>(1, 1).map { config(SecurityProfile.Classical, meshKey = ByteArray(32) { _ -> it }) })
    }

    given("Alice and Bob use different keys for the same classical gated mesh") {
        world.create(listOf<Byte>(1, 2).map { config(SecurityProfile.Classical, meshKey = ByteArray(32) { _ -> it }) })
    }
}

/** Each node lists every other node of [world], and only those, as a direct peer. */
private fun assertEachListsTheOthers(world: DiscoveryNodes) {
    world.nodes.forEachIndexed { index, node ->
        val expected =
            world.platforms
                .filterIndexed { other, _ -> other != index }
                .map { nodeId(it).toList() }
                .toSet()
        assertEquals(
            expected,
            node.peers.value
                .map { it.nodeId.toByteArray().toList() }
                .toSet(),
        )
        assertTrue(node.peers.value.all { it.reachability == Reachability.Direct })
    }
}

private const val MILLIS_PER_SECOND = 1_000L
