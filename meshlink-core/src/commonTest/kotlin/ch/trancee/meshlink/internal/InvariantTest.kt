package ch.trancee.meshlink.internal

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class InvariantTest {
    private val unsecured =
        Draft(
            destination = ByteArray(NODE_ID),
            tombstone = Tombstone(ByteArray(MESSAGE_ID), ByteArray(K_LENGTH)),
            expiry = 0u,
            commitment = ByteArray(COMMITMENT),
            container = Container.Unsecured(ByteArray(NODE_ID), ByteArray(0)),
        )

    @Test
    fun aNoiseStepThatCannotFailButFailedThrowsNamingTheBrokenInvariant() {
        val thrown =
            assertFailsWith<IllegalStateException> {
                NoiseResult.Failed(NoiseFailure.CLOSED).expect("a complete handshake splits")
            }

        assertContains(thrown.message.orEmpty(), "a complete handshake splits")
        assertContains(thrown.message.orEmpty(), "CLOSED")
    }

    @Test
    fun anUnsecuredDraftHasNoSealer() {
        assertFailsWith<IllegalStateException> { unsecured.sealedBy() }
    }

    @Test
    fun onlyAFirstMessageDraftHasAnOpening() {
        assertFailsWith<IllegalStateException> { unsecured.opening() }
    }

    private companion object {
        const val NODE_ID = 32
        const val MESSAGE_ID = 12
        const val K_LENGTH = 16
        const val COMMITMENT = 32
    }
}
