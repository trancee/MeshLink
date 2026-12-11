package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.OutgoingMessage
import ch.trancee.meshlink.SendResult
import io.github.menjoo.cucumberkmp.core.runner.StepsBuilder
import io.github.menjoo.cucumberkmp.core.runner.given
import io.github.menjoo.cucumberkmp.core.runner.then
import io.github.menjoo.cucumberkmp.core.runner.whenever
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
internal fun StepsBuilder.broadcastExpirySteps() {
    lateinit var scope: TestScope
    lateinit var alice: MeshLink
    lateinit var peer: CentralLink
    lateinit var transcript: VirtualLinkEnd
    lateinit var expired: OutgoingMessage
    val fresh = "Fresh"

    var cleanup: (() -> Unit)? = null

    after {
        cleanup?.invoke()
    }

    given("Alice is linked to a peer that has not granted write credits") {
        val dispatcher = currentCoroutineContext()[ContinuationInterceptor] as TestDispatcher
        scope = TestScope(dispatcher)
        val air = scope.air()
        val platform = air.platform(dispatcher)
        alice = node(platform) { messageLifetimeSeconds = 120 }
        alice.start()
        cleanup = {
            alice.close()
            scope.backgroundScope.cancel()
        }
        peer = scope.connectFake(air, platform)
        peer.write(record(LinkFrame.PlainHello(1, digest(MESH), FAKE_ID)))
        scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
        assertEquals(1, alice.peers.value.size)
        transcript = platform.radio.ends.single()
    }

    given("Alice has queued a broadcast that expires before the peer grants credits") {
        expired = assertIs<SendResult.Accepted>(alice.broadcast("Old".encodeToByteArray())).message
        scope.testScheduler.runCurrent()
        assertEquals(DeliveryStatus.Queued, expired.status.value)
        val expiredAfter = alice.config.messageLifetimeSeconds + Protocol.CLOCK_SKEW_SECONDS + 1
        scope.testScheduler.advanceTimeBy(expiredAfter * 1_000L)
    }

    whenever("the peer grants credits and Alice broadcasts a fresh message") {
        peer.write(record(LinkFrame.Credit(CREDIT_WINDOW)))
        assertIs<SendResult.Accepted>(alice.broadcast(fresh.encodeToByteArray()))
        scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
    }

    then("only the fresh broadcast is written, and the original is Expired") {
        val records = assertIs<Decoded.Valid<List<ByteArray>>>(RecordReader().read(transcript.written)).value
        val broadcasts =
            records.filter { it[0].toInt() and 0xFF == BroadcastFrame.TYPE }.map {
                val frame = assertIs<Decoded.Valid<BroadcastFrame>>(BroadcastFrame.decode(it)).value
                assertIs<Container.Unsecured>(frame.container).plaintext.decodeToString()
            }
        assertEquals(listOf(fresh), broadcasts)
        assertEquals(DeliveryStatus.Expired, expired.status.value)
    }
}
