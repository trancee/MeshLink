package ch.trancee.meshlink

import ch.trancee.meshlink.internal.Inbox
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
class MessageReceiverTest {
    @Test
    fun aReceiveCancelledAsItsMessageArrivesLeavesTheMessageForTheNextReceive() =
        runTest {
            // Arrange
            val inbox = Inbox()
            val receiver = MessageReceiver(inbox)
            val message = ReceivedMessage(NodeId(ByteArray(NODE_ID_LENGTH)), byteArrayOf(1), broadcast = false)
            var receipts = 0
            val cancelled = async { receiver.next() }
            runCurrent()

            // Act: the message arrives and the waiting receive is cancelled before it resumes.
            inbox.offer(message) { receipts += 1 }
            cancelled.cancel()
            runCurrent()

            // Assert
            assertEquals(0, receipts, "the cancelled receive took the message")
            assertSame(message, receiver.next())
            assertEquals(1, receipts)
            receiver.close()
        }

    @Test
    fun aClosedInboxEndsTheReceiver() =
        runTest {
            // Arrange
            val inbox = Inbox()
            val receiver = MessageReceiver(inbox)

            // Act
            inbox.close()

            // Assert
            assertNull(receiver.next())
            receiver.close()
        }

    @Test
    fun aReceiverIsTheOnlyCollectorUntilItCloses() =
        runTest {
            // Arrange
            val inbox = Inbox()
            val receiver = MessageReceiver(inbox)

            // Act
            val whileOpen = assertFails { MessageReceiver(inbox) }
            receiver.close()
            receiver.close()
            val next = MessageReceiver(inbox)

            // Assert
            assertIs<MeshLinkException.AlreadyCollected>(whileOpen)
            inbox.close()
            assertNull(receiver.next())
            assertNull(next.next())
            next.close()
        }

    private companion object {
        const val NODE_ID_LENGTH = 32
    }
}
