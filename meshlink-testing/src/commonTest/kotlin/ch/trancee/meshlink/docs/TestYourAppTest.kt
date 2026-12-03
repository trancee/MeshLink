package ch.trancee.meshlink.docs

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.ReceivedMessage
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.SendResult
import ch.trancee.meshlink.meshLinkConfig
import ch.trancee.meshlink.testing.VirtualMesh
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// The Kotlin code of docs/how-to/test-your-app.md, run on the public VirtualMesh. Each `// region` is
// copied into the page, and ./gradlew checkDocumentationRegions fails when the two differ (ADR 0006 decision 5).
class TestYourAppTest {
    @Test
    fun bobReceivesWhatAliceSends() =
        runTest {
            // Arrange
            val pair = linkedPair()

            // Act
            val (status, text) = pair.deliver()
            pair.close()

            // Assert
            assertEquals(DeliveryStatus.Delivered, status)
            assertEquals("Hello", text)
        }

    @Test
    fun aMessageSentWhileApartIsHeldThenDeliveredOnceTogetherAgain() =
        runTest {
            // Arrange
            val pair = linkedPair()

            // Act
            val (apart, together) = pair.loseLink()
            pair.close()

            // Assert
            assertEquals(DeliveryStatus.Held, apart)
            assertEquals(DeliveryStatus.Delivered, together)
        }

    private class LinkedPair(
        val mesh: VirtualMesh,
        val alice: MeshLink,
        val bob: MeshLink,
        val inbox: List<ReceivedMessage>,
    ) {
        fun deliver(): Pair<DeliveryStatus, String> {
            // region deliver
            val bobId =
                alice.peers.value
                    .single()
                    .nodeId
            val result = alice.send(bobId, "Hello".encodeToByteArray())
            mesh.advance(30.seconds)
            val status = (result as SendResult.Accepted).message.status.value
            val text = inbox.single().payload.decodeToString()
            // endregion
            return status to text
        }

        fun loseLink(): Pair<DeliveryStatus, DeliveryStatus> {
            val bobId =
                alice.peers.value
                    .single()
                    .nodeId
            // region lost-link
            mesh.disconnect(alice, bob)
            val result = alice.send(bobId, "Are you there?".encodeToByteArray())
            mesh.advance(30.seconds)
            val status = (result as SendResult.Accepted).message.status
            val whileApart = status.value

            mesh.connect(alice, bob)
            mesh.advance(2.minutes)
            val onceTogether = status.value
            // endregion
            return whileApart to onceTogether
        }

        fun close() {
            alice.close()
            bob.close()
        }
    }

    private suspend fun TestScope.linkedPair(): LinkedPair {
        // region fake-mesh
        val mesh = VirtualMesh(this)
        val config =
            meshLinkConfig(Preset.OfflineChat, SecurityProfile.Classical) {
                meshId = "Test mesh"
            }.build()
        val alice = mesh.node(config)
        val bob = mesh.node(config)
        val inbox = mutableListOf<ReceivedMessage>()
        backgroundScope.launch { bob.messages.collect { inbox += it } }
        mesh.connect(alice, bob)
        alice.start()
        bob.start()
        mesh.advance(30.seconds)
        // endregion
        return LinkedPair(mesh, alice, bob, inbox)
    }
}
