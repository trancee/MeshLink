package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.Density
import ch.trancee.meshlink.DensityClass
import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.SendResult
import io.github.menjoo.cucumberkmp.core.runner.StepsBuilder
import io.github.menjoo.cucumberkmp.core.runner.given
import io.github.menjoo.cucumberkmp.core.runner.then
import io.github.menjoo.cucumberkmp.core.runner.whenever
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Dave and Eve are neighbors so large messages can occupy Dave's share of Eve's inbox directly. */
internal fun StepsBuilder.securedAdmissionSteps(line: SecuredLine) {
    val scenario = AdmissionScenario(line)
    admissionGivens(line)
    admissionWhens(scenario)
    admissionThens(scenario)
}

private class AdmissionScenario(
    val line: SecuredLine,
) {
    private var mark = 0

    fun send(
        text: String,
        settleMillis: Long,
    ) {
        mark = line.messages(EVE).size
        line.send(line.id(EVE), text, from = DAVE, settleMillis = settleMillis)
    }

    /** Sends [count] messages of [bytes] each at once, then waits [settleMillis]. */
    fun sendBacklog(
        count: Int,
        bytes: Int,
        settleMillis: Long,
    ) {
        mark = line.messages(EVE).size
        repeat(count) { index ->
            line.send(line.id(EVE), "Backlog $index".padEnd(bytes, '.'), from = DAVE, settleMillis = 0)
        }
        line.settle(settleMillis)
    }

    /** Sends [text] too, keeping the frames since the previous [send]. */
    fun sendNext(
        text: String,
        settleMillis: Long,
    ) = line.send(line.id(EVE), text, from = DAVE, settleMillis = settleMillis)

    fun frames() = line.messages(EVE).drop(mark)

    fun received(text: String): Int {
        val sender = line.id(DAVE)
        val payload = text.encodeToByteArray()
        return line.inboxes[EVE].count { it.sender == sender && it.payload.contentEquals(payload) }
    }

    fun assertReceivesWhenResumed(text: String) {
        line.resumeInbox(EVE)
        line.settle(FIRST_RETRY_SETTLE_MILLIS)
        assertEquals(1, received(text))
        assertEquals(DeliveryStatus.Delivered, line.latestOf(text))
    }
}

private suspend fun SecuredLine.inboxDepth(): Int =
    nodes[EVE]
        .diagnostics
        .snapshot()
        .queues.inbox

private fun StepsBuilder.admissionGivens(line: SecuredLine) {
    given("Dave and Eve have an open {word} session") { name: String ->
        val profile = if (name == "post-quantum") SecurityProfile.PostQuantum else SecurityProfile.Classical
        line.startAdmissionScenario(profile)
        line.send(line.id(EVE), "Open session", from = DAVE, settleMillis = OPEN_MILLIS)
        assertEquals(DeliveryStatus.Delivered, line.latestOf("Open session"))
    }

    given("Dave and Eve are linked without an end-to-end session") {
        line.startAdmissionScenario(SecurityProfile.Classical)
    }

    given("Eve's app has paused collection") { line.pauseInbox(EVE) }

    given("Eve's app has paused collection and the link between Dave and Eve is slow") {
        line.pauseInbox(EVE)
        line.airtime(SLOW_LINK_BYTES_PER_SECOND)
    }

    given("Eve's app has paused collection and Dave's share of her inbox is full") {
        line.pauseInbox(EVE)
        val destination = line.id(EVE)
        repeat(2) { assertIs<SendResult.Accepted>(line.nodes[DAVE].send(destination, ByteArray(FILLER_BYTES))) }
        line.settle(FILL_MILLIS)
        assertEquals(2, line.inboxDepth())
    }
}

private suspend fun SecuredLine.startAdmissionScenario(profile: SecurityProfile) {
    configure = { index -> if (index == DAVE) density = Density.Pinned(DensityClass.Medium) }
    start(profile)
}

private fun StepsBuilder.admissionWhens(scenario: AdmissionScenario) {
    val line = scenario.line
    whenever("Dave sends {string} to Eve") { text: String ->
        scenario.send(text, FIRST_CROSSING_MILLIS)
        assertEquals(DeliveryStatus.Sent, line.latestOf(text))
        assertTrue(
            line.diagnostics[EVE].filterIsInstance<DiagnosticEvent.InboxFull>().any {
                it.bound == DiagnosticEvent.InboxFull.Bound.Sender
            },
        )
    }

    whenever("Eve's app resumes collection before the first timed retry") {
        line.resumeInbox(EVE)
        line.settle(RESEND_SETTLE_MILLIS)
    }

    whenever("Dave sends {string} to Eve and the first timed retry passes") { text: String ->
        scenario.send(text, RETRY_ELAPSED_MILLIS)
    }

    whenever("Dave sends {string} to Eve and the second timed retry passes") { text: String ->
        scenario.send(text, SECOND_RETRY_ELAPSED_MILLIS)
    }

    whenever("Dave sends {int} messages of {int} bytes to Eve and the second timed retry passes") {
        count: Int,
        bytes: Int,
        ->
        scenario.sendBacklog(count, bytes, SECOND_RETRY_ELAPSED_MILLIS)
    }

    whenever("the second timed retry passes") { line.settle(SECOND_RETRY_ELAPSED_MILLIS) }

    whenever("Dave then sends {string} to Eve") { text: String ->
        scenario.sendNext(text, FIRST_CROSSING_MILLIS + RESEND_SETTLE_MILLIS)
    }
}

