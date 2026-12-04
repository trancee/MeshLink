package ch.trancee.meshlink.internal

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StreamInboxTest {
    @Test
    fun aChunkPastTheBoundFailsTheStreamAfterTheHeldChunks() =
        runTest {
            // Arrange
            val inbox = StreamInbox()
            repeat(RadioStream.INCOMING_CAPACITY) { inbox.offer(byteArrayOf(it.toByte())) }
            val read = mutableListOf<Byte>()

            // Act
            inbox.offer(byteArrayOf(-1))
            inbox.offer(byteArrayOf(-2))

            // Assert
            assertFailsWith<StreamOverflowException> { inbox.incoming.collect { read += it.single() } }
            assertEquals(List(RadioStream.INCOMING_CAPACITY) { it.toByte() }, read)
        }

    @Test
    fun aChunkAfterCloseIsDroppedAndTheStreamCompletes() =
        runTest {
            // Arrange
            val inbox = StreamInbox()
            inbox.offer(byteArrayOf(1))
            inbox.close()

            // Act
            inbox.offer(byteArrayOf(2))

            // Assert
            assertEquals(listOf<Byte>(1), inbox.incoming.toList().map { it.single() })
        }
}
