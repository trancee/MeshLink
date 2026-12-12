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
    lateinit var air: VirtualAir
    lateinit var platform: VirtualPlatform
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
        air = scope.air()
        platform = air.platform(dispatcher)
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

    given("another peer sends Alice a broadcast that expires before the peer grants credits") {
        scope.sendExpiringBroadcast(air, platform, alice)
    }

    whenever("the peer grants credits and Alice broadcasts a fresh message") {
        peer.write(record(LinkFrame.Credit(CREDIT_WINDOW)))
        assertIs<SendResult.Accepted>(alice.broadcast(fresh.encodeToByteArray()))
        scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
    }

    then("only the fresh broadcast is written") {
        assertEquals(listOf(fresh), transcript.broadcastPayloads())
    }

    then("only the fresh broadcast is written, and the original is Expired") {
        assertEquals(listOf(fresh), transcript.broadcastPayloads())
        assertEquals(DeliveryStatus.Expired, expired.status.value)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun TestScope.sendExpiringBroadcast(
    air: VirtualAir,
    platform: VirtualPlatform,
    alice: MeshLink,
) {
    val sender = ByteArray(32) { 2 }
    val source = connectFake(air, platform)
    source.write(record(LinkFrame.PlainHello(1, digest(MESH), sender)))
    testScheduler.advanceTimeBy(SETTLE_MILLIS)
    assertEquals(2, alice.peers.value.size)
    val clock = TestClock(testScheduler)
    val expiry = (clock.wallClockMillis() / 1_000 + alice.config.messageLifetimeSeconds).toUInt()
    val header = FloodHeader(2, ByteArray(12) { 3 }, expiry)
    val old = BroadcastFrame(header, Container.Unsecured(sender, "Old".encodeToByteArray()))
    source.write(record(old.encode()))
    val expiredAfter = alice.config.messageLifetimeSeconds + Protocol.CLOCK_SKEW_SECONDS + 1
    testScheduler.advanceTimeBy(expiredAfter * 1_000L)
}

private fun VirtualLinkEnd.broadcastPayloads(): List<String> {
    val records = assertIs<Decoded.Valid<List<ByteArray>>>(RecordReader().read(written)).value
    return records.filter { it[0].toInt() and 0xFF == BroadcastFrame.TYPE }.map {
        val frame = assertIs<Decoded.Valid<BroadcastFrame>>(BroadcastFrame.decode(it)).value
        assertIs<Container.Unsecured>(frame.container).plaintext.decodeToString()
    }
}
