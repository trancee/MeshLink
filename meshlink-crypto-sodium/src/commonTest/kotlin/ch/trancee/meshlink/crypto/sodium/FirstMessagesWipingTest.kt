package ch.trancee.meshlink.crypto.sodium

import ch.trancee.meshlink.internal.CryptoProvider
import ch.trancee.meshlink.internal.Derivations
import ch.trancee.meshlink.internal.FirstMessages
import ch.trancee.meshlink.internal.IdentityCertificate
import ch.trancee.meshlink.internal.KeyPair
import ch.trancee.meshlink.internal.SecuredKeys
import ch.trancee.meshlink.internal.StaticKeys
import ch.trancee.meshlink.internal.WireProfile
import ch.trancee.meshlink.internal.frame
import ch.trancee.meshlink.vectors.FixedClock
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// ADR 0023: first messages leave no handshake, HPKE or ephemeral secret behind once their owner ends.
class FirstMessagesWipingTest {
    private val crypto = SodiumCryptoProvider
    private val derivations = Derivations(crypto)
    private val clock = FixedClock.atSeconds(NOW)
    private val epoch = Derivations.epoch(NOW)
    private val profiles = listOf(WireProfile.CLASSICAL, WireProfile.POST_QUANTUM)

    // One side of a secured mesh whose codec draws its secrets from [codecCrypto]; [xWing] may differ
    // from the key its certificate binds.
    private inner class Side(
        profile: WireProfile,
        seed: Byte,
        codecCrypto: CryptoProvider = crypto,
        certifiedXWing: KeyPair? = if (profile == WireProfile.POST_QUANTUM) crypto.xWingKeyPair() else null,
        xWing: KeyPair? = certifiedXWing,
    ) {
        val identity = crypto.ed25519KeyPair(ByteArray(KEY) { seed })
        val nodeId: ByteArray = derivations.nodeId(identity.publicKey)
        val static: KeyPair = crypto.x25519KeyPair()
        val certificate: IdentityCertificate =
            IdentityCertificate.issue(crypto, clock, identity, StaticKeys(static.publicKey, certifiedXWing?.publicKey))
        val codec = FirstMessages(codecCrypto, clock, SecuredKeys(nodeId, static, xWing, certificate))
    }

    @Test
    fun aDraftKeepsNoProbeHandshakeAndItsDestroyedOpeningZeroesItsEphemerals() =
        profiles.forEach { profile ->
            val recorder = SecretRecorder(crypto)
            val alice = Side(profile, 1, recorder)
            val bob = Side(profile, 2)
            val draft = assertNotNull(alice.codec.draft(bob.certificate, PAYLOAD, EXPIRY, readReceipt = false))

            draft.opening().destroy()

            assertWiped(recorder, "$profile")
        }

    @Test
    fun anAdoptedOpeningZeroesItsEphemeralsAndRefusesAnyLaterAnswer() =
        profiles.forEach { profile ->
            val recorder = SecretRecorder(crypto)
            val alice = Side(profile, 1, recorder)
            val bob = Side(profile, 2)
            val draft = assertNotNull(alice.codec.draft(bob.certificate, PAYLOAD, EXPIRY, readReceipt = false))
            val first = assertNotNull(bob.codec.accept(alice.codec.frame(draft, epoch, HOP_LIMIT), NOW))
            val answer = first.conversation.frame(first.answer, epoch, HOP_LIMIT)

            assertNotNull(draft.opening().adopt(answer, NOW), "$profile")

            assertWiped(recorder, "$profile")
            assertNull(draft.opening().adopt(answer, NOW))
        }

    @Test
    fun aDestroyedOpeningAdoptsNoAnswer() {
        val alice = Side(WireProfile.CLASSICAL, 1)
        val bob = Side(WireProfile.CLASSICAL, 2)
        val draft = assertNotNull(alice.codec.draft(bob.certificate, PAYLOAD, EXPIRY, readReceipt = false))
        val first = assertNotNull(bob.codec.accept(alice.codec.frame(draft, epoch, HOP_LIMIT), NOW))
        draft.opening().destroy()

        val adopted = draft.opening().adopt(first.conversation.frame(first.answer, epoch, HOP_LIMIT), NOW)

        assertNull(adopted)
    }

    @Test
    fun aReadReceiptDraftKeepsNoHandshakeOrEphemeral() =
        profiles.forEach { profile ->
            val recorder = SecretRecorder(crypto)
            val alice = Side(profile, 1)
            val bob = Side(profile, 2, recorder)

            assertNotNull(bob.codec.readReceipt(alice.certificate, listOf(ByteArray(ID) { 1 }), EXPIRY))

            assertWiped(recorder, "$profile")
        }

    @Test
    fun theResponderZeroesItsHandshakeWhetherItAnswersOrRefuses() =
        profiles.forEach { profile ->
            val recorder = SecretRecorder(crypto)
            val alice = Side(profile, 1)
            val bob = Side(profile, 2, recorder)
            val fresh = assertNotNull(alice.codec.draft(bob.certificate, PAYLOAD, EXPIRY, readReceipt = false))
            val expired = assertNotNull(alice.codec.draft(bob.certificate, PAYLOAD, LAPSED, readReceipt = false))

            assertNotNull(bob.codec.accept(alice.codec.frame(fresh, epoch, HOP_LIMIT), NOW), "$profile")
            assertNull(bob.codec.accept(alice.codec.frame(expired, epoch, HOP_LIMIT), NOW))

            assertWiped(recorder, "$profile")
        }

    @Test
    fun aResponderWhoseHpkeSealDoesNotOpenZeroesItsHandshake() {
        val recorder = SecretRecorder(crypto)
        val alice = Side(WireProfile.POST_QUANTUM, 1)
        val bob = Side(WireProfile.POST_QUANTUM, 2, recorder, xWing = crypto.xWingKeyPair())
        val draft = assertNotNull(alice.codec.draft(bob.certificate, PAYLOAD, EXPIRY, readReceipt = false))

        val accepted = bob.codec.accept(alice.codec.frame(draft, epoch, HOP_LIMIT), NOW)

        assertNull(accepted)
        assertWiped(recorder, "post-quantum")
    }

    @Test
    fun theReaderOfAReadReceiptZeroesItsHandshake() =
        profiles.forEach { profile ->
            val recorder = SecretRecorder(crypto)
            val alice = Side(profile, 1, recorder)
            val bob = Side(profile, 2)
            val read = assertNotNull(bob.codec.readReceipt(alice.certificate, listOf(ByteArray(ID) { 1 }), EXPIRY))

            assertNotNull(alice.codec.read(read.frame(epoch, HOP_LIMIT), NOW), "$profile")

            assertWiped(recorder, "$profile")
        }

    // Every key pair [recorder] drew and every AEAD key it was given is zero.
    private fun assertWiped(
        recorder: SecretRecorder,
        case: String,
    ) {
        assertTrue(recorder.drawn.isNotEmpty(), case)
        assertTrue(recorder.keys.isNotEmpty(), case)
        (recorder.drawn + recorder.keys).forEach { secret -> assertTrue(secret.all { it == 0.toByte() }, case) }
    }

    private companion object {
        const val NOW = 1_798_762_200L
        const val KEY = 32
        const val ID = 12
        const val HOP_LIMIT = 255
        val EXPIRY = (NOW + 300).toUInt()
        val LAPSED = (NOW - 3_600).toUInt()
        val PAYLOAD = "hello".encodeToByteArray()
    }
}
