package ch.trancee.meshlink.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class GattExchangeTest {
    private val exchange = GattExchange {}
    private val owner = Any()

    @Test
    fun anAnswerWithNoRequestOutstandingDoesNotAnswerTheNextRequest() =
        runTest {
            // Arrange
            exchange.answer(READ, GattAnswer(STALE))
            val reply = async { exchange.request(READ) { GattExchange.STARTED } }
            runCurrent()

            // Act
            exchange.answer(READ, GattAnswer(FRESH))

            // Assert
            assertEquals(FRESH, reply.await()?.status)
        }

    @Test
    fun abandoningWithNoRequestOutstandingDoesNotFailTheNextRequest() =
        runTest {
            // Arrange
            exchange.abandon(owner)
            val reply = async { exchange.request(NOTIFY, owner) { GattExchange.STARTED } }
            runCurrent()

            // Act
            exchange.answer(NOTIFY, GattAnswer(FRESH), owner)

            // Assert
            assertEquals(FRESH, reply.await()?.status)
        }

    @Test
    fun onlyTheOwnerOfTheOutstandingRequestAbandonsIt() =
        runTest {
            // Arrange
            val reply = async { exchange.request(NOTIFY, owner) { GattExchange.STARTED } }
            runCurrent()

            // Act
            exchange.abandon(Any())
            runCurrent()
            val afterStranger = reply.isCompleted
            exchange.abandon(owner)

            // Assert
            assertFalse(afterStranger)
            assertNull(reply.await())
        }

    @Test
    fun anAnswerForAnotherOperationLeavesTheRequestWaiting() =
        runTest {
            // Arrange
            val reply = async { exchange.request(DISCOVER) { GattExchange.STARTED } }
            runCurrent()

            // Act
            exchange.answer(MTU, GattAnswer(STALE))
            runCurrent()
            val afterOther = reply.isCompleted
            exchange.answer(DISCOVER, GattAnswer(FRESH))

            // Assert
            assertFalse(afterOther)
            assertEquals(FRESH, reply.await()?.status)
        }

    @Test
    fun anAnswerFromAnotherOwnerLeavesTheRequestWaiting() =
        runTest {
            // Arrange
            val reply = async { exchange.request(NOTIFY, owner) { GattExchange.STARTED } }
            runCurrent()

            // Act
            exchange.answer(NOTIFY, GattAnswer(STALE), Any())
            exchange.answer(NOTIFY, GattAnswer(STALE))
            runCurrent()
            val afterOthers = reply.isCompleted
            exchange.answer(NOTIFY, GattAnswer(FRESH), owner)

            // Assert
            assertFalse(afterOthers)
            assertEquals(FRESH, reply.await()?.status)
        }

    @Test
    fun theLateAnswerOfACancelledRequestDoesNotAnswerTheNextRequest() =
        runTest {
            // Arrange
            val cancelled = async { exchange.request(RSSI) { GattExchange.STARTED } }
            runCurrent()
            cancelled.cancel()
            val next = async { exchange.request(READ) { GattExchange.STARTED } }
            runCurrent()

            // Act
            exchange.answer(RSSI, GattAnswer(STALE))
            runCurrent()
            val afterLate = next.isCompleted
            exchange.answer(READ, GattAnswer(FRESH))

            // Assert
            assertFalse(afterLate)
            assertEquals(FRESH, next.await()?.status)
        }

    private companion object {
        const val STALE = 7
        const val FRESH = 3
        val READ = GattOperation.READ
        val MTU = GattOperation.MTU
        val DISCOVER = GattOperation.DISCOVER
        val RSSI = GattOperation.RSSI
        val NOTIFY = GattOperation.NOTIFY
    }
}
