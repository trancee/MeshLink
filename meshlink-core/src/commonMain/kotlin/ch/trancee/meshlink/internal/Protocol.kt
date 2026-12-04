package ch.trancee.meshlink.internal

/**
 * Protocol values that several frames and components share. Each has its one definition here
 * (Constitution D3 and O9); a value that one frame or component owns stays with its owner.
 */
public object Protocol {
    /** `protocol-version`: the one protocol version this build speaks. */
    public const val VERSION: Int = 1

    /** `clock-skew`: how far, in seconds, a node trusts another node's clock (spec "Routing headers"). */
    public const val CLOCK_SKEW_SECONDS: Long = 30

    /** The length of a routing header's `message_id`, in bytes. */
    public const val MESSAGE_ID_LENGTH: Int = 12

    /** The length of a message's tombstone secret `k`, in bytes. */
    public const val K_LENGTH: Int = 16
}
