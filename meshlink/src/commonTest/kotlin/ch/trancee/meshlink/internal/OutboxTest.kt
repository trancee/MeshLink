package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.DensityClass
import ch.trancee.meshlink.FailureReason
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ReadReceiptRequest
import ch.trancee.meshlink.SendOptions
import ch.trancee.meshlink.crypto.sodium.SodiumCryptoProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// The outbox's retry schedule, new-link retries, status and capacity, with a recording transmit.
@OptIn(ExperimentalCoroutinesApi::class)
class OutboxTest {
    private val capacity = Capacity()
    private var density = DensityClass.Low
    private val attempts = mutableListOf<Pair<Long, NodeId>>()
    private val messaging = UnsecuredMessaging(SodiumCryptoProvider, SENDER)

    private fun TestScope.outbox(
        send: (Outbox.Entry, Boolean) -> Unit = { entry, _ ->
            attempts += testScheduler.currentTime to entry.to
            entry.sentMillis = testScheduler.currentTime
        },
    ): Outbox {
        val transmission = Outbox.Transmission(Lanes()::withdraw, send)
        return Outbox(
            SchedulerClock(testScheduler),
            backgroundScope,
            capacity,
            { density },
            transmission = transmission,
        ).also { it.begin() }
    }

    private fun TestScope.entry(
        to: NodeId = PEER,
        size: Int = 1,
        lifetimeMillis: Long = 600_000,
        skewMillis: Long = 0,
        directOnly: Boolean = false,
        readReceipt: Boolean = false,
    ): Outbox.Entry {
        val expiry = (SchedulerClock(testScheduler).wallClockMillis() + lifetimeMillis) / 1_000
        val status = MutableStateFlow<DeliveryStatus>(DeliveryStatus.Queued)
        val request = if (readReceipt) ReadReceiptRequest.Request else ReadReceiptRequest.DoNotRequest
        val options = SendOptions(directOnly, request)
        return Outbox.Entry(to, ByteArray(size), expiry, status, expiry * 1_000 + skewMillis, options)
    }

    private fun drafted(entry: Outbox.Entry): Outbox.Entry =
        entry.also { it.draft = messaging.draft(ByteArray(32), it.payload, it.expiry.toUInt()) }

    private fun TestScope.times(untilMillis: Long): List<Long> {
        advanceTimeBy(untilMillis - testScheduler.currentTime)
        runCurrent()
        return attempts.map { it.first }
    }

    @Test
    fun theMediumClassRetriesAfterIntervalsDoublingFromTwoToThirtySecondsThenAtThirty() =
        runTest {
            // Arrange
            density = DensityClass.Medium
            val outbox = outbox()

            // Act
            outbox.add(entry())

            // Assert
            assertEquals(listOf(0L, 2_000, 6_000, 14_000, 30_000, 60_000, 90_000), times(90_000))
        }

    @Test
    fun eachTimedRetryIsCountedAndSentAsOneButNotANewLinksSend() =
        runTest {
            // Arrange
            val counted = mutableListOf<Pair<Int, Boolean>>()
            val outbox = outbox { entry, retry -> counted += entry.retries to retry }

            // Act
            outbox.add(entry())
            advanceTimeBy(15_000)
            runCurrent()
            outbox.linked(PEER)

            // Assert
            assertEquals(listOf(0 to false, 1 to true, 2 to true, 2 to false), counted)
        }

    @Test
    fun lowAndHighClassesRetryAfterIntervalsDoublingFromFiveToSixtySecondsThenAtSixty() =
        runTest {
            // Arrange
            val outbox = outbox()

            // Act
            outbox.add(entry())

            // Assert
            assertEquals(listOf(0L, 5_000, 15_000, 35_000, 75_000, 135_000, 195_000), times(195_000))
            density = DensityClass.High
            assertEquals(255_000L, times(255_000).last())
        }

