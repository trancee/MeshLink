package ch.trancee.meshlink.internal

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class StreamLinkTest {
    @Test
    fun aLargeMtuCutsChunksAtTheLargestAttributeValue() =
        runTest {
            // Arrange
            val link = RecordingStreamLink(attMtu = 517)

            // Act
            link.write(ByteArray(1_100))

            // Assert
            assertEquals(listOf(512, 512, 76), link.sent.map { it.size })
        }

    @Test
    fun aCreditedWriteTakesOneCreditPerLargestAttributeValue() =
        runTest {
            // Arrange
            val credits = Credits(peripheral = true)
            credits.grant(Credits.WINDOW)
            val link = RecordingLink(attMtu = 517)

            // Act
            credits.write(link, ByteArray(1_100), credited = true)

            // Assert
            assertEquals(listOf(512, 512, 76), link.written.map { it.size })
        }

    private object Handle : PeerHandle

    private class RecordingStreamLink(
        override val attMtu: Int,
    ) : StreamLink(Handle) {
        val sent = mutableListOf<ByteArray>()
        override val phy: RadioPhy? = null

        override suspend fun send(chunk: ByteArray): Boolean = sent.add(chunk)

        override fun release() = Unit

        override fun closed() = Unit
    }

    private class RecordingLink(
        override val attMtu: Int,
    ) : RadioLink {
        val written = mutableListOf<ByteArray>()
        override val peer: PeerHandle = Handle
        override val incoming: Flow<ByteArray> = emptyFlow()
        override val platformCode: Int? = null
        override val phy: RadioPhy? = null

        override suspend fun write(bytes: ByteArray): RadioResult<Unit> {
            written += bytes
            return RadioResult.Ok(Unit)
        }

        override fun disconnect() = Unit
    }
}
