package ch.trancee.meshlink.internal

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
}