    @Test
    fun aLargeMessageOnARouteRetriesAfterAtLeastTwiceItsTransitTime() =
        runTest {
            // Arrange: each send goes on a 4-hop route.
            val outbox =
                outbox { entry, _ ->
                    attempts += testScheduler.currentTime to entry.to
                    entry.hops = 4
                }

            // Act
            outbox.add(entry(size = LARGEST, lifetimeMillis = 3_600_000))

            // Assert: 1.5 × 131,072 B × 4 hops ÷ 20,000 B/s is 39,321 ms, twice that 78,642 ms (D-65).
            assertEquals(listOf(0L, 78_642, 157_284, 235_926), times(235_926))
        }

    @Test
    fun aMessageExpiresAtItsDeadlineStopsRetryingAndOnlyThenFreesItsBytes() =
        runTest {
            // Arrange
            val outbox = outbox()
            capacity.reserve(Capacity.LIMIT.toInt())
            val entry = entry(size = Capacity.LIMIT.toInt(), lifetimeMillis = 20_000)
            outbox.add(entry)
            entry.sent(retry = 0, nowMillis = 0)

            // Act
            advanceTimeBy(19_999)
            val before = capacity.reserve(0)
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertFalse(before)
            assertEquals(DeliveryStatus.Expired, entry.status.value)
            assertTrue(capacity.reserve(0))
            assertEquals(listOf(0L, 5_000, 15_000), times(60_000))
        }

    @Test
    fun aNewLinkRetriesEachDestinationAtMostOncePerGapInLowAndMediumClasses() =
        runTest {
            // Arrange
            val outbox = outbox()
            outbox.add(entry(to = PEER))
            outbox.add(entry(to = PEER))
            outbox.add(entry(to = OTHER))
            attempts.clear()

            // Act
            outbox.linked(PEER)
            advanceTimeBy(Outbox.LINK_RETRY_GAP_MILLIS - 1)
            density = DensityClass.Medium
            outbox.linked(PEER)
            advanceTimeBy(1)
            outbox.linked(PEER)

            // Assert
            assertEquals(listOf(PEER, PEER, OTHER), attempts.filter { it.first == 0L }.map { it.second })
            assertEquals(emptyList(), attempts.filter { it.first == Outbox.LINK_RETRY_GAP_MILLIS - 1 })
            assertEquals(3, attempts.count { it.first == Outbox.LINK_RETRY_GAP_MILLIS })
        }

    @Test
    fun aDestinationWithNothingWaitingAtANewLinkIsRetriedAgainOnTheNextOne() =
        runTest {
            // Arrange
            val outbox = outbox()
            outbox.add(entry(lifetimeMillis = 1_000))
            outbox.linked(PEER)
            advanceTimeBy(2_000)
            outbox.linked(PEER)
            outbox.add(entry())
            attempts.clear()

            // Act
            advanceTimeBy(1_000)
            outbox.linked(PEER)

            // Assert
            assertEquals(listOf(3_000L to PEER), attempts)
        }

    @Test
    fun theHighClassDoesNotRetryOnANewLink() =
        runTest {
            // Arrange
            density = DensityClass.High
            val outbox = outbox()
            outbox.add(entry())
            attempts.clear()

            // Act
            outbox.linked(PEER)

            // Assert
            assertEquals(emptyList(), attempts)
        }

    @Test
    fun withNoLinkLeftAQueuedMessageIsHeldAndASentOneStaysSent() =
        runTest {
            // Arrange
            val outbox = outbox()
            val (queued, sent) = entry() to entry()
            outbox.add(queued)
            outbox.add(sent)
            sent.sent(retry = 0, nowMillis = 0)

            // Act
            outbox.unreachable()

            // Assert
            assertEquals(DeliveryStatus.Held, queued.status.value)
            assertEquals(DeliveryStatus.Sent, sent.status.value)
            queued.sent(retry = 0, nowMillis = 0)
            assertEquals(DeliveryStatus.Sent, queued.status.value)
        }

    @Test
    fun aWriteSettledAfterItsMessageFinishedLeavesTheFinalStatus() =
        runTest {
            // Arrange
            val outbox = outbox()
            val entry = entry()
            outbox.add(entry)

            // Act
            outbox.end()
            entry.sent(retry = 0, nowMillis = 0)
            entry.hold()

            // Assert
            assertEquals(DeliveryStatus.Failed(FailureReason.Stopped), entry.status.value)
        }

