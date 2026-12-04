package ch.trancee.meshlink

/**
 * A peer in a [DiagnosticEvent]: 4 bytes of a keyed hash of its NodeId under a key drawn on each
 * [MeshLink.start] (ADR 0020 decision 3). Events of one run name a peer alike; two runs never do,
 * so an exported report doesn't link a phone's sessions.
 */
public class PeerReference internal constructor(
    private val value: Int,
) {
    /** `true` if [other] names the same peer in the same run. */
    override fun equals(other: Any?): Boolean = other is PeerReference && other.value == value

    /** A hash consistent with [equals]. */
    override fun hashCode(): Int = value

    /** `peer-` and 8 lowercase hex digits. */
    override fun toString(): String = "peer-${value.toHexString()}"
}

/**
 * A link whose peer is not yet known in a [DiagnosticEvent]: a counter from 1 on each
 * [MeshLink.start] (ADR 0020 decision 3).
 */
public class LinkReference internal constructor(
    private val number: Int,
) {
    /** `true` if [other] names the same link in the same run. */
    override fun equals(other: Any?): Boolean = other is LinkReference && other.number == number

    /** A hash consistent with [equals]. */
    override fun hashCode(): Int = number

    /** `link-` and the counter. */
    override fun toString(): String = "link-$number"
}
