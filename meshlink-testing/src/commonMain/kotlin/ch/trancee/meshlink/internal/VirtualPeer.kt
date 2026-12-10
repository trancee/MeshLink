package ch.trancee.meshlink.internal

/**
 * A radio's address on the [VirtualAir], equal by its [address]. Each sighting and link end holds its
 * own [copy], as each platform scan result and link wraps the remote device anew.
 */
internal class VirtualPeer(
    private val address: Any = Any(),
) : PeerHandle {
    /** A distinct handle equal to this one. */
    fun copy(): VirtualPeer = VirtualPeer(address)

    override fun equals(other: Any?): Boolean = other is VirtualPeer && other.address === address

    override fun hashCode(): Int = address.hashCode()
}
