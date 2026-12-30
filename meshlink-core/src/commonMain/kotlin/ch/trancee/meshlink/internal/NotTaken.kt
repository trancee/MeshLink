package ch.trancee.meshlink.internal

/**
 * `NOT_TAKEN` (spec "Not-taken notices"): the unicast [header] and a session [container], whose receipt
 * plaintext lists in `MESSAGE_IDS` the sender's messages the recipient opened in that session but its
 * app has not taken: its inbox holds them or refused them. Relays read only the header.
 */
public class NotTaken(
    public val header: UnicastHeader,
    public val container: Container,
) {
    /** The frame's bytes. */
    public fun encode(): ByteArray = header.encode(TYPE) + container.encode()

    public companion object {
        /** The frame type, `0x45`. */
        public const val TYPE: Int = 0x45

        /** `receipt-batch-max`: the most messages one notice lists. */
        public const val IDS_MAX: Int = DeliveryReceipt.TOMBSTONES_MAX

        private val KINDS = setOf(Container.TRANSPORT)

        /** Decodes one `NOT_TAKEN`; never throws. Any other type is [DecodeError.UNKNOWN_TYPE]. */
        public fun decode(bytes: ByteArray): Decoded<NotTaken> =
            when {
                bytes.isEmpty() -> {
                    Decoded.Invalid(DecodeError.TRUNCATED)
                }

                bytes.u8(0) != TYPE -> {
                    Decoded.Invalid(DecodeError.UNKNOWN_TYPE)
                }

                bytes.size < UnicastHeader.LENGTH -> {
                    Decoded.Invalid(DecodeError.TRUNCATED)
                }

                UnicastHeader.spent(bytes) -> {
                    Decoded.Invalid(DecodeError.OUT_OF_RANGE)
                }

                else -> {
                    Container.decode(bytes, UnicastHeader.LENGTH, KINDS).then {
                        Decoded.Valid(NotTaken(UnicastHeader.of(bytes), it))
                    }
                }
            }
    }
}
