package ch.trancee.meshlink.internal

import ch.trancee.meshlink.MeshState
import io.github.menjoo.cucumberkmp.core.runner.StepsBuilder
import io.github.menjoo.cucumberkmp.core.runner.given
import io.github.menjoo.cucumberkmp.core.runner.then
import io.github.menjoo.cucumberkmp.core.runner.whenever
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
internal fun StepsBuilder.shutdownSteps(world: LifecycleNodes) {
    var stalled: StalledLink? = null
    lateinit var stopping: Job

    fun link(): StalledLink = checkNotNull(stalled)

    after { stalled?.resumeWrites() }

    given("a node linked to a peer") {
        linkPeer(world) { stalled = it }
    }

    given("the bearer has stopped accepting writes") {
        link().pauseWrites()
    }

    given("a message to the peer is stalled in the bearer") {
        link().pauseWrites()
        val node = world.node
        node.send(
            node.peers.value
                .single()
                .nodeId,
            byteArrayOf(1),
        )
        world.settle()
        assertTrue(link().writeWaiting)
    }

    whenever("the node is given five seconds to stop") {
        stopping = world.scope.backgroundScope.launch { world.node.stop() }
        world.settle()
        assertTrue(link().writeWaiting)
        world.scope.testScheduler.advanceTimeBy(5_000)
        world.settle()
    }

    whenever("the app cancels its stop request during shutdown and the bearer can write again") {
        stopping = world.scope.backgroundScope.launch { world.node.stop() }
        world.settle()
        assertTrue(link().writeWaiting)
        assertEquals(MeshState.Stopping, world.node.state.value)
        stopping.cancel()
        world.settle()
        link().resumeWrites()
        world.scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
    }

    then("the node is stopped and the stalled bearer is disconnected") {
        assertEquals(MeshState.Stopped, world.node.state.value)
        assertTrue(stopping.isCompleted)
        assertFalse(
            world.platform.radio.ends
                .single()
                .open,
        )
    }

    then("the node can start again") {
        world.node.start()
        assertEquals(MeshState.Running(emptySet()), world.node.state.value)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun linkPeer(
    world: LifecycleNodes,
    capture: (StalledLink) -> Unit,
) {
    val node =
        world.create { radio ->
            object : RadioPort by radio {
                override val events =
                    radio.events.map { event ->
                        if (event !is RadioEvent.Connected) return@map event
                        RadioEvent.Connected(StalledLink(event.link).also(capture))
                    }
            }
        }
    node.start()
    val peer = world.scope.connectFake(world.air, world.platform)
    peer.write(record(LinkFrame.PlainHello(1, digest(MESH), FAKE_ID)))
    world.scope.grantCredits(
        peer,
        world.platform.radio.ends
            .single(),
    )
    world.scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
    assertEquals(1, node.peers.value.size)
}

/** A bearer that only resumes a stalled write when it is writable again or is disconnected. */
private class StalledLink(
    private val link: RadioLink,
) : RadioLink by link {
    private var resume: CompletableDeferred<Unit>? = null
    var writeWaiting: Boolean = false
        private set

    fun pauseWrites() {
        resume = CompletableDeferred()
    }

    fun resumeWrites() {
        resume?.complete(Unit)
        resume = null
    }

    override suspend fun write(bytes: ByteArray): RadioResult<Unit> {
        resume?.let {
            writeWaiting = true
            try {
                it.await()
            } finally {
                writeWaiting = false
            }
        }
        return link.write(bytes)
    }

    override fun disconnect() {
        link.disconnect()
        resumeWrites()
    }
}
