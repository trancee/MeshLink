package ch.trancee.meshlink.internal

/**
 * A secured link's record cipher (spec "Link records" and "Rekey", D-21): it seals each frame as
 * one record with [transport] and opens the peer's records in order. A sending key seals at most
 * [REKEY_RECORDS] records, the last of them a `REKEY`; [open] refuses a peer that sends more than
 * twice as many with one key. Once [destroy]ed, its keys are zero and it seals and opens nothing
 * (ADR 0023). Not thread-safe: one writer seals, holding the link's write lock,
 * and the link's reader opens.
 */
public class LinkCipher(
    private val transport: NoiseTransport,
    private val clock: Clock,
) {
    private var sent = 0
    private var received = 0
    private var rekeyedMillis = clock.monotonicMillis()
    private var destroyed = false

    /** How many `REKEY`s this end sealed: its sending key's rekeys; for the lab apps. */
    public var rekeysSent: Int = 0
        private set

    /** How many `REKEY`s this end opened: its receiving key's rekeys; for the lab apps. */
    public var rekeysReceived: Int = 0
        private set

    /** When the sending key is due its timed rekey, on [Clock.monotonicMillis]. */
    public val rekeyDueMillis: Long get() = rekeyedMillis + REKEY_INTERVAL_MILLIS

    /**
     * [frame] as link records: one, or a `REKEY` first when the sending key has only that record
     * left. Sealing a `REKEY` rekeys the sending direction after it. `null` once [destroy]ed or once the
     * transport fails to seal.
     */
    public fun seal(frame: ByteArray): ByteArray? =
        when {
            destroyed -> null
            frame.contentEquals(REKEY) || sent < REKEY_RECORDS - 1 -> records(listOf(frame))
            else -> records(listOf(REKEY, frame))
        }

    /** What record [body] carries. A `REKEY` rekeys the receiving direction after it. Fails once [destroy]ed. */
    public fun open(body: ByteArray): Opened {
        if (received == 2 * REKEY_RECORDS) return Opened.Overdue
        return when (val plain = transport.decrypt(body)) {
            is NoiseResult.Ok -> Opened.Frame(accepted(plain.value))
            is NoiseResult.Failed -> Opened.Failed
        }
    }

    /** Zeroes both directions' keys; the link that owned it has closed. */
    public fun destroy() {
        destroyed = true
        transport.destroy()
    }

    private fun accepted(frame: ByteArray): ByteArray {
        received++
        if (frame.contentEquals(REKEY)) {
            transport.rekeyReceiving()
            received = 0
            rekeysReceived++
        }
        return frame
    }

    // A link's release destroys the transport, possibly while its writer seals: then nothing is sealed.
    private fun records(frames: List<ByteArray>): ByteArray? =
        frames.fold(ByteArray(0)) { sealed, frame -> sealed + (record(frame) ?: return null) }

    private fun record(frame: ByteArray): ByteArray? {
        require(frame.size in LinkRecord.BODY_MIN..(LinkRecord.BODY_MAX - TAG_LENGTH)) {
            "A sealed link frame is 1 to ${LinkRecord.BODY_MAX - TAG_LENGTH} bytes, not ${frame.size}"
        }
        return when (val sealed = transport.encrypt(frame)) {
            is NoiseResult.Ok -> {
                sent++
                if (frame.contentEquals(REKEY)) rekey()
                LinkRecord.encode(sealed.value)
            }

            is NoiseResult.Failed -> {
                null
            }
        }
    }

    private fun rekey() {
        transport.rekeySending()
        sent = 0
        rekeysSent++
        rekeyedMillis = clock.monotonicMillis()
    }

    /** What [open] found in a record. */
    public sealed interface Opened {
        /** The record decrypted to [bytes], one frame. */
        public class Frame(
            public val bytes: ByteArray,
        ) : Opened

        /** The record failed to decrypt: the bearer closes. */
        public data object Failed : Opened

        /**
         * The peer sent more than twice [REKEY_RECORDS] records with one key: the link closes with
         * `PROTOCOL_ERROR`.
         */
        public data object Overdue : Opened
    }

    public companion object {
        /** The most records one sending key seals, its `REKEY` included (spec `rekey-records`). */
        public const val REKEY_RECORDS: Int = 65_536

        /** How long one sending key is used at most (spec `rekey-interval`). */
        public const val REKEY_INTERVAL_MILLIS: Long = 3_600_000

        /** The bytes sealing adds to a record body: the AEAD tag. */
        public const val TAG_LENGTH: Int = CryptoProvider.AEAD_TAG_LENGTH

        private val REKEY = LinkFrame.Rekey.encode()
    }
}