private fun StepsBuilder.admissionThens(scenario: AdmissionScenario) {
    val line = scenario.line
    then("Dave's unchanged resend does not deliver {string}") { text: String ->
        val copies = scenario.frames()
        assertTrue(copies.size >= 2, "the route-search resend must reach Eve")
        val original = assertIs<Container.Transport>(copies.first().container)
        copies.drop(1).forEach { frame ->
            val resend = assertIs<Container.Transport>(frame.container)
            assertEquals(original.nonce, resend.nonce)
            assertContentEquals(original.ciphertext, resend.ciphertext)
        }
        assertEquals(0, scenario.received(text))
        assertEquals(DeliveryStatus.Sent, line.latestOf(text))
    }

    then("Dave's first timed retry is Delivered and Eve receives {string} once") { text: String ->
        line.settle(FIRST_RETRY_SETTLE_MILLIS)
        assertEquals(DeliveryStatus.Delivered, line.latestOf(text))
        assertEquals(1, scenario.received(text))
        assertResealed(scenario.frames())
    }

    then("Dave sent every copy as a session frame") {
        scenario.frames().forEach { assertIs<Container.Transport>(it.container) }
    }

    then("Dave sent every copy as a session frame once his backlog left, and Eve holds {int} messages for her app") { count: Int ->
        line.settle(BACKLOG_LEFT_MILLIS)
        scenario.frames().forEach { assertIs<Container.Transport>(it.container) }
        assertEquals(count, line.inboxDepth())
    }

    then("Dave sent every copy as a session frame, and Eve holds {int} messages for her app") { count: Int ->
        scenario.frames().forEach { assertIs<Container.Transport>(it.container) }
        assertEquals(count, line.inboxDepth())
    }

    then("Eve receives {string} once in a session frame on Dave's third timed retry after resuming collection") { text: String ->
        line.resumeInbox(EVE)
        line.settle(THIRD_RETRY_SETTLE_MILLIS)
        assertEquals(1, scenario.received(text))
        assertEquals(DeliveryStatus.Delivered, line.latestOf(text))
        scenario.frames().forEach { assertIs<Container.Transport>(it.container) }
    }

    then("Eve receives {string} and {string} once each after resuming collection") { first: String, second: String ->
        scenario.assertReceivesWhenResumed(first)
        assertEquals(1, scenario.received(second))
        assertEquals(DeliveryStatus.Delivered, line.latestOf(second))
    }

    then("Dave's message is not Delivered until Eve's app collects it") {
        assertEquals(DeliveryStatus.Sent, line.latestOf(line.sent))
        assertEquals(1, line.inboxDepth())
    }

    then("Eve receives {string} once after resuming collection") { text: String ->
        scenario.assertReceivesWhenResumed(text)
        assertResealed(scenario.frames())
    }

    then("Dave's timed retry reuses his first message and Eve receives {string} once after resuming") { text: String ->
        val copies = scenario.frames()
        assertTrue(copies.size >= 3, "the first send, route resend and timed retry must reach Eve")
        val original = assertIs<Container.IkInitiator>(copies.first().container).encode()
        copies.drop(1).forEach { frame -> assertContentEquals(original, frame.container.encode()) }
        scenario.assertReceivesWhenResumed(text)
    }
}

private fun assertResealed(copies: List<MessageFrame>) {
    val original = copies.first()
    val retry = copies.last()
    val firstNonce = assertIs<Container.Transport>(original.container).nonce
    val retryNonce = assertIs<Container.Transport>(retry.container).nonce
    assertNotEquals(firstNonce, retryNonce)
    assertContentEquals(original.header.messageId, retry.header.messageId)
    assertContentEquals(original.commitment, retry.commitment)
}

private const val DAVE = 3
private const val EVE = 4
private const val FILLER_BYTES = 131_072
private const val OPEN_MILLIS = 1_000L
private const val FILL_MILLIS = 4_000L

// Slow enough that a backlog of a few KiB is still leaving Dave at his second timed retry.
private const val SLOW_LINK_BYTES_PER_SECOND = 4_000

// Long enough for a copy resealed at the second timed retry to cross the slow link.
private const val BACKLOG_LEFT_MILLIS = 20_000L
private const val FIRST_CROSSING_MILLIS = 500L

// A learned route is resent after 1 s. The medium-class timed retries are at 2 s and 6 s.
private const val RESEND_SETTLE_MILLIS = 1_000L
private const val FIRST_RETRY_SETTLE_MILLIS = 1_500L
private const val RETRY_ELAPSED_MILLIS = FIRST_CROSSING_MILLIS + RESEND_SETTLE_MILLIS + FIRST_RETRY_SETTLE_MILLIS

// Between the second timed retry, 6 s after the send, and the third, at 14 s.
private const val SECOND_RETRY_ELAPSED_MILLIS = 10_000L

// From then until past the third timed retry, a refused message's next copy.
private const val THIRD_RETRY_SETTLE_MILLIS = 5_000L
