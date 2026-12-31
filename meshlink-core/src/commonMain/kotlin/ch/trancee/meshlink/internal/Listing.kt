package ch.trancee.meshlink.internal

/**
 * A routed frame whose receipt plaintext only lists message IDs in `MESSAGE_IDS`, with no tombstones:
 * its frame [type], its [placement] in a session and the most IDs it lists, [idsMax].
 */
public enum class Listing(
    public val type: Int,
    public val placement: Placement,
    public val idsMax: Int,
) {
    /** `READ_RECEIPT` (spec "Read receipts"): the messages the app read. */
    READ_RECEIPT(ReadReceipt.TYPE, Placement.READ_TRANSPORT, ReadReceipt.IDS_MAX),

    /** `NOT_TAKEN` (spec "Not-taken notices"): the messages the app hasn't taken. */
    NOT_TAKEN(NotTaken.TYPE, Placement.NOT_TAKEN_TRANSPORT, NotTaken.IDS_MAX),
    ;

    /** The frame of [header] and [container]. */
    internal fun encode(
        header: UnicastHeader,
        container: Container,
    ): ByteArray =
        when (this) {
            READ_RECEIPT -> ReadReceipt(header, container).encode()
            NOT_TAKEN -> NotTaken(header, container).encode()
        }

    /** The header and container of this frame in [bytes], or `null` if they don't decode as one. */
    public fun decode(bytes: ByteArray): Pair<UnicastHeader, Container>? =
        when (this) {
            READ_RECEIPT -> (ReadReceipt.decode(bytes) as? Decoded.Valid)?.let { it.value.header to it.value.container }
            NOT_TAKEN -> (NotTaken.decode(bytes) as? Decoded.Valid)?.let { it.value.header to it.value.container }
        }

    public companion object {
        /** The listing whose frame type is [type], or `null` if none is. */
        public fun of(type: Int): Listing? = entries.firstOrNull { it.type == type }

        /** The most IDs a receipt plaintext in [placement] lists. */
        internal fun idsMax(placement: Placement): Int = if (placement == NOT_TAKEN.placement) NOT_TAKEN.idsMax else READ_RECEIPT.idsMax
    }
}
