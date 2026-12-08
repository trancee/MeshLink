package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId

/**
 * The peers a node keeps links to, which only the lab apps set (ticket 43): `null` keeps any peer.
 * Not thread-safe: the node reads and sets it on its serial dispatcher.
 */
internal class LinkAllowlist {
    var allowed: Set<NodeId>? = null

    /** Whether a link to [peer] must close once its peer is known. */
    fun refuses(peer: NodeId): Boolean = allowed?.let { peer !in it } ?: false
}