    @Test
    fun aMessageAddedAfterTheRunEndedFailsWithStoppedAndFreesItsBytes() =
        runTest {
            // Arrange
            val outbox = outbox()
            outbox.end()
            capacity.reserve(Capacity.LIMIT.toInt())
            val entry = entry(size = Capacity.LIMIT.toInt())

            // Act
            outbox.add(entry)

            // Assert
            assertEquals(DeliveryStatus.Failed(FailureReason.Stopped), entry.status.value)
            assertTrue(capacity.reserve(1))
            assertEquals(emptyList(), attempts)
        }

    @Test
    fun aFoundRouteSendsTheMatchingMessagesOnceEachWhenTheGapSinceTheirLastSendHasPassed() =
        runTest {
            // Arrange
            density = DensityClass.High
            val outbox = outbox()
            outbox.add(entry())
            outbox.add(entry(to = OTHER))
            advanceTimeBy(FOUND_MILLIS)

            // Act: found twice before the gap has passed, then again after the deferred send's gap.
            outbox.found(GAP_MILLIS) { it.to == PEER }
            outbox.found(GAP_MILLIS) { it.to == PEER }
            times(AGAIN_MILLIS)
            outbox.found(GAP_MILLIS) { it.to == PEER }

            // Assert
            times(BEFORE_RETRY_MILLIS)
            assertEquals(listOf(0L, GAP_MILLIS, AGAIN_MILLIS), attempts.filter { it.second == PEER }.map { it.first })
            assertEquals(listOf(0L), attempts.filter { it.second == OTHER }.map { it.first })
        }

    @Test
    fun aMessageThatFinishesBeforeItsDeferredSendIsNotSentAgain() =
        runTest {
            // Arrange
            density = DensityClass.High
            val outbox = outbox()
            outbox.add(entry(lifetimeMillis = GAP_MILLIS - FOUND_MILLIS))
            advanceTimeBy(FOUND_MILLIS)

            // Act
            outbox.found(GAP_MILLIS) { true }

            // Assert
            assertEquals(listOf(0L), times(BEFORE_RETRY_MILLIS))
        }

    @Test
    fun aReceiptFromTheDestinationDeliversItsListedMessagesStopsTheirRetriesAndFreesTheirBytes() =
        runTest {
            // Arrange
            val outbox = outbox()
            capacity.reserve(Capacity.LIMIT.toInt())
            val (listed, unlisted, other) = listOf(drafted(entry()), drafted(entry()), drafted(entry(to = OTHER)))
            val undrafted = entry()
            listOf(listed, unlisted, other, undrafted).forEach(outbox::add)

            // Act
            outbox.answered(PEER, listOf(listed.draft!!.messageId, other.draft!!.messageId, ByteArray(12)))

            // Assert
            assertEquals(DeliveryStatus.Delivered, listed.status.value)
            val statuses = listOf(unlisted, other, undrafted).map { it.status.value }.distinct()
            assertEquals(listOf(DeliveryStatus.Queued), statuses)
            assertTrue(capacity.reserve(0))
            attempts.clear()
            times(5_000)
            assertEquals(3, attempts.size)
        }

    @Test
    fun retriesStopAtTheExpiryAndAReceiptStillDeliversUntilTheDeadline() =
        runTest {
            // Arrange
            val outbox = outbox()
            val (late, lost) =
                drafted(entry(lifetimeMillis = 10_000, skewMillis = 30_000)) to
                    entry(lifetimeMillis = 10_000, skewMillis = 30_000)
            outbox.add(late)
            outbox.add(lost)
            advanceTimeBy(10_000)
            runCurrent()
            attempts.clear()

            // Act
            outbox.linked(PEER)
            outbox.found(0) { true }
            advanceTimeBy(29_999)
            outbox.answered(PEER, listOf(late.draft!!.messageId))
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertEquals(emptyList(), attempts)
            assertEquals(DeliveryStatus.Delivered, late.status.value)
            assertEquals(DeliveryStatus.Expired, lost.status.value)
        }

