package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DensityClass
import ch.trancee.meshlink.NodeId

/**
 * Releases the messages waiting in [outbox] as soon as what they wait for arrives: a route to their
 * [destination], or their destination's certificate. Either also updates the [routed] peers.
 */
internal class Releases(
    private val outbox: Outbox,
    private val routed: RoutedPeers,
    private val density: () -> DensityClass,
    private val destination: (Draft) -> ByteArray,
) {
    // A found route takes the messages waiting for its destination at once; in the low class, which
    // floods small messages, only the large ones. One already placed on a route or link is not sent
    // again: a second route reply would otherwise duplicate a message still crossing (D-61).
    fun found(tag: ByteArray) {
        routed.update()
        val low = density() == DensityClass.Low
        outbox.found(FLUSH_GAP_MILLIS) { entry ->
            !entry.placed && (entry.large || !low) && entry.draft?.let { destination(it).contentEquals(tag) } == true
        }
    }

    // A certificate of [peer] arrived: the messages waiting for it are sealed and sent at once. One
    // already sealed waits for nothing: a peer's message proves its certificate again on every first
    // message of a session, which would otherwise send its every message again (ticket 132).
    fun arrived(peer: NodeId) {
        routed.update()
        outbox.found(0) { it.to == peer && it.draft == null }
    }

    private companion object {
        // route-flush-gap: a message sent on a route just found waits until its earlier flooded copy
        // has settled (D-61).
        const val FLUSH_GAP_MILLIS = 1_200L
    }
}