    @Test
    fun aReadReceiptMovesTheDestinationsRequestedDeliveredMessagesToReadAndNoOthers() =
        runTest {
            // Arrange
            val outbox = outbox()
            val (requested, unrequested) = drafted(entry(readReceipt = true)) to drafted(entry())
            outbox.add(requested)
            outbox.add(unrequested)
            val ids = listOf(requested.draft!!.messageId, unrequested.draft!!.messageId)
            outbox.answered(PEER, ids)

            // Act
            outbox.answered(OTHER, ids, Outbox.Answer.READ)
            val before = requested.status.value
            outbox.answered(PEER, ids, Outbox.Answer.READ)

            // Assert
            assertEquals(DeliveryStatus.Delivered, before)
            assertEquals(DeliveryStatus.Read, requested.status.value)
            assertEquals(DeliveryStatus.Delivered, unrequested.status.value)
        }

    @Test
    fun aReadReceiptAloneMovesARequestedMessageToReadStopsItsRetriesAndFreesItsBytes() =
        runTest {
            // Arrange
            val outbox = outbox()
            capacity.reserve(Capacity.LIMIT.toInt())
            val (requested, unrequested) = drafted(entry(readReceipt = true)) to drafted(entry())
            outbox.add(requested)
            outbox.add(unrequested)
            requested.sent(retry = 0, nowMillis = 0)

            // Act
            outbox.answered(PEER, listOf(requested.draft!!.messageId, unrequested.draft!!.messageId), Outbox.Answer.READ)

            // Assert
            assertEquals(DeliveryStatus.Read, requested.status.value)
            assertEquals(DeliveryStatus.Queued, unrequested.status.value)
            assertTrue(capacity.reserve(0))
            attempts.clear()
            times(5_000)
            assertEquals(1, attempts.size)
        }

    @Test
    fun aSendCountsAsUnansweredOnlyOnceWrittenBeforeThePreviousSendAndANoticeAnswersEveryEarlierSend() =
        runTest {
            // Arrange
            val outbox = outbox()
            val entry = drafted(entry())
            outbox.add(entry)
            entry.retried(nowMillis = 0)
            entry.sent(retry = 0, nowMillis = 100)
            entry.retried(nowMillis = 2_000)
            entry.sent(retry = 1, nowMillis = 5_900)

            // Act
            entry.retried(nowMillis = 6_000)
            val atSecondRetry = entry.unansweredSends
            entry.retried(nowMillis = 14_000)
            val atThirdRetry = entry.unansweredSends
            outbox.answered(PEER, listOf(entry.draft!!.messageId), Outbox.Answer.NOT_TAKEN)

            // Assert
            assertEquals(1, atSecondRetry)
            assertEquals(2, atThirdRetry)
            assertEquals(0, entry.unansweredSends)
        }

    @Test
    fun aLinkToTheDestinationSendsItsDirectOnlyMessagesAtOnceInEveryClassAndNoOtherLinkDoes() =
        runTest {
            // Arrange
            density = DensityClass.High
            val outbox = outbox()
            outbox.add(entry(directOnly = true))
            outbox.add(entry(to = OTHER, directOnly = true))
            outbox.add(entry())
            attempts.clear()

            // Act
            outbox.linked(PEER)
            outbox.linked(PEER)

            // Assert
            assertEquals(listOf(0L to PEER, 0L to PEER), attempts)
            density = DensityClass.Low
            attempts.clear()
            outbox.linked(PEER)
            assertEquals(listOf(0L to PEER, 0L to PEER), attempts)
        }

    private companion object {
        val SENDER = ByteArray(32)
        val PEER = nodeId(1)
        val OTHER = nodeId(2)
        const val FOUND_MILLIS = 100L
        const val GAP_MILLIS = 1_200L
        const val AGAIN_MILLIS = 2_600L
        const val BEFORE_RETRY_MILLIS = 4_000L
        const val LARGEST = 131_072
    }
}
